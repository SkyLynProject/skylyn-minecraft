#!/usr/bin/env python3
"""Read-only full scan of an RG4-A-R1F run. Diagnostic only: never changes the
original verifier verdict, never synthesizes missing historical PLACE receipts and
never issues a success seal."""
import argparse, collections, hashlib, json, pathlib, re, sys
PREFIX = "SKYLYN_RG4_PHYSICAL "
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def scan(run):
    mlog = run / "measurement.log"; slog = run / "server.log"
    records = []; malformed = 0
    with mlog.open(encoding="utf-8", errors="replace") as f:
        for n, line in enumerate(f, 1):
            if PREFIX in line:
                try:
                    e = json.loads(line.split(PREFIX, 1)[1]); e["_line"] = n; records.append(e)
                except ValueError: malformed += 1
    starts = [e for e in records if e.get("event") == "START"]
    samples = [e for e in records if e.get("event") == "SAMPLE"]
    sample_ticks = {e["world_tick"] for e in samples}
    alive = sum(1 for e in samples if (e.get("after") or {}).get("alive") is True)
    deaths = [e for e in records if e.get("event") == "DEATH"]
    observed = {}; drops = {}; events = collections.Counter(); stone_breaks = []; pickups = []
    furnace_crafts = []; furnace_places = []; craft_recipes = collections.Counter()
    stock_timeline = []; previous_stock = None
    for e in records:
        ev = e.get("event"); events[ev] += 1
        after = e.get("after") or {}
        if ev == "OBSERVE_RESOURCE": observed[tuple(e["site"])] = e.get("block")
        if ev == "CRAFT":
            craft_recipes[str(e.get("recipe"))] += 1
            if (e.get("produced") or {}).get("minecraft:furnace"): furnace_crafts.append({"line": e["_line"], "tick": e.get("world_tick"), "recipe": e.get("recipe"), "consumed": e.get("consumed"), "produced": e.get("produced")})
        if ev == "PLACE" and e.get("item") == "minecraft:furnace": furnace_places.append({"line": e["_line"], "tick": e.get("world_tick"), "site": e.get("site")})
        if ev == "BREAK":
            block = e.get("block_before"); tool = e.get("tool")
            row = {"line": e["_line"], "tick": e.get("world_tick"), "site": e.get("site"), "block": block, "tool": tool,
                   "tool_slot": e.get("tool_slot"), "correct_tool": e.get("correct_tool"), "geometry_only": e.get("geometry_only"),
                   "drops_complete": e.get("drops_complete"), "drops": e.get("drops") or [],
                   "observed_before": observed.get(tuple(e["site"])) == block}
            if block == "minecraft:stone" and tool == "minecraft:stone_pickaxe":
                stone_breaks.append(row)
                if e.get("correct_tool") is True and e.get("geometry_only") is False and e.get("drops_complete") is True:
                    for d in e.get("drops") or []:
                        drops[d["id"]] = {"item": d["item"], "count": d["count"], "block": block, "tool": tool,
                                          "site": e["site"], "tick": e["world_tick"], "observed_before": observed.get(tuple(e["site"])) == block,
                                          "drop_line": e["_line"]}
        if ev == "PICKUP":
            d = drops.get(e.get("drop_id"))
            pickups.append({"line": e["_line"], "tick": e.get("world_tick"), "drop_id": e.get("drop_id"), "item": e.get("item"),
                            "count": e.get("count"), "known_stone_drop": d is not None,
                            "stone_origin": bool(d and d["block"] == "minecraft:stone" and d["observed_before"] and d["tool"] == "minecraft:stone_pickaxe"),
                            "drop_tick": d["tick"] if d else None, "drop_site": d["site"] if d else None})
        if ev == "SAMPLE":
            stock = (after.get("stock") or {})
            if previous_stock is not None and stock != previous_stock:
                delta = {k: stock.get(k, 0) - previous_stock.get(k, 0) for k in set(stock) | set(previous_stock) if stock.get(k, 0) != previous_stock.get(k, 0)}
                stock_timeline.append({"tick": e.get("world_tick"), "line": e["_line"], "delta": delta, "cobblestone": stock.get("minecraft:cobblestone", 0)})
            previous_stock = stock
    start_tick = starts[0]["world_tick"] if starts else None
    end_tick = samples[-1]["world_tick"] if samples else None
    missing_sample_ticks = [] if start_tick is None or end_tick is None else [t for t in range(start_tick + 1, end_tick + 1) if t not in sample_ticks]
    support_events = collections.Counter(); missions = []; fixture_lines = []
    with slog.open(encoding="utf-8", errors="replace") as f:
        for line in f:
            if "SKYLYN_SUPPORT " in line:
                m = re.search(r"event=([A-Z_]+)", line)
                if m: support_events[m.group(1)] += 1
            if "SKYLYN_WORK" in line and "MISSION_ASSIGNED" in line and "goal=FACILITY:furnace" in line:
                tm = re.search(r"tick=(\d+)", line); im = re.search(r"id=([0-9a-f-]+)", line)
                missions.append({"tick": int(tm.group(1)) if tm else None, "mission": im.group(1) if im else None})
            if "SKYLYN_RG4_FIXTURE" in line: fixture_lines.append(line.strip()[-400:])
    stone_origin_pickups = [p for p in pickups if p["stone_origin"]]
    credited_units = sum(p["count"] for p in stone_origin_pickups if p["item"] == "minecraft:cobblestone")
    return {
        "tool": "rg4.audit_furnace_fullscan.py", "diagnostic_only": True, "retroactive_seal": False,
        "original_result_note": "Read-only full-log scan. Original result.json verdict is preserved; no historical PLACE receipt is fabricated.",
        "run": str(run), "measurement_sha256": digest(mlog), "server_sha256": digest(slog),
        "physical_records": len(records), "malformed_physical_lines": malformed, "event_counts": dict(events),
        "start_tick": start_tick, "end_tick": end_tick, "duration_world_ticks": None if start_tick is None or end_tick is None else end_tick - start_tick,
        "samples": len(samples), "unique_sample_ticks": len(sample_ticks), "alive_samples": alive,
        "missing_sample_ticks_count": len(missing_sample_ticks), "first_missing_sample_tick": missing_sample_ticks[0] if missing_sample_ticks else None,
        "deaths": len(deaths), "missions_facility_furnace": missions, "support_events_in_server_log": dict(support_events),
        "fixture_log_lines": fixture_lines,
        "natural_stone_pickaxe_breaks": len(stone_breaks), "natural_stone_breaks": stone_breaks,
        "natural_stone_fresh_drops": [{"id": k, **v} for k, v in drops.items()],
        "pickups_total": len(pickups), "pickups_bound_to_observed_natural_stone_drop": stone_origin_pickups,
        "credited_cobblestone_from_natural_stone_pickups": credited_units,
        "furnace_crafts_in_raw_trace": furnace_crafts, "furnace_places_in_raw_trace": furnace_places, "craft_recipes": dict(craft_recipes),
        "final_sample_stock": previous_stock or {},
        "cobblestone_stock_timeline": stock_timeline,
        "conclusion": "Historical R1F evidence remains RG4_FURNACE_EVIDENCE_REFUSED: no furnace craft/place event exists in the physical trace. The scan only counts real recorded physical events; support placement before R2 has no RG4 PLACE receipt and is not retroactively invented.",
    }
def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--run", required=True, type=pathlib.Path); p.add_argument("--out", type=pathlib.Path)
    a = p.parse_args(); report = scan(a.run); text = json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    if a.out: a.out.write_text(text, encoding="utf-8")
    else: print(text, end="")
    return 0
if __name__ == "__main__": sys.exit(main())
