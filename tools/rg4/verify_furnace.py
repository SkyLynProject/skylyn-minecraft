#!/usr/bin/env python3
"""Independent RG4-A-R1F target verifier: STONE_PICK_TO_FURNACE_NATIVE_OBSERVED.

This verifier is independent from the full-chain RG4-A initial conditions. It
requires the fixture start (food 32, stone pickaxe 1, cobblestone 2, real
crafting table registered before START), source-credited native stone mining,
at least 6 credited cobblestone, real furnace craft at the fixture table, real
furnace placement and a server-side block probe. Unknown growth / ambiguous
drop provenance never counts toward the 6 required cobblestone.
"""
import argparse, collections, hashlib, json, pathlib, re, sys
try:
    from .verify_technology import PREFIX, AIR, TABLE, FURNACE, COBBLE, BREAD, STONE, key, stack, snapshot, delta, point, integer, uuid_ok, require
    from .drop_provenance import DropLedger
except ImportError:
    from verify_technology import PREFIX, AIR, TABLE, FURNACE, COBBLE, BREAD, STONE, key, stack, snapshot, delta, point, integer, uuid_ok, require
    from drop_provenance import DropLedger
SEED = 19970823; FOOD = 32; RADIUS = 64; MAX_TICKS = 12000; DEPTH = 8; ORE_Y = 48
PROBE_MARKER = "RG4_R1F_FURNACE_PRESENT"
INITIAL_STOCK = {BREAD: 32, STONE: 1, COBBLE: 2}
EVENT_OK = {"START", "SAMPLE", "OBSERVE_RESOURCE", "BREAK", "PICKUP", "CRAFT", "PLACE", "DROP_MERGE"}
def stock_delta(before,after):
    return {k:after.get(k,0)-before.get(k,0) for k in set(before)|set(after) if after.get(k,0)!=before.get(k,0)}

def read_records(path):
    records = []; errors = []
    with path.open(encoding="utf-8", errors="strict") as f:
        for n, line in enumerate(f, 1):
            if "SKYLYN_RG4_TRACE_ERROR" in line: errors.append("trace error at line %d" % n)
            if PREFIX in line:
                try:
                    e = json.loads(line.split(PREFIX, 1)[1]); e["_line"] = n; records.append(e)
                except (ValueError, TypeError, AttributeError): errors.append("malformed trace line %d" % n)
    return records, errors

