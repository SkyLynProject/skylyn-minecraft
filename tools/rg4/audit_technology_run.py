#!/usr/bin/env python3
"""RG4-A-R1 independent diagnostic audit of an existing RG4-A technology run.

This auditor never overwrites or reclassifies the original verifier verdict.
It continues past an isolated drop-provenance dispute, records it, and credits
only source quantity proven by complete native drop lists or DROP_MERGE events.
Outputs: full-run-diagnostic.json, technology-stage-timeline.json,
drop-provenance-incident.json.
"""
import argparse, collections, datetime, hashlib, json, pathlib, re, sys
try:
    from .drop_provenance import DropLedger
except ImportError:
    from drop_provenance import DropLedger

PREFIX = "SKYLYN_RG4_PHYSICAL "
EV = re.compile(r"event=([A-Z_0-9]+)")
TICK = re.compile(r"tick=(\d+)")
GOAL = re.compile(r"goal=([^ ]+)")
KIND = re.compile(r"kind=([A-Z_]+)")

def sha256_file(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()

def load_json(path):
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else None

def delta(before, after):
    if before is None or after is None:
        return {}
    return {k: after.get(k, 0) - before.get(k, 0) for k in set(before) | set(after) if after.get(k, 0) != before.get(k, 0)}

def audit(run, out):
    measurement = run / "measurement.log"; server = run / "server.log"; meta_path = run / "meta.json"
    for p in (measurement, server, meta_path):
        if not p.exists():
            raise SystemExit("missing required run file: " + str(p))
    ledger = DropLedger()
    counts = collections.Counter(); stock_changes = []; late_events = []
    first_tick = last_tick = None; first_sample = last_sample = None; samples = 0; prev_stock = None
    stone_tick = stone_line = None; last_stock_tick = None; last_stock_event = None; last_positive = None
    final_stock = None; final_tick = None
    breaks_after = []; pickups_after = []; crafts = []; places = []; break_drops_info = []
    observe_blocks = collections.Counter(); observe_last_tick = None
    with measurement.open(encoding="utf-8", errors="replace") as f:
        for line_no, line in enumerate(f, 1):
            if PREFIX not in line:
                continue
            try:
                e = json.loads(line.split(PREFIX, 1)[1]); e["_line"] = line_no
            except Exception:
                continue
            ev = e.get("event"); t = e.get("world_tick"); counts[ev] += 1
            if first_tick is None: first_tick = t
            last_tick = t
            after_stock = (e.get("after") or {}).get("stock"); before_stock = (e.get("before") or {}).get("stock")
            if ev == "SAMPLE":
                samples += 1; first_sample = first_sample if first_sample is not None else t; last_sample = t
                if after_stock is not None: final_stock = after_stock; final_tick = t
            if after_stock is not None and prev_stock is not None and after_stock != prev_stock:
                d = delta(prev_stock, after_stock)
                stock_changes.append({"tick": t, "line": line_no, "event": ev, "delta": d, "stock": after_stock})
                last_stock_tick = t; last_stock_event = ev
                if any(v > 0 for k, v in d.items() if k not in ("minecraft:bread",)): last_positive = {"tick": t, "line": line_no, "event": ev, "delta": d}
            if after_stock is not None: prev_stock = after_stock
            if ev == "START":
                late_events.append({"tick": t, "line": line_no, "event": ev, "actor": e.get("actor"), "profile": e.get("profile"), "seed": e.get("seed"), "initial_food": e.get("initial_food"), "radius": e.get("radius"), "stock": after_stock})
            elif ev == "CRAFT":
                crafts.append({"tick": t, "line": line_no, "recipe": e.get("recipe"), "consumed": e.get("consumed"), "produced": e.get("produced"), "station": e.get("station")})
                late_events.append({"tick": t, "line": line_no, "event": ev, "recipe": e.get("recipe"), "consumed": e.get("consumed"), "produced": e.get("produced"), "stock": after_stock})
                if (e.get("produced") or {}).get("minecraft:stone_pickaxe"):
                    if stone_tick is None: stone_tick, stone_line = t, line_no
            elif ev == "PLACE":
                places.append({"tick": t, "line": line_no, "item": e.get("item"), "site": e.get("site")})
                late_events.append({"tick": t, "line": line_no, "event": ev, "item": e.get("item"), "site": e.get("site")})
            elif ev == "BREAK":
                drops = list(e.get("drops") or [])
                if e.get("geometry_only") is not True and e.get("drops_complete") is True and e.get("correct_tool") is True:
                    for d in drops:
                        ok, why = ledger.register_drop(d["id"], d["item"], d["count"], t, line=line_no, meta={"block": e.get("block_before"), "tool": e.get("tool"), "site": e.get("site"), "actor_y": (e.get("after") or {}).get("pos", [None, None, None])[1]})
                        if not ok: ledger.incidents.append({"kind": "drop_registration_rejected", "drop_id": d.get("id"), "reason": why, "tick": t, "line": line_no})
                late_events.append({"tick": t, "line": line_no, "event": ev, "site": e.get("site"), "block_before": e.get("block_before"), "tool": e.get("tool"), "correct_tool": e.get("correct_tool"), "drops_complete": e.get("drops_complete"), "drops": [{"id": d.get("id"), "item": d.get("item"), "count": d.get("count")} for d in drops]})
                breaks_after.append({"tick": t, "line": line_no, "site": e.get("site"), "block_before": e.get("block_before"), "tool": e.get("tool"), "correct_tool": e.get("correct_tool"), "drops": [(d.get("item"), d.get("count")) for d in drops]})
            elif ev == "PICKUP":
                r = ledger.pickup(e.get("drop_id"), e.get("item"), e.get("count"), e.get("source_before"), e.get("source_after"), e.get("destination_before"), e.get("destination_after"), t, line=line_no)
                stock_d = delta(before_stock, after_stock)
                r["stock_delta"] = stock_d; r["stock_delta_matches"] = stock_d == {e.get("item"): e.get("count")}
                late_events.append({"tick": t, "line": line_no, "event": ev, "item": e.get("item"), "count": e.get("count"), "drop_id": e.get("drop_id"), "source": [e.get("source_before"), e.get("source_after")], "destination": [e.get("destination_before"), e.get("destination_after")], "stock": after_stock})
                pickups_after.append({"tick": t, "line": line_no, "item": e.get("item"), "count": e.get("count"), "drop_id": e.get("drop_id"), "source_before": e.get("source_before"), "source_after": e.get("source_after"), "source_credit": r.get("source_credit"), "source_unknown": r.get("source_unknown"), "status": r.get("status")})
            elif ev == "OBSERVE_RESOURCE":
                observe_blocks[e.get("block")] += 1; observe_last_tick = t
            # SAMPLE timestamps are huge in number; keep only the first and last.
            if ev != "SAMPLE":
                late_events.append({"tick": t, "line": line_no, "event": ev, "stock": after_stock}) if ev not in ("START", "CRAFT", "PLACE", "BREAK", "PICKUP") else None

    breaks_after = [x for x in breaks_after if stone_tick is not None and x["tick"] > stone_tick]
    pickups_after = [x for x in pickups_after if stone_tick is not None and x["tick"] >= stone_tick]
    meta = load_json(meta_path); result = load_json(run / "result.json"); replay = load_json(run / "replay.json")
    server_info = {
        "portfolio_first_furnace": None, "l1_goals": [], "facility_site_furnace": [],
        "furnace_missions": [], "furnace_paused": [], "furnace_decisions": [], "all_decision_counts": collections.Counter(),
        "decision_counts_after_stone": collections.Counter(), "decision_counts_after_last_effective": collections.Counter(),
        "mine_planned": [], "mine_terminal": [], "mine_observed": 0, "mine_approach": 0,
        "l0_furnace_root": [], "task_blocked_after_stone": collections.Counter(),
        "survey_results_after_stone": 0, "survey_results_after_last_effective": 0,
        "survey_offer_gates_after_last_effective": collections.Counter(),
        "blocked_goal_reasons": collections.Counter(), "mission_assigned_counts": collections.Counter(),
        "furnace_paused_reasons": collections.Counter(), "last_work_tick": None,
    }
    stone = stone_tick if stone_tick is not None else -1
    last_effective_tick = last_positive["tick"] if last_positive else None
    furnace_ids = set(); first_furnace_id = None
    with server.open(encoding="utf-8", errors="replace") as f:
        for line_no, line in enumerate(f, 1):
            if "SKYLYN_WORK" not in line:
                continue
            tm = TICK.search(line)
            if not tm: continue
            t = int(tm.group(1)); em = EV.search(line)
            if not em: continue
            ev = em.group(1); server_info["last_work_tick"] = t
            if ev == "PORTFOLIO_PUBLISHED" and "FACILITY:furnace" in line:
                if server_info["portfolio_first_furnace"] is None:
                    server_info["portfolio_first_furnace"] = {"tick": t, "line": line_no, "raw": line.strip()[-700:]}
            elif ev == "L1_GOALS" and "FACILITY:furnace" in line:
                gm = re.search(r"goals=([^ ]+)", line)
                if len(server_info["l1_goals"]) < 60:
                    server_info["l1_goals"].append({"tick": t, "line": line_no, "goals": gm.group(1) if gm else None})
            elif ev == "L2_FACILITY_SITE" and "role=furnace" in line:
                sm = re.search(r"site=(-?\d+), (-?\d+), (-?\d+)", line); src = re.search(r"source=([^ ]+)", line)
                server_info["facility_site_furnace"].append({"tick": t, "line": line_no, "site": [int(sm.group(1)), int(sm.group(2)), int(sm.group(3))] if sm else None, "source": src.group(1) if src else None})
            elif ev == "MISSION_ASSIGNED":
                gm = GOAL.search(line); gv = gm.group(1) if gm else "?"
                server_info["mission_assigned_counts"][gv] += 1
                if gv == "FACILITY:furnace":
                    im = re.search(r"id=([0-9a-f-]+)", line); mid = im.group(1) if im else None
                    if mid: furnace_ids.add(mid)
                    if first_furnace_id is None: first_furnace_id = mid
                    server_info["furnace_missions"].append({"tick": t, "line": line_no, "mission": mid})
            elif ev == "MISSION_PAUSED" and "goal=FACILITY:furnace" in line:
                im = re.search(r"id=([0-9a-f-]+)", line); reason = re.search(r"reason=(.+)$", line)
                server_info["furnace_paused"].append({"tick": t, "line": line_no, "mission": im.group(1) if im else None, "reason": reason.group(1).strip() if reason else None})
                server_info["furnace_paused_reasons"][reason.group(1).strip() if reason else "?"] += 1
            elif ev == "DECISION":
                km = KIND.search(line); kv = km.group(1) if km else "?"
                server_info["all_decision_counts"][kv] += 1
                if t > stone: server_info["decision_counts_after_stone"][kv] += 1
                if last_effective_tick is not None and t > last_effective_tick: server_info["decision_counts_after_last_effective"][kv] += 1
                if "mission=" in line and any(mid and ("mission=" + mid) in line for mid in furnace_ids):
                    if len(server_info["furnace_decisions"]) < 200:
                        seg = line.split("DECISION", 1)[-1].strip()
                        server_info["furnace_decisions"].append({"tick": t, "line": line_no, "detail": seg[:220]})
            elif ev == "L2_MINE_PLANNED":
                pm = re.search(r"project=([0-9a-f-]+)", line); en = re.search(r"entrance=(-?\d+), (-?\d+), (-?\d+)", line)
                row = {"tick": t, "line": line_no, "project": pm.group(1) if pm else None, "entrance": [int(en.group(1)), int(en.group(2)), int(en.group(3))] if en else None, "mode": "descending" if "mode=descending" in line else "level"}
                server_info["mine_planned"].append(row)
            elif ev == "MINE_PROJECT_TERMINAL":
                pm = re.search(r"project=([0-9a-f-]+)", line); rm = re.search(r"removed=(\d+)", line); gp = re.search(r"geometry_progress=(\d+)", line); rs = re.search(r"reason=([^ ]+)", line)
                server_info["mine_terminal"].append({"tick": t, "line": line_no, "project": pm.group(1) if pm else None, "removed": int(rm.group(1)) if rm else None, "geometry_progress": int(gp.group(1)) if gp else None, "reason": rs.group(1) if rs else None})
            elif ev == "MINE_GEOMETRY_OBSERVED": server_info["mine_observed"] += 1
            elif ev == "MINE_SERVICE_APPROACH": server_info["mine_approach"] += 1
            elif ev == "L0_ROOT_RESULT" and "goal=FACILITY:furnace" in line:
                st = re.search(r"statuses=([^ ]+)", line); mi = re.search(r"missing=([^ ]+)", line)
                row = {"tick": t, "line": line_no, "statuses": st.group(1) if st else None, "missing": mi.group(1) if mi else None}
                if len(server_info["l0_furnace_root"]) < 240: server_info["l0_furnace_root"].append(row)
            elif ev == "TASK_BLOCKED":
                if t > stone:
                    rs = re.search(r"\b([A-Z][A-Z0-9_]+) kind=", line)
                    server_info["task_blocked_after_stone"][(KIND.search(line).group(1) if KIND.search(line) else "?") + ":" + (rs.group(1) if rs else "?")] += 1
            elif ev == "SURVEY_RESULT":
                if t > stone: server_info["survey_results_after_stone"] += 1
                if last_effective_tick is not None and t > last_effective_tick: server_info["survey_results_after_last_effective"] += 1
            elif ev == "SURVEY_OFFER_GATE" and last_effective_tick is not None and t > last_effective_tick:
                gt = re.search(r"gate=([^ ]+)", line); server_info["survey_offer_gates_after_last_effective"][gt.group(1) if gt else "?"] += 1
            elif ev == "BLOCKED":
                rs = re.search(r"reason=([^ ]+)", line); gm = GOAL.search(line)
                if rs and gm: server_info["blocked_goal_reasons"][rs.group(1) + ":" + gm.group(1)] += 1

    # Convert counters and add compact derived summaries.
    server_json = dict(server_info)
    for k, v in list(server_json.items()):
        if isinstance(v, collections.Counter):
            server_json[k] = dict(v.most_common())
    blocks_after = collections.Counter(x["block_before"] for x in breaks_after); tools_after = collections.Counter(x["tool"] for x in breaks_after)
    pickup_after_items = collections.Counter(x["item"] for x in pickups_after)
    furnace_sites = server_json["facility_site_furnace"]
    terminal_after_stone = [x for x in server_json["mine_terminal"] if x["tick"] > stone]
    planned_after_stone = [x for x in server_json["mine_planned"] if x["tick"] > stone]
    cobble_changes = [x for x in stock_changes if "minecraft:cobblestone" in x["delta"]]
    last_non_sample = next((x for x in reversed(late_events) if x["event"] != "OBSERVE_RESOURCE"), None)
    last_break = next((x for x in reversed(late_events) if x["event"] == "BREAK"), None)
    last_pickup = next((x for x in reversed(late_events) if x["event"] == "PICKUP"), None)
    last_craft = crafts[-1] if crafts else None
    last_place = places[-1] if places else None
    final_sample_stock = final_stock
    drop_snap = ledger.snapshot()
    growth_incidents = [x for x in drop_snap["incidents"] if x["kind"] == "quantity_increase_unattributed"]
    unattributed = collections.Counter()
    for x in drop_snap["pickups"]:
        if x.get("source_unknown"): unattributed[x["item"]] += x["source_unknown"]
    incident_focus = None
    if growth_incidents:
        g = growth_incidents[0]; did = g["drop_id"]
        ent = next((e for e in drop_snap["entities"] if e["drop_id"] == did), None)
        focus_pickups = [p for p in drop_snap["pickups"] if p["drop_id"] == did]
        prior_drops = [e for e in drop_snap["entities"] if e["item"] == g["item"] and e["tick"] <= g["tick"] and e["drop_id"] != did]
        incident_focus = {"verdict": "DROP_ENTITY_QUANTITY_EVOLUTION_UNRESOLVED", "entity": ent, "growth_incident": g, "pickups": focus_pickups, "earlier_same_item_drops": prior_drops, "merge_evidence_found": bool(drop_snap["merges"]), "merge_evidence_note": "Native RG4-A trace did not emit item-entity merge events; quantity growth source is UNKNOWN and is not credited as mining provenance."}
    findings = []
    if stone_tick is not None:
        findings.append("Stone pickaxe crafted at tick %s (line %s); cobblestone after craft is %s." % (stone_tick, stone_line, final_sample_stock.get("minecraft:cobblestone") if final_sample_stock else None))
    if server_json["portfolio_first_furnace"]: findings.append("FACILITY:furnace entered the published portfolio at tick %s." % server_json["portfolio_first_furnace"]["tick"])
    if furnace_sites: findings.append("First furnace facility placement site planned at tick %s, %s ticks after stone pickaxe." % (furnace_sites[0]["tick"], furnace_sites[0]["tick"] - stone_tick))
    if server_json["furnace_missions"]: findings.append("First FACILITY:furnace mission assigned at tick %s, %s ticks after stone pickaxe." % (server_json["furnace_missions"][0]["tick"], server_json["furnace_missions"][0]["tick"] - stone_tick))
    findings.append("Machines: %d mine projects planned after stone pickaxe, all %d post-stone terminals with removed=0=%d, geometry_progress=2=%d; post-stone BREAK block counts %s; post-stone PICKUP items %s." % (len(planned_after_stone), len(terminal_after_stone), sum(1 for x in terminal_after_stone if x["removed"] == 0), sum(1 for x in terminal_after_stone if x["geometry_progress"] == 2), dict(blocks_after), dict(pickup_after_items)))
    if last_positive: findings.append("Last positive stock-changing production event observed at tick %s (%s); from then to last tick %s, DECISION kinds=%s and SURVEY_RESULT count=%s." % (last_positive["tick"], last_positive["event"], last_tick, dict(server_json["decision_counts_after_last_effective"]), server_json["survey_results_after_last_effective"]))
    if len(drop_snap["pickups"]) and unattributed: findings.append("Unattributed inventory (inventory-confirmed, source UNKNOWN): %s; merge events observed=%d." % (dict(unattributed), len(drop_snap["merges"])))
    if last_non_sample: findings.append("Last non-SAMPLE, non-OBSERVE measurement event: %s at tick %s." % (last_non_sample["event"], last_non_sample["tick"]))
    diagnostic = {
        "schema": "skylyn-rg4-a-r1-diagnostic/1", "generated_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "run": str(run), "scope": "diagnostic only; original verifier verdict and files are preserved",
        "artifacts": {"measurement_log": {"sha256": sha256_file(measurement), "bytes": measurement.stat().st_size}, "server_log": {"sha256": sha256_file(server), "bytes": server.stat().st_size}, "meta_json": {"sha256": sha256_file(meta_path), "bytes": meta_path.stat().st_size}, "result_json": {"sha256": sha256_file(run / "result.json")} if (run / "result.json").exists() else None, "replay_json": {"sha256": sha256_file(run / "replay.json")} if (run / "replay.json").exists() else None},
        "original_verdict": {"preserved": True, "status": result.get("status") if result else None, "issues": result.get("issues") if result else None, "missing": result.get("missing") if result else None, "note": "Original verifier and replay were not modified; this diagnostic is not an acceptance verdict."},
        "meta": meta,
        "clock_check": {"meta_start_world_tick": meta.get("start_world_tick"), "meta_end_world_tick": meta.get("end_world_tick"), "measurement_first_tick": first_tick, "measurement_last_tick": last_tick, "measurement_span_world_ticks": None if first_tick is None else last_tick - first_tick, "budget_ticks": 48000, "budget_reason": meta.get("reason"), "note": "The 48,000-tick budget is the span of the native run. Earlier polling snapshots (e.g. tick 46681) are not the final inventory time; final measurement tick is reported above."},
        "measurement": {"event_count": sum(counts.values()), "event_counts": dict(counts), "sample_count": samples, "first_sample_tick": first_sample, "last_sample_tick": last_sample, "first_event_tick": first_tick, "last_event_tick": last_tick, "final_stock": final_sample_stock, "final_sample_tick": final_tick},
        "production": {"stone_pick_crafted": {"tick": stone_tick, "line": stone_line}, "last_positive_stock_change": last_positive, "last_stock_change": {"tick": last_stock_tick, "event": last_stock_event}, "last_break": last_break, "last_pickup": last_pickup, "last_craft": last_craft, "last_place": last_place, "last_non_sample_event": last_non_sample, "last_observe_resource_tick": observe_last_tick, "post_stone_breaks": {"count": len(breaks_after), "blocks": dict(blocks_after), "tools": dict(tools_after), "zero_stone_breaks": not any(x["block_before"] in ("minecraft:stone", "minecraft:deepslate") for x in breaks_after)}, "post_stone_pickups": {"count": len(pickups_after), "items": dict(pickup_after_items), "cobblestone_pickups": [x for x in pickups_after if x["item"] == "minecraft:cobblestone"]}, "cobblestone_stock_changes": cobble_changes, "furnace_crafted": False, "furnace_placed": False, "final_inventory_has_furnace": bool(final_sample_stock and final_sample_stock.get("minecraft:furnace")), "final_inventory_has_iron_pickaxe": bool(final_sample_stock and final_sample_stock.get("minecraft:iron_pickaxe"))},
        "server_work": {"portfolio_first_furnace": server_json["portfolio_first_furnace"], "l1_goals_with_furnace_count": len(server_json["l1_goals"]), "facility_site_furnace": server_json["facility_site_furnace"], "furnace_missions": {"count": len(server_json["furnace_missions"]), "first": server_json["furnace_missions"][0] if server_json["furnace_missions"] else None, "last": server_json["furnace_missions"][-1] if server_json["furnace_missions"] else None, "all": server_json["furnace_missions"]}, "furnace_paused_count": len(server_json["furnace_paused"]), "furnace_paused_reasons": server_json["furnace_paused_reasons"], "furnace_mission_decisions": server_json["furnace_decisions"], "mission_assigned_counts": server_json["mission_assigned_counts"], "all_decision_counts": server_json["all_decision_counts"], "decision_counts_after_stone": server_json["decision_counts_after_stone"], "decision_counts_after_last_effective": server_json["decision_counts_after_last_effective"], "mine_planned_after_stone": planned_after_stone, "mine_terminal_after_stone": terminal_after_stone, "mine_geometry_observed": server_json["mine_observed"], "mine_service_approach": server_json["mine_approach"], "l0_furnace_root_count": len(server_json["l0_furnace_root"]), "l0_furnace_root_first": server_json["l0_furnace_root"][0] if server_json["l0_furnace_root"] else None, "l0_furnace_root_last": server_json["l0_furnace_root"][-1] if server_json["l0_furnace_root"] else None, "task_blocked_after_stone": server_json["task_blocked_after_stone"], "survey_results_after_stone": server_json["survey_results_after_stone"], "survey_results_after_last_effective": server_json["survey_results_after_last_effective"], "survey_offer_gates_after_last_effective": server_json["survey_offer_gates_after_last_effective"], "blocked_goal_reasons": server_json["blocked_goal_reasons"], "last_work_tick": server_json["last_work_tick"]},
        "drop_provenance": {"verdict": "DROP_ENTITY_QUANTITY_EVOLUTION_UNRESOLVED" if growth_incidents else "NO_QUANTITY_EVOLUTION_OBSERVED", "growth_incident_count": len(growth_incidents), "merge_evidence_events": len(drop_snap["merges"]), "unattributed_inventory": dict(unattributed), "pickup_count": len(drop_snap["pickups"]), "entity_count": len(drop_snap["entities"]), "focus": incident_focus},
        "findings": findings,
    }
    # Timeline: measurement key events plus native work-log milestones.
    timeline = []
    for row in late_events:
        if row["event"] in ("SAMPLE", "OBSERVE_RESOURCE") and row.get("tick") != stone_tick:
            continue
        timeline.append({"tick": row["tick"], "source": "measurement", "kind": row["event"], "line": row["line"], "detail": {k: v for k, v in row.items() if k not in ("tick", "source", "kind", "line")}})
    for x in cobble_changes:
        timeline.append({"tick": x["tick"], "source": "measurement", "kind": "STOCK_COBBLESTONE", "line": x["line"], "detail": x["delta"]})
    if stone_tick is not None:
        timeline.append({"tick": stone_tick, "source": "measurement", "kind": "STONE_PICK_CRAFTED", "line": stone_line, "detail": {"recipe": "minecraft:stone_pickaxe"}})
    if server_json["portfolio_first_furnace"]:
        pf = server_json["portfolio_first_furnace"]; timeline.append({"tick": pf["tick"], "source": "server", "kind": "PORTFOLIO_FURNACE_ENTERED", "line": pf["line"], "detail": pf["raw"]})
    for x in furnace_sites: timeline.append({"tick": x["tick"], "source": "server", "kind": "L2_FACILITY_SITE_FURNACE", "line": x["line"], "detail": x})
    for x in server_json["furnace_missions"]: timeline.append({"tick": x["tick"], "source": "server", "kind": "FURNACE_MISSION_ASSIGNED", "line": x["line"], "detail": x})
    for x in server_json["furnace_paused"]: timeline.append({"tick": x["tick"], "source": "server", "kind": "FURNACE_MISSION_PAUSED", "line": x["line"], "detail": x})
    for x in server_json["mine_planned"]: timeline.append({"tick": x["tick"], "source": "server", "kind": "L2_MINE_PLANNED", "line": x["line"], "detail": x})
    for x in server_json["mine_terminal"]: timeline.append({"tick": x["tick"], "source": "server", "kind": "MINE_PROJECT_TERMINAL", "line": x["line"], "detail": x})
    for x in server_json["l0_furnace_root"]: timeline.append({"tick": x["tick"], "source": "server", "kind": "L0_FURNACE_ROOT", "line": x["line"], "detail": x})
    timeline.sort(key=lambda r: (r["tick"] if r["tick"] is not None else -1, 0 if r["source"] == "measurement" else 1, r.get("line") or 0))
    phases = {}
    def phase(name, predicate):
        rows = [r for r in timeline if predicate(r)]
        phases[name] = {"count": len(rows), "first_tick": rows[0]["tick"] if rows else None, "last_tick": rows[-1]["tick"] if rows else None, "first_line": rows[0]["line"] if rows else None, "last_line": rows[-1]["line"] if rows else None}
    phase("before_stone_pick", lambda r: r["tick"] is not None and (stone_tick is None or r["tick"] < stone_tick))
    phase("stone_pick_to_furnace_site", lambda r: stone_tick is not None and furnace_sites and stone_tick <= r["tick"] < furnace_sites[0]["tick"])
    phase("furnace_site_to_first_mission", lambda r: furnace_sites and server_json["furnace_missions"] and furnace_sites[0]["tick"] <= r["tick"] < server_json["furnace_missions"][0]["tick"])
    phase("first_furnace_mission_active", lambda r: server_json["furnace_missions"] and server_json["furnace_paused"] and server_json["furnace_missions"][0]["tick"] <= r["tick"] <= server_json["furnace_paused"][0]["tick"])
    phase("after_last_positive_stock_change", lambda r: last_positive is not None and r["tick"] is not None and r["tick"] > last_positive["tick"])
    timeline_json = {"schema": "skylyn-rg4-a-r1-technology-timeline/1", "generated_utc": diagnostic["generated_utc"], "run": str(run), "clock_check": diagnostic["clock_check"], "phases": phases, "milestones": {"stone_pick_crafted": {"tick": stone_tick, "line": stone_line}, "furnace_portfolio_first": server_json["portfolio_first_furnace"], "furnace_site_first": furnace_sites[0] if furnace_sites else None, "furnace_mission_first": server_json["furnace_missions"][0] if server_json["furnace_missions"] else None, "last_positive_stock_change": last_positive, "last_break": last_break, "last_pickup": last_pickup, "last_non_sample_event": last_non_sample}, "timeline": timeline}
    incident_json = {"schema": "skylyn-rg4-a-r1-drop-provenance/1", "generated_utc": diagnostic["generated_utc"], "run": str(run), "verdict": diagnostic["drop_provenance"]["verdict"], "policy": "Observed entity quantity, source-credited quantity and inventory-confirmed quantity are separate. Quantity growth without a native merge observation is inventory-confirmed only; source remains UNKNOWN and is never used to credit mining.", "merge_evidence_events": drop_snap["merges"], "incident_focus": incident_focus, "entities": drop_snap["entities"], "pickups": drop_snap["pickups"], "incidents": drop_snap["incidents"], "unattributed_inventory": dict(unattributed)}
    out.mkdir(parents=True, exist_ok=False)
    for name, payload in (("full-run-diagnostic.json", diagnostic), ("technology-stage-timeline.json", timeline_json), ("drop-provenance-incident.json", incident_json)):
        (out / name).write_text(json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"out": str(out), "verdict": diagnostic["drop_provenance"]["verdict"], "stone_pick_tick": stone_tick, "furnace_site_first": furnace_sites[0]["tick"] if furnace_sites else None, "furnace_mission_first": server_json["furnace_missions"][0]["tick"] if server_json["furnace_missions"] else None, "post_stone_breaks": len(breaks_after), "mine_planned_after_stone": len(planned_after_stone), "mine_terminal_after_stone": len(terminal_after_stone), "original_status": diagnostic["original_verdict"]["status"]}, ensure_ascii=False))

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--run", required=True, type=pathlib.Path)
    p.add_argument("--out", required=True, type=pathlib.Path)
    a = p.parse_args()
    audit(a.run, a.out)
    return 0
if __name__ == "__main__":
    sys.exit(main())
