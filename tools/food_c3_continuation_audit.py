#!/usr/bin/env python3
"""Read-only Food-C3 targeted farm continuation funnel audit; diagnostic only."""
from __future__ import annotations
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import sys

SCHEMA = 1
MODE = "INTERNAL_FOOD_C3_CONTINUATION_DIAGNOSTIC_NOT_ACCEPTANCE"
SAME_AREA_DIST_SQ = 144
SAME_AREA_DY = 4

WORK = re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-fA-F-]{36}) task=(\S+) mission=(\S+) event=([A-Z0-9_]+) pos=(-?\d+, -?\d+, -?\d+)(?: (.*))?$")
CONT_OFFER = re.compile(r"group=(\S+) anchor=(-?\d+, -?\d+, -?\d+) pos=(-?\d+, -?\d+, -?\d+) waypoint=(-?\d+, -?\d+, -?\d+) offer_tick=(-?\d+) mission=(\S+)")
CONT_REOBS = re.compile(r"group=(\S+) mission=(\S+) anchor=(-?\d+, -?\d+, -?\d+) pos=(-?\d+, -?\d+, -?\d+) waypoint=(-?\d+, -?\d+, -?\d+) observed_tick=(-?\d+)")
HINT_PROBE = re.compile(r"group=(\S+) soil=(-?\d+, -?\d+, -?\d+) crop_site=(-?\d+, -?\d+, -?\d+) observed_tick=(-?\d+) probe_tick=(-?\d+) added_by_hint=(true|false) actual_rejection=([A-Z0-9_]+)")
HINT_OFFERED = re.compile(r"group=(\S+) crop_site=(-?\d+, -?\d+, -?\d+) observed_tick=(-?\d+) offer_tick=(-?\d+) offer_kind=([A-Z0-9_]+)")
DEPART = re.compile(r"lead=(\S+) waypoint=(-?\d+, -?\d+, -?\d+)")
RESULT = re.compile(r"lead=(\S+) result=(\S+)")
SITE = re.compile(r"site=(-?\d+, -?\d+, -?\d+)")
GROUP = re.compile(r"group=([0-9a-fA-F-]{36})")
EFFECT = re.compile(r"^(\S+) kind=(\S+) target=(.*)$")
PLOT_STATE_EVENTS = {"PLOT_TILLED", "PLOT_PLANTED", "PLOT_RENEWED", "PLOT_MATURE_OBSERVED", "PLOT_NEEDS_SEED", "PLOT_INVALID"}


def _site(raw):
    parts = [int(x.strip()) for x in raw.split(",")]
    if len(parts) != 3:
        raise ValueError("site must have three integers")
    return tuple(parts)


