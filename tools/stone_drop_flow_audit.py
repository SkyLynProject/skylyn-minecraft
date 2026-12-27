#!/usr/bin/env python3
"""Stone-B read-only identity/quantity audit. Never estimates missing loot."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re

from playability_evidence import parse_effect

PREFIX = "SKYLYN_STONE_FLOW "
WORK = re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-f-]+) task=(\S+)(?: mission=(\S+))? event=(\S+) pos=([^\n]*)")
STONE = {"minecraft:stone": "minecraft:cobblestone", "minecraft:cobblestone": "minecraft:cobblestone",
         "minecraft:deepslate": "minecraft:cobbled_deepslate", "minecraft:cobbled_deepslate": "minecraft:cobbled_deepslate"}
ITEMS = set(STONE.values())
REMOVED = "BLOCK_REMOVED_LOOT_UNVERIFIED"
ADMISSION_REASONS = {"ENTITY_ABSENT","ITEM_MISMATCH","COMPONENT_RESTRICTED","LAND_DENIED","OWNER_RESTRICTED",
                     "RESERVATION_DENIED","RECOVERY_NOT_ADDED","RECOVERY_ADDED"}
SLICE_REASONS = {"ENTITY_ABSENT","ITEM_MISMATCH","LAND_DENIED","OWNER_RESTRICTED","RESERVATION_LOST",
                 "NO_POSITIVE_QUANTITY","CAP_AVAILABLE"}
EVENTS = {"MINE","RECOVERY_SCAN","RECOVERY_DROP","SLICE_CANDIDATE","RECOVERY_SLICE","PICKUP_BEGIN","PICKUP_TRANSFER","PICKUP_END"}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def fields(text):
    return dict(re.findall(r"\b(\w+)=([^\s]+)", text))


def ident(x):
    require(isinstance(x, str) and bool(re.fullmatch(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", x)), f"invalid UUID: {x!r}")
    return x


def qty(x, positive=False):
    require(type(x) is int and x >= (1 if positive else 0), f"invalid quantity: {x!r}")
    return x


def counts(x):
    require(isinstance(x, dict), "not quantity map")
    for k, v in x.items():
        ident(k); qty(v, True)
    return x


def flag(x):
    require(type(x) is bool, "not boolean")
    return x


def key(row, field):
    return ident(row["actor"]), ident(row[field])


def taskkey(row):
    return key(row, "task")


def new_key(d, k, value):
    require(k not in d, f"duplicate identity: {k}")
    d[k] = value


def audit(raw, candidate):
    sha = hashlib.sha256(raw).hexdigest()
    require(candidate["sha256"] == sha, "field review SHA mismatch")
    require(candidate["evidence_error_count"] == 0, "field review has evidence errors")
    m = candidate["measurement"]
    lo, hi = m["baseline_line"], m["final_perf_line"]
    start, end = m["server_start"], m["server_end"]
    lines = raw.decode("utf-8").splitlines()
    require(1 <= lo < hi <= len(lines), "bad line window")
    require(end-start == 24000 and m["world_end_expected"]-m["world_start"] == 24000, "not full 24k window")
    require(m["world_clock_mismatch_count"] == 0, "world clock mismatch")
    require(candidate.get("continuous_population_samples") is True and candidate.get("state_matches_performance") is True,
            "unqualified snapshot/PERF population")
    require(candidate.get("death_free") is True, "death/respawn epoch requires separate review")
    for tick, number in ((start, lo), (end, hi)):
        require(f"SKYLYN_PERF tick={tick} actors=16 " in lines[number-1], "PERF boundary mismatch")
    ids = set()
    for line in lines[:lo]:
        h = WORK.search(line)
        if h and h[5] == "REGISTER":
            ids.add(ident(h[2]))
    require(len(ids) == 16, "registration coverage")

    diagnostics = []
    def error(line, message):
        diagnostics.append({"line":line,"error":str(message)})
    def measured(row):
        return lo < row["line"] <= hi
    mines, legacy, bindings, scans, admissions = {}, {}, {}, {}, {}
    begins, ends, transfers, slices = {}, {}, defaultdict(list), {}
    no_process_slices, candidate_rows = [], defaultdict(list)
    task_effects, task_decisions, task_terminals = {}, {}, {}
    legacy_pickup_terminals = {}
    event_counts = Counter()
    trace_prefix_counts = Counter()
    all_slices = []
    # Only read causal context up through final PERF; never use future effects for measured yield.
    for n, line in enumerate(lines[:hi], 1):
        if "SKYLYN_STONE_FLOW_ERROR " in line:
            error(n, "host stone-flow diagnostic error")
        try:
            if "SKYLYN_MINE_RESULT " in line:
                body = line.split("SKYLYN_MINE_RESULT ",1)[1]; f = fields(body)
                if f.get("block") in STONE and f.get("outcome") == "OBSERVED":
                    k = ident(f["actor"]), ident(f["process"])
                    require(k[0] in ids, "unregistered legacy mine actor")
                    require(f.get("detail")==REMOVED, "OBSERVED stone removal contract mismatch")
                    pos=re.search(r"\bsite=(-?\d+),\s*(-?\d+),\s*(-?\d+)",body)
                    require(pos is not None, "legacy mine site missing")
                    f.update(line=n,site=list(map(int,pos.groups())))
                    new_key(legacy,k,f)
            h = WORK.search(line)
            if h and h[2] in ids:
                event, detail = h[5], h[6]
                if event=="L4_PROCESS_RESULT" and h[3]!="none":
                    f=fields(detail)
                    if f.get("capability")=="skylyn:break_block" and f.get("state")=="OBSERVED" and f.get("confirmed")=="1":
                        k=(h[2],ident(f["id"]));task=ident(h[3])
                        if k in bindings:
                            require(bindings[k]["task"]==task,"conflicting task binding")
                        else:
                            bindings[k]={"task":task,"line":n}
                    if f.get("capability")=="skylyn:pickup" and f.get("state") in ("OBSERVED","BLOCKED","CANCELLED","UNCONFIRMED"):
                        k=(h[2],ident(f["id"]));legacy_pickup_terminals[k]={"line":n,"state":f["state"],"confirmed":int(f["confirmed"])}
                if event=="DECISION" and h[3]!="none":
                    task_decisions.setdefault((h[2],h[3]),n)
                if event in ("TASK_BLOCKED","EFFECT_OBSERVED") and h[3]!="none":
                    task_terminals.setdefault((h[2],h[3]),{"line":n,"event":event})
            if "SKYLYN_EFFECT " in line:
                r=parse_effect(line)
                if r["actor"] in ids and r.get("item") in ITEMS:
                    r["line"]=n;new_key(task_effects,taskkey(r),r)
            if PREFIX not in line:
                continue
            r=json.loads(line.split(PREFIX,1)[1]);r["line"]=n
            require(r["schema"]==1 and r["event"] in EVENTS,"unknown stone trace schema/event")
            require(ident(r["actor"]) in ids,"trace actor not registered")
            require(r["dimension"]=="minecraft:overworld","unexpected dimension")
            qty(r["server_tick"]);qty(r["world_tick"])
            require(r["world_tick"]-r["server_tick"]==m["world_start"]-start,"trace clock offset mismatch")
            if measured(r):
                require(start<=r["server_tick"]<=end,"trace outside measured tick window")
                event_counts[r["event"]]+=1
            trace_prefix_counts[r["event"]]+=1
            ev=r["event"]

            if ev=="MINE":
                k=key(r,"process")
                require(r["block"] in STONE and STONE[r["block"]]==r["expected_item"],"unexpected mineral mapping")
                require(flag(r["removal_confirmed"]),"removal not confirmed")
                require(isinstance(r["site"],list) and len(r["site"])==3 and all(type(x) is int for x in r["site"]),"site")
                for f in ("geometry_only","support","clearance","excavation"):flag(r[f])
                cs=r["capture_status"]
                require(cs in ("UNKNOWN_CAPTURE","PARTIAL_FRESH_DIFF","COMPLETE_FRESH_DIFF"),"capture status")
                if r["before_count"] is not None:qty(r["before_count"])
                if cs=="UNKNOWN_CAPTURE":
                    require(r["fresh_count"] is None and r["drops"] is None,"unknown capture has invented quantity")
                else:
                    require(r["before_count"] is not None,"fresh diff without before snapshot")
                    require(isinstance(r["drops"],list) and qty(r["fresh_count"])==len(r["drops"]),"fresh count mismatch")
                    seen=set()
                    for d in r["drops"]:
                        uuid=ident(d["uuid"]);require(uuid not in seen,"duplicate fresh entity");seen.add(uuid)
                        if d["quantity"] is not None:qty(d["quantity"],True)
                        if d["item"] is not None:require(isinstance(d["item"],str) and d["quantity"] is not None,"bad item")
                        if cs=="COMPLETE_FRESH_DIFF":
                            require(d["quantity"] is not None and d["item"] is not None,"complete diff has unknown identity")
                plan=r["explicit_loot_plan"];calls=r["pop_resource_calls_returned"]
                if plan is not None:
                    require(isinstance(plan,dict),"loot plan not map")
                    for item,nq in plan.items():
                        require(isinstance(item,str) and ":" in item,"loot plan item");qty(nq,True)
                if calls is not None:qty(calls)
                new_key(mines,k,r)
            elif ev=="RECOVERY_SCAN":
                k=key(r,"mining_process");taskkey(r);flag(r["has_observation"]);counts(r["counts"])
                require(r["has_observation"] or not r["counts"],"unobserved scan with quantities")
                require(r["task_role"] in ("MINE_PROJECT","TERRAIN_STOCK","ORDINARY_RESOURCE") and isinstance(r["target"],str),"bad scan task role")
                new_key(scans,k,r)
            elif ev=="RECOVERY_DROP":
                k=key(r,"mining_process")+(ident(r["drop"]),);taskkey(r);qty(r["quantity"],True)
                require(r["reason"] in ADMISSION_REASONS,"bad admission reason")
                admitted=qty(r["admitted_quantity"]);require((0<admitted<=r["quantity"]) if r["reason"]=="RECOVERY_ADDED" else admitted==0,"bad admitted quantity")
                if r["reason"]=="RECOVERY_ADDED":require(r["item"]==r["expected_item"],"admitted wrong item")
                new_key(admissions,k,r)
            elif ev=="SLICE_CANDIDATE":
                k=taskkey(r);ident(r["drop"]);qty(r["pending"],True);qty(r["cap"]);flag(r["resume"])
                require(r["item"] in ITEMS and r["reason"] in SLICE_REASONS,"candidate schema")
                require((r["cap"]>0)==(r["reason"]=="CAP_AVAILABLE") and r["cap"]<=r["pending"],"bad candidate cap")
                candidate_rows[k].append(r)
            elif ev=="RECOVERY_SLICE":
                k=taskkey(r);caps=counts(r["caps"]);requested=qty(r["requested"]);flag(r["resume"]);flag(r["after_return"]);qty(r["retry_count"])
                require(isinstance(r["phase"],str),"slice phase")
                require(r["item"] in ITEMS and requested==min(qty(r["allowance"]),sum(caps.values())),"slice requested mismatch")
                cr=candidate_rows.pop(k,[])
                reconstructed={}
                for x in cr:
                    require(x["item"]==r["item"] and x["resume"]==r["resume"] and x["server_tick"]==r["server_tick"],"slice candidate identity/clock mismatch")
                    if x["cap"]>0:new_key(reconstructed,x["drop"],x["cap"])
                require(reconstructed==caps,"slice candidate caps mismatch")
                r["candidates"]=cr;all_slices.append(r)
                if r["pickup_process"] is None:
                    no_process_slices.append(r)
                else:
                    require(requested>0,"zero-request pickup process")
                    new_key(slices,key(r,"pickup_process"),r)
            elif ev=="PICKUP_BEGIN":
                require(r["item"] in ITEMS,"unexpected pickup item")
                require(qty(r["requested"],True)<=sum(counts(r["caps"]).values()),"pickup budget")
                new_key(begins,key(r,"pickup_process"),r)
            elif ev=="PICKUP_TRANSFER":
                k=key(r,"pickup_process");ident(r["drop"])
                require(r["item"] in ITEMS,"unexpected transfer item")
                q=qty(r["quantity"],True)
                require(q<=qty(r["requested"],True) and qty(r["source_before"])-qty(r["source_after"])==q
                    and qty(r["destination_after"])-qty(r["destination_before"])==q,"transfer conservation mismatch")
                transfers[k].append(r)
            elif ev=="PICKUP_END":
                k=key(r,"pickup_process");qty(r["confirmed"]);counts(r["transfers"]);counts(r["remaining_caps"])
                require(r["item"] in ITEMS and r["state"] in ("OBSERVED","BLOCKED","CANCELLED","UNCONFIRMED"),"invalid terminal pickup")
                for name in ("checks","general"):
                    require(isinstance(r[name],dict),"bad counter map")
                for drop,checkmap in r["checks"].items():
                    ident(drop);require(isinstance(checkmap,dict),"bad drop checks")
                    for v in checkmap.values():qty(v,True)
                for v in r["general"].values():qty(v,True)
                require(isinstance(r["outstanding"],list),"bad outstanding rows")
                outstanding={}
                for o in r["outstanding"]:
                    new_key(outstanding,ident(o["drop"]),qty(o["cap"],True))
                    require(o["index_state"] in ("LIVE","NOT_IN_LEVEL_INDEX","NOT_LIVE_ITEM"),"bad outstanding index state")
                    if o["index_state"]=="LIVE":
                        qty(o["quantity"],True);flag(o["pickup_delay"])
                require(outstanding==r["remaining_caps"],"outstanding caps mismatch")
                new_key(ends,k,r)
        except (ValueError,KeyError,TypeError,AttributeError,OverflowError) as ex:
            error(n,ex)

    # Reconcile all prefix records. A measured removal cannot silently lack the new trace.
    for k, old in legacy.items():
        r=mines.get(k)
        if r is None:
            if measured(old):error(old["line"],"missing MINE trace for confirmed old receipt")
            continue
        if old["line"]>=r["line"] or old["block"]!=r["block"] or old["site"]!=r["site"] or (
            old["drop_observed"]=="true")!=(r["capture_status"]!="UNKNOWN_CAPTURE"):
            error(r["line"],"MINE trace/old receipt mismatch")
    for k,r in mines.items():
        if k not in legacy:error(r["line"],"MINE trace lacks old confirmed receipt")
    for k,s in scans.items():
        if k in mines:
            r=mines[k]
            if s["line"]<=r["line"]:error(s["line"],"scan precedes confirmed removal")
            if s["has_observation"]!=(r["capture_status"]!="UNKNOWN_CAPTURE"):error(s["line"],"scan capture mismatch")
            if r["capture_status"]=="COMPLETE_FRESH_DIFF" and s["counts"]!={d["uuid"]:d["quantity"] for d in r["drops"]}:
                error(s["line"],"scan/mining quantities mismatch")
            if k in bindings and s["task"]!=bindings[k]["task"]:error(s["line"],"scan/L4 task mismatch")
        observed={dk[2]:a for dk,a in admissions.items() if dk[:2]==k}
        if set(s["counts"])!=set(observed):error(s["line"],"recovery scan/admission coverage mismatch")
        for d,a in observed.items():
            if a["quantity"]!=s["counts"].get(d) or a["task"]!=s["task"] or a["line"]<=s["line"] or a["expected_item"]!=s["expected_item"]:
                error(a["line"],"admission identity/quantity mismatch")
    for k,a in admissions.items():
        if k[:2] not in scans:error(a["line"],"admission missing scan")
    for k,rows in candidate_rows.items():
        if rows:error(rows[0]["line"],"candidate rows lack RECOVERY_SLICE")
    for k,s in slices.items():
        p=begins.get(k)
        if not p or p["caps"]!=s["caps"] or p["requested"]!=s["requested"] or p["item"]!=s["item"] or p["line"]>=s["line"] or p["server_tick"]!=s["server_tick"]:
            error(s["line"],"RECOVERY_SLICE/PICKUP_BEGIN binding mismatch")

    pickup_rows=[]
    transfer_index=defaultdict(list)
    for k in sorted(set(begins)|set(ends)|set(transfers)):
        p=begins.get(k);e=ends.get(k);tr=transfers.get(k,[])
        if p is None:
            error((e or tr[0])["line"],"pickup terminal/transfer without begin; insufficient prefix")
            continue
        tot=Counter()
        for x in tr:
            tot[x["drop"]]+=x["quantity"]
            if p["line"]>=x["line"] or e and e["line"]<=x["line"] or p["item"]!=x["item"] or tot[x["drop"]]>p["caps"].get(x["drop"],0) or sum(tot.values())>p["requested"]:
                error(x["line"],"pickup transfer outside begin/end/cap/request")
        if e is not None:
            remaining={d:n-tot[d] for d,n in p["caps"].items() if n>tot[d]}
            if e["line"]<=p["line"] or e["item"]!=p["item"] or e["confirmed"]!=sum(tot.values()) or e["transfers"]!=dict(tot) or e["remaining_caps"]!=remaining or set(e["checks"])-set(p["caps"]):
                error(e["line"],"terminal process transfer/cap reconciliation mismatch")
        if k in legacy_pickup_terminals:
            old=legacy_pickup_terminals[k]
            if e is None or old["line"]<=e["line"] or old["state"]!=e["state"] or old["confirmed"]!=e["confirmed"]:
                error(old["line"],"legacy terminal pickup/new terminal coverage mismatch")
        s=slices.get(k)
        if s:
            for x in tr:
                if x["line"]<=s["line"]:error(x["line"],"transfer precedes recovery task binding")
                transfer_index[(k[0],s["task"],x["drop"])].append(x)
        if measured(p) or (e and measured(e)) or any(measured(x) for x in tr):
            pickup_rows.append({"actor":k[0],"pickup_process":k[1],"task":s["task"] if s else None,
                "item":p["item"],"begin_line":p["line"],"requested":p["requested"],"caps":p["caps"],
                "terminal":e,"status":"TERMINAL_OBSERVED" if e else "RIGHT_CENSORED_OR_UNOBSERVED",
                "measured_transfer_quantity":sum(x["quantity"] for x in tr if measured(x)),
                "transfers":tr,"prebaseline_begin":not measured(p)})

    # UUID duplication means no unique candidate source, not evidence of duplicated yield.
    sources=defaultdict(list)
    for k,r in mines.items():
        for d in r["drops"] or []:
            sources[(r["dimension"],d["uuid"])].append(k)
    admitted_by_task=defaultdict(list)
    for k,a in admissions.items():
        if a["reason"]=="RECOVERY_ADDED":
            admitted_by_task[(a["actor"],a["task"],a["drop"])].append(a)

    mineral_rows=[]
    counts_by_stage=Counter()
    capture_states=Counter()
    admission_reasons=Counter()
    loot_plan_status=Counter()
    loot_plan_quantities=Counter()
    observed_quantities=Counter()
    quantity_by_path=defaultdict(Counter)
    converted_quantities=Counter()
    linked_tasks=defaultdict(int)
    linked_transfer_lines=set()
    for k,r in sorted(mines.items(),key=lambda item:item[1]["line"]):
        if not measured(r):continue
        capture_states[r["capture_status"]]+=1
        b=bindings.get(k);s=scans.get(k)
        path=s["task_role"] if s else "NONRESOURCE_OR_NO_SCAN"
        if r["geometry_only"]:path="GEOMETRY_ONLY"
        elif r["support"]:path="SUPPORT"
        elif r["clearance"]:path="CLEARANCE"
        elif r["excavation"] and not s:path="EXCAVATION_OR_NO_SCAN"
        row={"actor":k[0],"mining_process":k[1],"task":s["task"] if s else b["task"] if b else None,
             "line":r["line"],"site":r["site"],"block":r["block"],"expected_item":r["expected_item"],"path":path,
             "capture_status":r["capture_status"],"before_count":r["before_count"],"fresh_count":r["fresh_count"],
             "explicit_loot_plan":r["explicit_loot_plan"],"pop_resource_calls_returned":r["pop_resource_calls_returned"],
             "scan":s,"drops":None if r["drops"] is None else []}
        counts_by_stage[path]+=1
        plan=r["explicit_loot_plan"]
        if plan is None:loot_plan_status["UNOBSERVED_OR_NOT_EXPLICIT_TOOL_PATH"]+=1
        elif not plan:loot_plan_status["OBSERVED_EMPTY_PLAN"]+=1
        else:
            loot_plan_status["OBSERVED_NONEMPTY_PLAN"]+=1
            loot_plan_quantities.update(plan)
        if r["capture_status"]=="UNKNOWN_CAPTURE":counts_by_stage["CAPTURE_UNKNOWN"]+=1
        if r["capture_status"]=="COMPLETE_FRESH_DIFF" and r["fresh_count"]==0:
            counts_by_stage["COMPLETE_DIFF_ZERO_NEW_UUIDS"]+=1
        for d in r["drops"] or []:
            uuid=d["uuid"];item=d["item"];n=d["quantity"]
            a=admissions.get(k+(uuid,))
            unique=len(sources[(r["dimension"],uuid)])==1
            if unique and item is not None and n is not None:
                observed_quantities[item]+=n;quantity_by_path[path][item]+=n
            if a:admission_reasons[a["reason"]]+=1
            linked=None;status="UNKNOWN_IDENTITY_OR_QUANTITY"
            if item is not None and n is not None:
                if not unique:status="AMBIGUOUS_SOURCE_UUID"
                elif a is None:status="NO_ADMISSION_OBSERVED"
                elif a["reason"]!="RECOVERY_ADDED":status=a["reason"]
                elif item!=r["expected_item"] or a["item"]!=item:status="ITEM_CHANGED_OR_NOT_TARGET"
                else:
                    tkey=(k[0],a["task"],uuid)
                    candidates=transfer_index.get(tkey,[])
                    if len(admitted_by_task[tkey])!=1:status="AMBIGUOUS_ADMISSION"
                    else:
                        # Match only the exact cap and conservation-confirmed transfers in this task.
                        # UUID continuity is NOT an assertion of exact original loot units after merging.
                        eligible=[x for x in candidates if x["item"]==item and x["line"]>a["line"]]
                        q=sum(x["quantity"] for x in eligible)
                        if q>min(n,a["admitted_quantity"]):
                            error(a["line"],"linked transfer exceeds original admission cap");status="CAP_MISMATCH"
                        elif q>0:
                            linked=q;status="UUID_LINKED_TRANSFER_CONFIRMED"
                            converted_quantities[item]+=q
                            linked_tasks[(k[0],a["task"],item)]+=q
                            linked_transfer_lines.update(x["line"] for x in eligible)
                        else:
                            # A zero observed transfer is not proof of no physical recovery.
                            attempts=[p for p in pickup_rows if p["actor"]==k[0] and p["task"]==a["task"] and uuid in p["caps"]]
                            if not attempts:status="ADMITTED_NO_PICKUP_SLICE_OBSERVED"
                            elif any(p["terminal"] is None for p in attempts):status="PICKUP_RIGHT_CENSORED_OR_UNOBSERVED"
                            else:status="PICKUP_TERMINAL_NO_LINKED_TRANSFER"
            counts_by_stage[status]+=1
            row["drops"].append({**d,"source_uuid_unique_in_prefix":unique,"admission":a,
                                  "linked_transfer_quantity":linked,"status":status})
        mineral_rows.append(row)

    # Strict task inventory gain is separate from pickup transactions: no double-counting.
    task_rows=[]
    for actor,task,item in sorted({(r["actor"],r["task"],r["expected_item"]) for r in mineral_rows if r["task"]}):
        e=task_effects.get((actor,task))
        observed=None;status="RIGHT_CENSORED_OR_UNOBSERVED"
        if e:
            bt,at=e["before"]["server_tick"],e["after"]["server_tick"]
            if start<=bt<=at<=end and measured(e) and at!=start and e["item"]==item:
                gain=e["after"]["stock"].get(item,0)-e["before"]["stock"].get(item,0)
                observed={"line":e["line"],"kind":e["kind"],"outcome":e["outcome"],"reported_ok":e["reported_ok"],"gain":gain}
                status="MEASURED_EFFECT"
            else:status="CROSS_WINDOW_OR_OTHER_ITEM"
        elif (actor,task) in task_terminals:
            status="TERMINAL_WITHOUT_MATCHING_EFFECT"
        task_rows.append({"actor":actor,"task":task,"item":item,"task_effect_status":status,"task_effect":observed,
            "decision_line":task_decisions.get((actor,task)),"terminal_work_event":task_terminals.get((actor,task)),
            "uuid_linked_pickup_quantity":linked_tasks.get((actor,task,item))})

    # Separate all native pickup evidence from only measured-source linked pickups.
    native_gain=Counter()
    for rows in transfers.values():
        for x in rows:
            if measured(x):native_gain[x["item"]]+=x["quantity"]

    pickup_terminal_reasons=Counter()
    pickup_checks=Counter()
    pickup_general=Counter()
    for p in pickup_rows:
        e=p["terminal"]
        if not e or not measured(e):continue
        pickup_terminal_reasons[e["reason"]]+=1
        for checks in e["checks"].values():pickup_checks.update(checks)
        pickup_general.update(e["general"])
    measured_old=sum(measured(r) for r in legacy.values())
    after_return_slices=[s for s in all_slices if measured(s) and s["after_return"]]
    measured_traced=sum(measured(r) for r in mines.values())
    status="COVERAGE_ERROR" if diagnostics else "MEASURED" if measured_old else "NO_STONE_REMOVAL_SAMPLE"
    return {"schema":1,"mode":"DIAGNOSTIC_NOT_ACCEPTANCE","status":status,"source_sha256":sha,
        "window":[start,end],"line_window":[lo,hi],"registered_actor_count":len(ids),
        "coverage_errors":diagnostics,"coverage_error_count":len(diagnostics),"event_counts":dict(event_counts),"prefix_event_counts":dict(trace_prefix_counts),
        "autonomy_pass":None,"gate2_pass":None,"s01_acceptance":None,
        "confirmed_removed_stone_lower_bound":measured_old,"measured_mine_trace_count":measured_traced,
        "capture_status_counts":dict(capture_states),"stage_counts":dict(counts_by_stage),
        "admission_reason_counts":dict(admission_reasons),
        "explicit_loot_plan_status_counts":dict(loot_plan_status),
        "explicit_loot_plan_quantities_not_actual_spawn":dict(loot_plan_quantities) if loot_plan_quantities else None,
        "fresh_entity_observed_quantities_by_path":{p:dict(v) for p,v in quantity_by_path.items()},
        "pickup_terminal_reason_counts":dict(pickup_terminal_reasons),
        "after_return_slice_count":len(after_return_slices),
        "pickup_terminal_aggregate_check_counts":dict(pickup_checks),
        "pickup_terminal_aggregate_general_counts":dict(pickup_general),
        "fresh_entity_observed_quantities_unique_uuid":dict(observed_quantities) if observed_quantities else None,
        "actual_attributed_block_loot_quantity":None,
        "uuid_linked_transfer_quantities":dict(converted_quantities) if converted_quantities else None,
        "all_budgeted_stone_native_transfer_quantities_in_window":dict(native_gain) if native_gain else None,
        "measured_source_linked_transfer_line_count":len(linked_transfer_lines),
        "field_review_strict_acquisition_lower_bound":candidate["observed_acquisition_gain_lower_bound"],
        "field_review_strict_mineral_task_gain":candidate["mining"]["confirmed_mineral_task_inventory_gain"],
        "mineral_rows":mineral_rows,"pickup_rows":pickup_rows,"task_rows":task_rows,
        "recovery_slices":[s for s in all_slices if measured(s)],
        "limitations":["Fresh UUID difference, not exact causal block loot. Merge into preexisting UUID or uncaptured/disappeared entities can hide items.",
            "Explicit native loot-table plan and returned popResource calls are not physical spawn receipts.",
            "Null amount means unknown/no positive confirmed quantity; COMPLETE_FRESH_DIFF with empty list is only a measured zero new UUIDs.",
            "Pickup counters are evaluated check occurrences, not unique entity failures or elapsed time. NO_APPROACH_RETURNED is not proof of no legal stand.",
            "Only exact source debit and destination gain, matching task and fresh UUID plus bounded caps, are linked; UUIDs do not certify item-unit ancestry after merges.",
            "Read only through final PERF. Open processes are right-censored or unobserved, not failed.",
            "Native pickup and strict task inventory gain are separate metrics, never added. No autonomy/Gate2/S01 conclusion."]}


def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("log","review","output"):p.add_argument("--"+n,required=True,type=Path)
    a=p.parse_args(argv)
    try:
        raw=a.log.read_bytes()
        c=json.loads(a.review.read_text(encoding="utf-8"))["candidate"]
        result=audit(raw,c)
        with a.output.open("x",encoding="utf-8") as f:
            json.dump(result,f,ensure_ascii=False,indent=2);f.write("\n")
        print(json.dumps({k:result[k] for k in ("status","confirmed_removed_stone_lower_bound","measured_mine_trace_count",
            "capture_status_counts","stage_counts","admission_reason_counts","uuid_linked_transfer_quantities",
            "field_review_strict_mineral_task_gain")},ensure_ascii=False))
        return 0 if result["status"]=="MEASURED" else 2
    except (ValueError,KeyError,TypeError,OSError) as ex:
        print("STONE-B AUDIT BLOCKED:",ex)
        return 2

if __name__=="__main__":
    raise SystemExit(main())