def read_work(path):
    """Read native work/fixture/probe lines from server.log (all bound by hash)."""
    out = {"fixture": [], "controlled_fixture": [], "missions": [], "mine_plan": [], "mine_term": [], "mine_gates": [], "return_checks": [], "probe_seen": False, "probe_lines": []}
    ev = re.compile(r"event=([A-Z_0-9]+)"); tick = re.compile(r"tick=(\d+)")
    with path.open(encoding="utf-8", errors="replace") as f:
        for line_no, line in enumerate(f, 1):
            if "SKYLYN_RG4_FIXTURE " in line:
                m = re.search(r"SKYLYN_RG4_FIXTURE actor=([0-9a-f-]+) table=(-?\d+), (-?\d+), (-?\d+) bread=(\d+) stone_pickaxe=(\d+) cobblestone=(\d+)", line)
                if m:
                    so = re.search(r"stone_outcrop=(\d+)", line)
                    out["fixture"].append({"actor": m.group(1), "table": [int(m.group(2)), int(m.group(3)), int(m.group(4))], "bread": int(m.group(5)), "stone_pickaxe": int(m.group(6)), "cobblestone": int(m.group(7)), "stone_outcrop": int(so.group(1)) if so else 0, "line": line_no})
            if "SKYLYN_RG4_FIXTURE_CONTROLLED " in line:
                kind = re.search(r"kind=([^ ]+)", line); blocks = re.search(r"blocks=(\d+)", line)
                nd = re.search(r"natural_discovery=(true|false)", line); src = re.search(r"source=([^ ]+)", line)
                if kind: out["controlled_fixture"].append({"kind": kind.group(1), "blocks": int(blocks.group(1)) if blocks else 0, "natural_discovery": nd.group(1) if nd else None, "source": src.group(1) if src else None, "line": line_no})
            if PROBE_MARKER in line:
                if "say RG4_R1F_FURNACE_PRESENT" not in line:
                    out["probe_seen"] = True; out["probe_lines"].append({"line": line_no, "text": line.strip()[-300:]})
            if "SKYLYN_WORK" not in line: continue
            tm = tick.search(line); em = ev.search(line)
            if not tm or not em: continue
            t = int(tm.group(1)); e = em.group(1)
            if e == "MISSION_ASSIGNED" and "goal=FACILITY:furnace" in line:
                i = re.search(r"id=([0-9a-f-]+)", line); out["missions"].append({"tick": t, "line": line_no, "mission": i.group(1) if i else None})
            elif e == "L2_MINE_PLANNED":
                p = re.search(r"project=([0-9a-f-]+)", line); en = re.search(r"entrance=(-?\d+), (-?\d+), (-?\d+)", line)
                out["mine_plan"].append({"tick": t, "line": line_no, "project": p.group(1) if p else None, "entrance": [int(en.group(1)), int(en.group(2)), int(en.group(3))] if en else None, "mode": "descending" if "mode=descending" in line else "level"})
            elif e == "MINE_PROJECT_TERMINAL":
                p = re.search(r"project=([0-9a-f-]+)", line); r = re.search(r"removed=(\d+)", line); g = re.search(r"geometry_progress=(\d+)", line); rs = re.search(r"reason=([^ ]+)", line)
                out["mine_term"].append({"tick": t, "line": line_no, "project": p.group(1) if p else None, "removed": int(r.group(1)) if r else None, "geometry_progress": int(g.group(1)) if g else None, "reason": rs.group(1) if rs else None})
            elif e == "MINE_OFFER_GATE":
                goal = re.search(r"goal=([^ ]+)", line); gate = re.search(r"gate=([^ ]+)", line); denial = re.search(r"actual_denial=([^ ]+)", line)
                out["mine_gates"].append({"tick": t, "line": line_no, "goal": goal.group(1) if goal else None, "gate": gate.group(1) if gate else None, "actual_denial": denial.group(1) if denial else None})
            elif e == "MINE_RETURN_GEOMETRY":
                p = re.search(r"project=([0-9a-f-]+)", line); s = re.search(r"state=([^ ]+)", line)
                out["return_checks"].append({"tick": t, "line": line_no, "project": p.group(1) if p else None, "state": s.group(1) if s else None})
    return out

