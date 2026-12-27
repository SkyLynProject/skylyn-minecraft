#!/usr/bin/env python3
"""Read-only Food-C2 establishment funnel audit; diagnostic only, never an acceptance pass."""
from __future__ import annotations
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import sys

SCHEMA = 1
MODE = "INTERNAL_FOOD_C2_ESTABLISHMENT_DIAGNOSTIC_NOT_ACCEPTANCE"
PLOT_STATE_EVENTS = {"PLOT_TILLED", "PLOT_PLANTED", "PLOT_RENEWED", "PLOT_MATURE_OBSERVED", "PLOT_NEEDS_SEED", "PLOT_INVALID"}

WORK = re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-fA-F-]{36}) task=(\S+) mission=(\S+) event=([A-Z0-9_]+) pos=(-?\d+, -?\d+, -?\d+)(?: (.*))?$")
HINT_PROBE = re.compile(r"group=(\S+) soil=(-?\d+, -?\d+, -?\d+) crop_site=(-?\d+, -?\d+, -?\d+) observed_tick=(-?\d+) probe_tick=(-?\d+) added_by_hint=(true|false) actual_rejection=([A-Z0-9_]+)")
HINT_OFFERED = re.compile(r"group=(\S+) crop_site=(-?\d+, -?\d+, -?\d+) observed_tick=(-?\d+) offer_tick=(-?\d+) offer_kind=([A-Z0-9_]+)")
SITE = re.compile(r"site=(-?\d+, -?\d+, -?\d+)")
GROUP = re.compile(r"group=([0-9a-fA-F-]{36})")
EFFECT = re.compile(r"^(\S+) kind=(\S+) target=(.*)$")


def _site(raw):
    parts = [int(x.strip()) for x in raw.split(",")]
    if len(parts) != 3:
        raise ValueError("site must have three integers")
    return tuple(parts)


def parse_entries(text):
    entries = []
    malformed_hint_lines = []
    for lineno, line in enumerate(text.splitlines(), 1):
        if "SKYLYN_WORK " not in line:
            continue
        m = WORK.search(line)
        if not m:
            if "FARM_C2_HINT_" in line:
                malformed_hint_lines.append({"line": lineno, "reason": "unparsed WORK line"})
            continue
        tick, actor, task, mission, event, pos, detail = m.groups()
        entries.append({"line": lineno, "tick": int(tick), "actor": actor, "task": task,
                        "mission": mission, "event": event, "pos": pos, "detail": detail or ""})
    return entries, malformed_hint_lines