def block_pos_as_long(p):
    x, y, z = p
    return ((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)


def parse_entries(text):
    entries = []
    malformed = []
    for lineno, line in enumerate(text.splitlines(), 1):
        if "SKYLYN_WORK " not in line:
            continue
        m = WORK.search(line)
        if not m:
            if "FARM_C3_CONTINUATION_" in line:
                malformed.append({"line": lineno, "reason": "unparsed WORK line"})
            continue
        tick, actor, task, mission, event, pos, detail = m.groups()
        entries.append({"line": lineno, "tick": int(tick), "actor": actor, "task": task,
                        "mission": mission, "event": event, "pos": pos, "detail": detail or ""})
    return entries, malformed


def audit(raw_bytes, field_review, *, measurement_only=False):
    text = raw_bytes.decode("utf-8", "replace")
    log_sha = hashlib.sha256(raw_bytes).hexdigest()
    entries, malformed = parse_entries(text)
    if measurement_only:
        c = field_review.get("candidate", {})
        m = c.get("measurement", {})
        lo, hi = m.get("baseline_line"), m.get("final_perf_line")
        if (type(lo) is not int or type(hi) is not int or not 1 <= lo < hi <= len(text.splitlines())
                or c.get("sha256") != log_sha):
            raise ValueError("missing/invalid measured line window or log identity")
        entries = [e for e in entries if (e["event"] == "REGISTER" and e["line"] <= lo) or lo < e["line"] <= hi]
        malformed = [r for r in malformed if lo < r["line"] <= hi]
    errors = [f"malformed continuation line {m['line']}: {m['reason']}" for m in malformed]
    actor_groups = {}
    offers, reobs, departs, results = [], [], [], []
    hint_probes, hint_offers = [], []
    plot_events, native_till, native_plant = [], [], []
    for e in entries:
        ev = e["event"]
        if ev == "REGISTER":
            gm = GROUP.search(e["detail"])
            if gm:
                old = actor_groups.get(e["actor"])
                if old is not None and old != gm.group(1):
                    errors.append(f"conflicting group for actor {e['actor']}")
                actor_groups[e["actor"]] = gm.group(1)
        elif ev == "FARM_C3_CONTINUATION_OFFER":
            cm = CONT_OFFER.search(e["detail"])
            if not cm:
                errors.append(f"malformed FARM_C3_CONTINUATION_OFFER at line {e['line']}")
            else:
                g, anchor, pos, waypoint, offer_tick, mission = cm.groups()
                try:
                    offers.append({"group": g, "actor": e["actor"], "anchor": _site(anchor),
                                  "pos": _site(pos), "waypoint": _site(waypoint),
                                  "offer_tick": int(offer_tick), "offer_event_tick": e["tick"],
                                  "mission": mission, "line": e["line"]})
                except ValueError:
                    errors.append(f"bad coordinates in FARM_C3_CONTINUATION_OFFER at line {e['line']}")
        elif ev == "FARM_C3_CONTINUATION_REOBSERVED":
            cm = CONT_REOBS.search(e["detail"])
            if not cm:
                errors.append(f"malformed FARM_C3_CONTINUATION_REOBSERVED at line {e['line']}")
            else:
                g, mission, anchor, pos, waypoint, observed = cm.groups()
                try:
                    reobs.append({"group": g, "actor": e["actor"], "mission": mission,
                                 "anchor": _site(anchor), "pos": _site(pos), "waypoint": _site(waypoint),
                                 "observed_tick": int(observed), "tick": e["tick"], "line": e["line"]})
                except ValueError:
                    errors.append(f"bad coordinates in FARM_C3_CONTINUATION_REOBSERVED at line {e['line']}")
        elif ev == "DISTRICT_TRIP_DEPART":
            dm = DEPART.search(e["detail"])
            if dm:
                lead, waypoint = dm.groups()
                departs.append({"lead": lead, "waypoint": waypoint, "actor": e["actor"],
                                "group": actor_groups.get(e["actor"]), "tick": e["tick"],
                                "line": e["line"], "mission": e["mission"]})
        elif ev == "DISTRICT_TRIP_RESULT":
            rm = RESULT.search(e["detail"])
            if rm:
                lead, result = rm.groups()
                results.append({"lead": lead, "result": result, "actor": e["actor"],
                                "group": actor_groups.get(e["actor"]), "tick": e["tick"],
                                "line": e["line"], "mission": e["mission"]})
        elif ev == "FARM_C2_HINT_PROBE":
            hm = HINT_PROBE.search(e["detail"])
            if hm:
                g, soil, crop, observed, probe, added, rejection = hm.groups()
                try:
                    hint_probes.append({"group": g, "soil": _site(soil), "crop": _site(crop),
                                       "observed": int(observed), "probe": int(probe),
                                       "added": added == "true", "rejection": rejection,
                                       "actor": e["actor"], "tick": e["tick"], "line": e["line"]})
                except ValueError:
                    errors.append(f"bad coordinates in FARM_C2_HINT_PROBE at line {e['line']}")
        elif ev == "FARM_C2_HINT_OFFERED":
            hm = HINT_OFFERED.search(e["detail"])
            if hm:
                g, crop, observed, offer, kind = hm.groups()
                try:
                    hint_offers.append({"group": g, "crop": _site(crop), "observed": int(observed),
                                       "offer": int(offer), "kind": kind, "actor": e["actor"],
                                       "tick": e["tick"], "line": e["line"]})
                except ValueError:
                    errors.append(f"bad coordinates in FARM_C2_HINT_OFFERED at line {e['line']}")
        elif ev in PLOT_STATE_EVENTS:
            sm = SITE.search(e["detail"])
            if not sm:
                errors.append(f"missing site in {ev} at line {e['line']}")
                continue
            try:
                p = _site(sm.group(1))
            except ValueError:
                errors.append(f"bad site in {ev} at line {e['line']}")
                continue
            g = actor_groups.get(e["actor"])
            if g is None:
                errors.append(f"unknown actor group for {ev} at line {e['line']}")
            plot_events.append({"event": ev, "site": p, "group": g, "actor": e["actor"],
                                "tick": e["tick"], "line": e["line"]})
        elif ev == "EFFECT_OBSERVED":
            em = EFFECT.search(e["detail"])
            if not em:
                continue
            outcome, kind, target = em.groups()
            if outcome not in ("SOIL_TILLED", "CROP_PLANTED"):
                continue
            try:
                p = _site(target)
            except ValueError:
                errors.append(f"bad target in EFFECT_OBSERVED at line {e['line']}")
                continue
            rec = {"outcome": outcome, "kind": kind, "target": p, "actor": e["actor"],
                   "group": actor_groups.get(e["actor"]), "tick": e["tick"], "line": e["line"]}
            if outcome == "SOIL_TILLED" and kind == "TILL":
                native_till.append(rec)
            elif outcome == "CROP_PLANTED" and kind == "PLANT":
                native_plant.append(rec)
    if not isinstance(field_review, dict) or not isinstance(field_review.get("candidate"), dict):
        errors.append("field-review missing candidate object")
        candidate = {}
    else:
        candidate = field_review["candidate"]
    if candidate.get("sha256") and candidate.get("sha256") != log_sha:
        errors.append("field-review sha256 does not match measurement.log")
    if candidate.get("evidence_error_count", 0) != 0:
        errors.append(f"field-review evidence_error_count={candidate.get('evidence_error_count')}")
    for item in candidate.get("evidence_errors", []) or []:
        errors.append(f"field-review evidence_error: {item}")
    if candidate.get("death_free") is False or candidate.get("death_events"):
        errors.append("death not free in field-review")

    def same_area(a, b):
        return (a[0]-b[0])**2 + (a[2]-b[2])**2 <= SAME_AREA_DIST_SQ and abs(a[1]-b[1]) <= SAME_AREA_DY

    def plots_of(site, event):
        return [p for p in plot_events if p["site"] == site and p["event"] == event]

    def native_of(records, site):
        return [n for n in records if n["target"] == site]

    def has_till_confirmed(site, group):
        return any(any(n["actor"] == t["actor"] and n["group"] == group and n["tick"] >= t["tick"]
                       for n in native_of(native_till, site))
                   for t in plots_of(site, "PLOT_TILLED") if t["group"] == group)

    def has_plant_confirmed(site, group):
        return any(any(n["actor"] == p["actor"] and n["group"] == group and n["tick"] >= p["tick"]
                       for n in native_of(native_plant, site))
                   for p in plots_of(site, "PLOT_PLANTED") if p["group"] == group)

    def has_closed_chain(site, group, since):
        if site is None or not same_area(site, site):
            return False
        till_ok = any(t["group"] == group and t["tick"] >= since and has_till_confirmed(site, group)
                      for t in plots_of(site, "PLOT_TILLED"))
        plant_ok = any(p["group"] == group and p["tick"] >= since and has_plant_confirmed(site, group)
                       for p in plots_of(site, "PLOT_PLANTED"))
        return till_ok and plant_ok

    # Match offers to actual CULTIVATE district trip departures/results by anchor packed id.
    trips = []
    for o in offers:
        want = block_pos_as_long(o["anchor"])
        dep = next((d for d in departs if d["actor"] == o["actor"] and d["group"] == o["group"]
                    and d["lead"].startswith("district-trip:CULTIVATE:") and d["tick"] >= o["offer_tick"]
                    and d["lead"].split(":")[-2].isdigit() and int(d["lead"].split(":")[-2]) == want), None)
        if dep is None:
            trips.append({"offer": o, "depart": None, "arrive": None, "reobserved": None})
            continue
        res = next((r for r in results if r["actor"] == o["actor"] and r["group"] == o["group"]
                    and r["lead"] == dep["lead"] and r["tick"] >= dep["tick"]), None)
        arrive = res if res is not None and res["result"] == "ARRIVED" else None
        reo = None
        if arrive is not None:
            reo = next((x for x in reobs if x["actor"] == o["actor"] and x["group"] == o["group"]
                        and x["anchor"] == o["anchor"] and x["tick"] >= arrive["tick"]), None)
        trips.append({"offer": o, "depart": dep, "arrive": arrive, "reobserved": reo})

    new_ready_sites = set()
    confirmed_plant_cont = set()
    till_confirmed_cont = set()
    witness_sites = set()
    for trip in trips:
        reo = trip["reobserved"]
        if reo is None:
            continue
        anchor = reo["anchor"]
        group = reo["group"]
        since = max(reo["tick"], reo["observed_tick"])
        until = since + 1200
        ready = []
        for h in hint_probes:
            if h["added"] and h["rejection"] == "READY" and h["group"] == group and h["crop"] != anchor \
                    and h["tick"] >= since and h["tick"] <= until and same_area(h["crop"], anchor):
                ready.append(h)
        sites = {h["crop"] for h in ready}
        new_ready_sites |= sites
        for site in sites:
            offered = any(o["group"] == group and o["crop"] == site and o["kind"] == "TILL"
                          and o["offer"] >= since and o["offer"] <= until for o in hint_offers)
            till_ok = has_till_confirmed(site, group) and any(t["tick"] >= since for t in plots_of(site, "PLOT_TILLED"))
            plant_ok = has_plant_confirmed(site, group) and any(p["tick"] >= since for p in plots_of(site, "PLOT_PLANTED"))
            if offered and till_ok:
                till_confirmed_cont.add(site)
            if offered and plant_ok:
                confirmed_plant_cont.add(site)
            if offered and till_ok and plant_ok:
                witness_sites.add(site)

    groups_by_site = defaultdict(set)
    for p in plot_events:
        if p["group"]:
            groups_by_site[p["site"]].add(p["group"])
    confirmed_planted = set()
    for site in {p["site"] for p in plot_events if p["event"] == "PLOT_PLANTED"}:
        if any(has_plant_confirmed(site, g) for g in groups_by_site.get(site, set())):
            confirmed_planted.add(site)
    ordered = sorted(plot_events, key=lambda x: (x["tick"], x["line"]))
    final_state = {}
    for p in ordered:
        ev = p["event"]
        if ev == "PLOT_TILLED":
            final_state[p["site"]] = "TILLED"
        elif ev in ("PLOT_PLANTED", "PLOT_RENEWED", "PLOT_MATURE_OBSERVED"):
            final_state[p["site"]] = "PLANTED"
        elif ev == "PLOT_NEEDS_SEED":
            final_state[p["site"]] = "TILLED"
        elif ev == "PLOT_INVALID":
            final_state[p["site"]] = "INVALID"
    active_plots = sum(1 for v in final_state.values() if v == "PLANTED")
    departed = sum(1 for t in trips if t["depart"] is not None)
    arrived = sum(1 for t in trips if t["arrive"] is not None)
    reobserved = sum(1 for t in trips if t["reobserved"] is not None)
    ticks = [e["tick"] for e in entries]
    g0 = not errors
    g1 = len(witness_sites) >= 1
    g2 = len(confirmed_planted) >= 2 and active_plots >= 1
    return {
        "schema": SCHEMA,
        "mode": MODE,
        "measurement_only": measurement_only,
        "measured_line_window": [lo,hi] if measurement_only else None,
        "status": "MEASURED" if g0 else "COVERAGE_ERROR",
        "source_sha256": log_sha,
        "window": {"first_tick": min(ticks) if ticks else None, "last_tick": max(ticks) if ticks else None},
        "continuation_offered": len(offers),
        "continuation_departed": departed,
        "continuation_native_arrived": arrived,
        "continuation_reobserved": reobserved,
        "continuation_new_ready_sites": len(new_ready_sites),
        "continuation_till_confirmed": len(till_confirmed_cont),
        "continuation_confirmed_plant": len(confirmed_plant_cont),
        "direct_continuation_witness_count": len(witness_sites),
        "confirmed_planted_distinct_sites": len(confirmed_planted),
        "final_confirmed_active_plots": active_plots,
        "coverage_errors": errors,
        "G0": g0,
        "G1": g1,
        "G2": g2,
        "same_area_rule": {"horizontal_dist_sq": SAME_AREA_DIST_SQ, "max_abs_dy": SAME_AREA_DY},
        "witness_sites": [list(x) for x in sorted(witness_sites)],
        "new_ready_sites": [list(x) for x in sorted(new_ready_sites)],
        "confirmed_planted_sites": [list(x) for x in sorted(confirmed_planted)],
        "final_plot_states": {f"{x[0]},{x[1]},{x[2]}": v for x, v in sorted(final_state.items())},
        "limitations": [
            'Diagnostic funnel only; not S01-L acceptance, Gate2, or sustained food supply.',
            'G1 requires a matched continuation offer -> CULTIVATE district trip ARRIVED result -> REOBSERVED event -> new READY hint (+TILL offer) -> PLOT_TILLED+SOIL_TILLED -> PLOT_PLANTED+CROP_PLANTED in the same group, same anchor area (horizontal dist^2 <= 144 and |dy| <= 4), within 1200t.',
            'Final active plots are inferred from the latest plot log event, not a final world snapshot.',
            'New READY sites are observational and do not by themselves prove causal attribution; the witness requires actual trip and native TILL/PLANT effects.',
        ],
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description="Audit Food-C3 targeted farm continuation funnel")
    parser.add_argument("--log", required=True)
    parser.add_argument("--field-review", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--measurement-only", action="store_true")
    args = parser.parse_args(argv)
    raw = Path(args.log).read_bytes()
    field_review = json.loads(Path(args.field_review).read_text(encoding="utf-8"))
    result = audit(raw, field_review, measurement_only=args.measurement_only)
    with Path(args.output).open("x", encoding="utf-8") as output:
        output.write(json.dumps(result, indent=2, sort_keys=True) + "\n")
    summary = {k: result[k] for k in ("status", "continuation_offered", "continuation_departed",
                                      "continuation_native_arrived", "continuation_reobserved",
                                      "continuation_new_ready_sites", "continuation_till_confirmed",
                                      "continuation_confirmed_plant", "direct_continuation_witness_count",
                                      "confirmed_planted_distinct_sites", "final_confirmed_active_plots",
                                      "coverage_errors", "G0", "G1", "G2")}
    print(json.dumps(summary, sort_keys=True))
    return 0 if result["G0"] else 1


if __name__ == "__main__":
    sys.exit(main())