def analyze(records, work):
    marks = {}; issues = []; prior = None; actor = None; start_y = None; start_tick = None; dimension = None; samples = set(); prev_tick = (-1, -1)
    receipts = set(); observed = {}; placed = {}; drops = {}; ledger = DropLedger(); unattributed = collections.Counter()
    credited_cobble = 0; cobble_credit_origins = []; stone_breaks = 0; furnace_crafted = None; furnace_placed = None
    def mark(name, e):
        if name not in marks: marks[name] = {"line": e["_line"], "world_tick": e["world_tick"], "receipt": e["receipt"]}
    try:
        for e in records:
            event = e["event"]; w = e["world_tick"]; t = e["server_tick"]
            require(event in EVENT_OK, "unexpected physical event " + str(event))
            require(e["schema"] == 1 and integer(w) and integer(t), "invalid clock/schema")
            require(w >= prev_tick[0] and t >= prev_tick[1], "nonmonotonic clocks"); prev_tick = (w, t)
            require(uuid_ok(e["receipt"]) and e["receipt"] not in receipts, "duplicate or invalid receipt"); receipts.add(e["receipt"])
            if event == "START":
                require(actor is None and uuid_ok(e["actor"]), "multiple start or invalid actor")
                actor = e["actor"]; dimension = e["dimension"]
                require(dimension == "minecraft:overworld" and e["profile"] == "TECHNOLOGY" and e["seed"] == SEED and e["initial_food"] == FOOD and e["radius"] == RADIUS, "start plan mismatch")
                require(e["before"] is None, "start before must be null")
                after, _ = snapshot(e["after"])
                require(dict(after) == INITIAL_STOCK, "fixture initial stock mismatch: " + str(dict(after)))
                require(uuid_ok(e["group"]), "missing group")
                start_tick = w; start_y = e["after"]["pos"][1]; prior = after; mark("start", e); continue
            require(actor is not None and e["actor"] == actor and e["dimension"] == dimension, "actor/dimension drift or event before START")
            require(w - start_tick <= MAX_TICKS, "measurement budget exceeded")
            require(event != "DEATH", "actor death")
            a, aslots = snapshot(e["after"])
            b, bslots = snapshot(e["before"]) if e["before"] is not None else (None, {})
            if event == "SAMPLE":
                require(e["before"] is None, "sample has unexpected pre-state")
                d = stock_delta(prior, a)
                require(all(v <= 0 for v in d.values()) and all(k == BREAD for k in d), "unattributed sample stock change: " + str(d))
                samples.add(w); prior = a; continue
            if event == "OBSERVE_RESOURCE":
                require(e["before"] is None, "observe has unexpected pre-state")
                require(stock_delta(prior, a) == {}, "observe changed stock")
                pos = point(e["site"]); observed[pos] = e["block"]; prior = a; continue
            require(b is not None, "missing pre-state for " + event)
            require(dict(b) == dict(prior), "pre-state does not match previous physical snapshot")
            if event == "DROP_MERGE":
                require(stock_delta(b, a) == {}, "merge changed actor stock")
                res = ledger.merge(e); require(res.get("status") == "ACCEPTED", res.get("reason", "DROP_MERGE_REJECTED"))
                prior = a; continue
            if event == "BREAK":
                pos = point(e["site"]); block = e["block_before"]; tool = e["tool"]; slot = e["tool_slot"]
                require(e["block_after"] in (AIR, key("cave_air"), key("void_air")) and block not in (AIR, key("cave_air"), key("void_air")), "break world state unconfirmed")
                tool_ev = stack(e["tool_before"]); require(tool_ev[0] == tool, "tool identity mismatch")
                if slot >= 0:
                    require(slot in bslots and all(bslots[slot][k] == e["tool_before"][k] for k in ("item", "count", "damage", "max_damage")), "tool not in actual source slot")
                else: require(slot == -1 and tool == AIR, "invalid empty-hand")
                require(not any(v > 0 for v in stock_delta(b, a).values()), "break directly credited backpack")
                drops_complete = e.get("drops_complete") is True; geometry_only = e.get("geometry_only") is not False; correct_tool = e.get("correct_tool") is True
                if drops_complete and not geometry_only and correct_tool:
                    for d in e.get("drops") or []:
                        require(uuid_ok(d["id"]) and d["id"] not in drops and integer(d["count"]) and d["count"] > 0, "invalid/duplicate fresh drop")
                        ok, why = ledger.register_drop(d["id"], d["item"], d["count"], w, line=e["_line"], meta={"block": block, "tool": tool, "site": list(pos)})
                        require(ok, why)
                        drops[d["id"]] = {"item": d["item"], "block": block, "tool": tool, "site": pos, "tick": w, "actor_y": e["after"]["pos"][1], "observed": observed.get(pos) == block, "line": e["_line"], "correct_tool": True}
                if block == key("stone") and tool == STONE and correct_tool and drops_complete and not geometry_only: stone_breaks += 1
                prior = a; continue
            if event == "PICKUP":
                k = e["item"]; n = e["count"]
                require(integer(n) and n > 0 and all(integer(e[x]) for x in ("source_before", "source_after", "destination_before", "destination_after")), "bad pickup counts")
                require(e["source_before"] - e["source_after"] == n == e["destination_after"] - e["destination_before"], "pickup debit/credit mismatch")
                delta(b, a, {k: n})
                res = ledger.pickup(e["drop_id"], k, n, e["source_before"], e["source_after"], e["destination_before"], e["destination_after"], w, line=e["_line"])
                require(res["status"] != "REJECTED", res["reasons"][0] if res["reasons"] else "pickup rejected")
                if res["source_unknown"] > 0: unattributed[k] += res["source_unknown"]
                for origin, qty in res.get("confirmed_by_origin", {}).items():
                    d = drops.get(origin); require(d is not None and d["item"] == k and w >= d["tick"], "critical pickup not bound to native fresh drop")
                    if k == COBBLE and d["block"] == key("stone") and d["tool"] == STONE and d["correct_tool"] and d["observed"]:
                        credited_cobble += qty; cobble_credit_origins.append({"origin": origin, "qty": qty, "tick": w, "line": e["_line"]})
                prior = a; continue
            if event == "CRAFT":
                require(isinstance(e["recipe"], str) and e["recipe"].startswith("minecraft:"), "craft not native named recipe")
                cons = e["consumed"]; prod = e["produced"]
                require(isinstance(cons, dict) and isinstance(prod, dict) and all(integer(v) and v > 0 for v in list(cons.values()) + list(prod.values())), "bad craft quantities")
                expected = collections.Counter(prod); expected.subtract(cons); delta(b, a, expected)
                require(all(b[k] >= n for k, n in cons.items()), "missing craft input")
                if prod.get(FURNACE) == 1:
                    require(cons == {COBBLE: 8}, "furnace craft must consume exactly 8 cobblestone")
                    require(e["station"] is not None and e["station_block"] == TABLE, "furnace craft without real placed crafting table")
                    fixtures = work.get("fixture") or []
                    require(fixtures and point(e["station"]) == tuple(fixtures[0]["table"]), "furnace craft station is not the fixture table")
                    furnace_crafted = {"tick": w, "line": e["_line"], "station": e["station"], "consumed": cons, "produced": prod}; mark("furnace_crafted", e)
                prior = a; continue
            if event == "PLACE":
                k = e["item"]; pos = point(e["site"])
                require(e["block_before"] in (AIR, key("cave_air"), key("void_air")) and e["block_after"] == k, "placement not confirmed")
                require(e.get("placement_role") in (None, "TEMPORARY_SUPPORT", "TERRAIN_GAP", "RETURN_GAP"), "unknown placement role")
                delta(b, a, {k: -1}); placed[pos] = k
                if k == FURNACE:
                    furnace_placed = {"tick": w, "line": e["_line"], "site": list(pos)}; mark("furnace_placed", e)
                prior = a; continue
    except (KeyError, ValueError, TypeError, IndexError, AttributeError) as exc:
        issues.append({"line": e.get("_line") if "e" in locals() else None, "reason": str(exc)})
    end = records[-1].get("world_tick", 0) if records else 0; last = records[-1] if records else {}
    missing = []
    fixtures = work.get("fixture") or []
    if not (fixtures and fixtures[0]["actor"] == actor and fixtures[0]["bread"] == 32 and fixtures[0]["stone_pickaxe"] == 1 and fixtures[0]["cobblestone"] == 2): missing.append("fixture_initialization")
    controlled = [c for c in work.get("controlled_fixture", []) if c.get("kind") == "stone_outcrop" and c.get("blocks", 0) >= 8 and c.get("natural_discovery") == "false"]
    if not (fixtures and fixtures[0].get("stone_outcrop", 0) >= 8 and controlled): missing.append("controlled_stone_outcrop_fixture")
    missions = [m for m in work.get("missions", []) if start_tick is not None and start_tick <= m["tick"] <= end]
    if not missions: missing.append("furnace_mission_assigned")
    if stone_breaks == 0: missing.append("native_stone_break")
    if credited_cobble < 6: missing.append("six_credited_cobblestone")
    if furnace_crafted is None: missing.append("furnace_crafted")
    if furnace_placed is None: missing.append("furnace_placed")
    probe_ok = bool(work.get("probe_seen")) and furnace_placed is not None
    if not probe_ok: missing.append("server_probe_furnace")
    if last.get("event") != "SAMPLE": missing.append("terminal_alive_sample")
    if start_tick is None or any(w not in samples for w in range(start_tick + 1, end + 1)): missing.append("continuous_alive_samples")
    # Mine mechanism sub-ruling (never converts a non-observed furnace result into success).
    plans = work.get("mine_plan", []); terms = work.get("mine_term", []); gates = work.get("mine_gates", []); returns = work.get("return_checks", [])
    descending = {p["project"] for p in plans if p.get("mode") == "descending" and p.get("project")}
    usable_returns = {r["project"] for r in returns if r.get("state") == "USABLE_GEOMETRY"}
    advance = [t for t in terms if t.get("project") in descending and (t.get("removed") or 0) > 0 and (t.get("geometry_progress") or 0) > 2 and t.get("project") in usable_returns]
    tech_gates = [g for g in gates if g.get("goal") == "TECHNOLOGY_FURNACE"]
    blocked = [g for g in tech_gates if g.get("gate") not in (None, "offered")] + [t for t in terms if t.get("project") in descending and t.get("reason") == "stalled"]
    if advance:
        mine_verdict = "DESCENDING_SECTION_ADVANCE_OBSERVED"
    elif blocked:
        mine_verdict = "DESCENDING_SECTION_BLOCKED"
    else:
        mine_verdict = "DESCENDING_SECTION_NOT_EXERCISED"
    first_gate = tech_gates[0] if tech_gates else None
    missing = sorted(set(missing))
    return {"status": "RG4_FURNACE_EVIDENCE_REFUSED" if issues else ("RG4_FURNACE_TARGET_OBSERVED" if not missing else "RG4_FURNACE_TARGET_NOT_OBSERVED"),
            "issues": issues, "missing": missing, "marks": marks, "actor": actor, "initial_y": start_y, "start_tick": start_tick, "end_tick": end, "duration_world_ticks": None if start_tick is None else end - start_tick, "samples": len(samples),
            "initial_stock": INITIAL_STOCK, "credited_cobblestone": credited_cobble, "credited_cobblestone_origins": cobble_credit_origins, "unattributed_inventory": dict(unattributed),
            "stone_breaks": stone_breaks, "furnace_crafted": furnace_crafted, "furnace_placed": furnace_placed, "fixture": fixtures[0] if fixtures else None, "furnace_missions": missions, "probe_seen": probe_ok, "probe_lines": work.get("probe_lines", []),
            "mine_mechanism": {"verdict": mine_verdict, "planned_projects": len(plans), "descending_projects": len(descending), "terminal_rows": terms, "first_gate": first_gate, "gate_rows": tech_gates, "return_checks": returns},
            "scope": "targeted mechanism witness only; not full wood-to-iron chain, release or performance certification"}