def audit(raw_bytes, field_review, *, measurement_only=False):
    text = raw_bytes.decode("utf-8", "replace")
    log_sha = hashlib.sha256(raw_bytes).hexdigest()
    entries, malformed_hint_lines = parse_entries(text)
    if measurement_only:
        c = field_review.get("candidate", {})
        m = c.get("measurement", {})
        lo, hi = m.get("baseline_line"), m.get("final_perf_line")
        if (type(lo) is not int or type(hi) is not int or not 1 <= lo < hi <= len(text.splitlines())
                or c.get("sha256") != log_sha):
            raise ValueError("missing/invalid measured line window or log identity")
        entries = [e for e in entries if (e["event"] == "REGISTER" and e["line"] <= lo) or lo < e["line"] <= hi]
        malformed_hint_lines = [r for r in malformed_hint_lines if lo < r["line"] <= hi]
    errors = [f"malformed hint line {m['line']}: {m['reason']}" for m in malformed_hint_lines]
    actor_groups = {}
    hint_probes, hint_offers, plot_events, native_till, native_plant = [], [], [], [], []
    for e in entries:
        ev = e["event"]
        if ev == "REGISTER":
            gm = GROUP.search(e["detail"])
            if gm:
                old = actor_groups.get(e["actor"])
                if old is not None and old != gm.group(1):
                    errors.append(f"conflicting group for actor {e['actor']}")
                actor_groups[e["actor"]] = gm.group(1)
        elif ev == "FARM_C2_HINT_PROBE":
            hm = HINT_PROBE.search(e["detail"])
            if not hm:
                errors.append(f"malformed FARM_C2_HINT_PROBE at line {e['line']}")
            else:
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
            if not hm:
                errors.append(f"malformed FARM_C2_HINT_OFFERED at line {e['line']}")
            else:
                g, crop, observed, offer, kind = hm.groups()
                try:
                    hint_offers.append({"group": g, "crop": _site(crop), "observed": int(observed),
                                       "offer": int(offer), "kind": kind, "actor": e["actor"],
                                       "tick": e["tick"], "line": e["line"]})
                except ValueError:
                    errors.append(f"bad coordinates in FARM_C2_HINT_OFFERED at line {e['line']}")
        elif ev in PLOT_STATE_EVENTS:
            sm = SITE.search(e["detail"])
            g = actor_groups.get(e["actor"])
            if not sm:
                errors.append(f"missing site in {ev} at line {e['line']}")
                continue
            try:
                p = _site(sm.group(1))
            except ValueError:
                errors.append(f"bad site in {ev} at line {e['line']}")
                continue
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
    added_probes = [p for p in hint_probes if p["added"]]
    rejection_counts = Counter(p["rejection"] for p in added_probes)
    hint_sites = {p["crop"] for p in added_probes}
    offers = [o for o in hint_offers if o["kind"] == "TILL"]
    offer_sites = {o["crop"] for o in offers}

    def plots_of(site, event):
        return [p for p in plot_events if p["site"] == site and p["event"] == event]

    def native_of(records, site):
        return [n for n in records if n["target"] == site]

    def has_till_confirmed(site, group):
        tills = [p for p in plots_of(site, "PLOT_TILLED") if p["group"] == group]
        return any(any(n["actor"] == t["actor"] and n["group"] == group and n["tick"] >= t["tick"]
                       for n in native_of(native_till, site)) for t in tills)

    def has_plant_confirmed(site, group):
        plants = [p for p in plots_of(site, "PLOT_PLANTED") if p["group"] == group]
        return any(any(n["actor"] == p["actor"] and n["group"] == group and n["tick"] >= p["tick"]
                       for n in native_of(native_plant, site)) for p in plants)

    def has_chain(site, group):
        probes = [p for p in added_probes if p["crop"] == site and p["group"] == group and p["rejection"] == "READY"]
        offs = [o for o in offers if o["crop"] == site and o["group"] == group]
        tills = [p for p in plots_of(site, "PLOT_TILLED") if p["group"] == group]
        plants = [p for p in plots_of(site, "PLOT_PLANTED") if p["group"] == group]
        for p in probes:
            for o in offs:
                if not (p["observed"] <= p["probe"] <= o["offer"] and o["observed"] <= o["offer"]):
                    continue
                for t in tills:
                    if t["tick"] < o["offer"]:
                        continue
                    if not any(n["actor"] == t["actor"] and n["group"] == group and n["tick"] >= t["tick"]
                               for n in native_of(native_till, site)):
                        continue
                    for pl in plants:
                        if pl["tick"] < t["tick"]:
                            continue
                        if any(n["actor"] == pl["actor"] and n["group"] == group and n["tick"] >= pl["tick"]
                               for n in native_of(native_plant, site)):
                            return True
        return False

    groups_by_site = defaultdict(set)
    for p in hint_probes:
        if p["added"]:
            groups_by_site[p["crop"]].add(p["group"])
    for p in plot_events:
        if p["group"]:
            groups_by_site[p["site"]].add(p["group"])
    witness_sites = set()
    for site in sorted(hint_sites):
        for g in sorted(groups_by_site.get(site, set())):
            if has_chain(site, g):
                witness_sites.add(site)
                break
    confirmed_planted = set()
    for site in {p["site"] for p in plot_events if p["event"] == "PLOT_PLANTED"}:
        for g in sorted(groups_by_site.get(site, set())):
            if has_plant_confirmed(site, g):
                confirmed_planted.add(site)
                break
    hint_till_sites = {s for s in hint_sites if any(has_till_confirmed(s, g) for g in groups_by_site.get(s, set()))}
    hint_plant_sites = {s for s in hint_sites if any(has_plant_confirmed(s, g) for g in groups_by_site.get(s, set()))}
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
    g0 = not errors
    g1 = len(witness_sites) >= 1
    g2 = len(confirmed_planted) >= 2 and len(witness_sites) >= 1 and active_plots >= 1
    ticks = [e["tick"] for e in entries]
    result = {
        "schema": SCHEMA,
        "mode": MODE,
        "measurement_only": measurement_only,
        "measured_line_window": [lo,hi] if measurement_only else None,
        "status": "MEASURED" if g0 else "COVERAGE_ERROR",
        "source_sha256": log_sha,
        "window": {"first_tick": min(ticks) if ticks else None, "last_tick": max(ticks) if ticks else None},
        "hint_probed": len(added_probes),
        "hint_added_unique_sites": len(hint_sites),
        "hint_ready": sum(1 for p in added_probes if p["rejection"] == "READY"),
        "hint_offered": len(offers),
        "hint_offered_unique_sites": len(offer_sites),
        "hint_till_confirmed": len(hint_till_sites),
        "hint_plant_confirmed": len(hint_plant_sites),
        "direct_establishment_witness_count": len(witness_sites),
        "confirmed_planted_distinct_sites": len(confirmed_planted),
        "final_confirmed_active_plots": active_plots,
        "actual_rejection_counts": dict(sorted(rejection_counts.items())),
        "coverage_errors": errors,
        "G0": g0,
        "G1": g1,
        "G2": g2,
        "witness_sites": [list(x) for x in sorted(witness_sites)],
        "confirmed_planted_sites": [list(x) for x in sorted(confirmed_planted)],
        "final_plot_states": {f"{x[0]},{x[1]},{x[2]}": v for x, v in sorted(final_state.items())},
        "limitations": [
            'Diagnostic funnel only; not S01-L acceptance, Gate2, or sustained food supply.',
            'A G1 witness requires added_by_hint READY probe -> TILL offer -> PLOT_TILLED + SOIL_TILLED effect -> PLOT_PLANTED + CROP_PLANTED effect, same group/site, correct order; TILL and PLANT may use different actors in the same group.',
            'Final active plots are inferred from the latest plot log event, not from a final world snapshot.',
            'No claim of long-run maturity, hunger relief, or hidden state.',
        ],
    }
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description="Audit Food-C2 observed-soil farmland establishment funnel")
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
    summary = {k: result[k] for k in ("status", "hint_probed", "hint_added_unique_sites", "hint_ready",
                                      "hint_offered", "hint_till_confirmed", "hint_plant_confirmed",
                                      "direct_establishment_witness_count", "confirmed_planted_distinct_sites",
                                      "final_confirmed_active_plots", "coverage_errors", "G0", "G1", "G2")}
    print(json.dumps(summary, sort_keys=True))
    return 0 if result["G0"] else 1


if __name__ == "__main__":
    sys.exit(main())