def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def replay_result(out):
    plan = json.loads((out / "plan.json").read_text(encoding="utf-8")); meta = json.loads((out / "meta.json").read_text(encoding="utf-8")); receipt = json.loads((out / "build-receipt.json").read_text(encoding="utf-8"))
    records, errors = read_records(out / "measurement.log"); work = read_work(out / "server.log"); report = analyze(records, work); issues = report["issues"] + errors
    def check(ok, msg):
        if not ok: issues.append(msg)
    check(plan.get("seed") == SEED and plan.get("ticks") == MAX_TICKS and plan.get("initial_food") == FOOD and plan.get("work_radius") == RADIUS and plan.get("profile") == "technology" and plan.get("screen") == "RG4_A_R1F_STONE_PICK_TO_FURNACE", "plan constants differ")
    check(plan.get("receipt_sha256") == digest(out / "build-receipt.json") and receipt.get("jar_sha256") == plan.get("jar_sha256") and receipt.get("source_before") == receipt.get("source_after") == plan.get("source") and receipt.get("inputs_before") == receipt.get("inputs_after") == plan.get("inputs") and receipt.get("rebuilt") is True and all(receipt.get(k) == "PASS" for k in ("core", "python", "host_build", "jar")), "receipt binding invalid")
    plan_outcrop = (plan.get("fixture") or {}).get("stone_outcrop") or {}
    check(plan_outcrop.get("controlled") is True and isinstance(plan_outcrop.get("blocks"), int) and plan_outcrop.get("blocks") >= 8, "plan controlled stone outcrop fixture missing")
    for name, field in (("server.log", "server_log_sha256"), ("measurement.log", "measurement_log_sha256"), ("console-commands.jsonl", "console_sha256")):
        check((out / name).is_file() and digest(out / name) == meta.get(field), "raw hash mismatch: " + name)
    with (out / "measurement.log").open("rb") as m, (out / "server.log").open("rb") as raw:
        while True:
            chunk = m.read(1024 * 1024)
            if not chunk: break
            if raw.read(len(chunk)) != chunk: issues.append("measurement not raw prefix"); break
    check(meta.get("process_exited") is True and meta.get("reader_joined") is True and meta.get("exit_code") == 0 and meta.get("stop_attempts") == ["stop_sent"] and meta.get("spawn_count") == 1, "lifecycle not clean")
    raw_text = (out / "server.log").read_text(encoding="utf-8"); check("Stopping the server" in raw_text and "Stopping server" in raw_text, "missing native stop acknowledgement")
    if records: check(meta.get("start_world_tick") == records[0]["world_tick"] and meta.get("end_world_tick") == records[-1]["world_tick"], "measurement boundary mismatch")
    anchor = meta.get("world_spawn"); commands = []
    if (out / "console-commands.jsonl").is_file():
        for line in (out / "console-commands.jsonl").read_text(encoding="utf-8").splitlines():
            row = json.loads(line); check(row.get("written") is True, "unconfirmed console write"); commands.append(row.get("command"))
    if isinstance(anchor, list) and len(anchor) == 3 and all(type(v) is int for v in anchor):
        x, y, z = anchor; coord = f"{x-80} {z-80} {x+80} {z+80}"
        base = ["skylyn version", "execute in minecraft:overworld run skylyn field_origin", "execute in minecraft:overworld run forceload add " + coord, f"execute in minecraft:overworld positioned {x+.5} 0 {z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival 1 technology {RADIUS}"]
        tail = ["execute in minecraft:overworld run forceload remove " + coord, "stop"]
        middle = commands[len(base):len(commands)-len(tail)] if len(commands) >= len(base) + len(tail) else []
        check(commands[:len(base)] == base and commands[-len(tail):] == tail, "unexpected console command sequence")
        if report["furnace_placed"]:
            fx, fy, fz = report["furnace_placed"]["site"]; probe = f"execute in minecraft:overworld if block {fx} {fy} {fz} minecraft:furnace run say {PROBE_MARKER}"
            check(middle == [probe], "missing/incorrect furnace server probe command")
        else: check(middle == [], "probe command without furnace placement")
    else: issues.append("missing origin")
    if report["furnace_placed"] and meta.get("reason") != "FIRST_NATIVE_FURNACE_PLACED_PROBE_CONFIRMED": issues.append("success stop reason missing")
    report["issues"] = issues
    if issues: report["status"] = "RG4_FURNACE_EVIDENCE_REFUSED"
    report["measurement_sha256"] = meta.get("measurement_log_sha256"); report["raw_sha256"] = meta.get("server_log_sha256"); report["plan_sha256"] = digest(out / "plan.json"); report["receipt_sha256"] = plan.get("receipt_sha256"); report["jar_sha256"] = plan.get("jar_sha256"); report["meta_sha256"] = digest(out / "meta.json")
    return report

def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--run", required=True, type=pathlib.Path); p.add_argument("--out", required=True, type=pathlib.Path); a = p.parse_args()
    if a.out.exists(): p.error("output exists")
    report = replay_result(a.run); a.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8"); print(report["status"], "missing=", report["missing"], "issues=", report["issues"]); return 0 if report["status"] == "RG4_FURNACE_TARGET_OBSERVED" else 2
if __name__ == "__main__": sys.exit(main())
