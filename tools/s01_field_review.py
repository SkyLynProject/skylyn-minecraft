#!/usr/bin/env python3
"""Read-only S01 field triage. Compare equal elapsed prefixes, not unmatched total counts."""
import argparse, collections, hashlib, json, pathlib, re
from server_research import EVENT, PERF
from state_evidence import parse as parse_state
from playability_evidence import parse_effect, classify

def fields(s): return dict(re.findall(r"\b(\w+)=([^\s]+)",s))
def load(path,data=None):
    if data is None:data=path.read_bytes()
    lines=data.decode("utf-8",errors="replace").splitlines()
    marks=[fields(l.split("SKYLYN_FIELD_START ",1)[1]) for l in lines if "SKYLYN_FIELD_START " in l]
    if len(marks)!=1: raise ValueError(f"{path}: expected exactly one field start marker")
    mark=marks[0]
    marker_line=next(l for l in lines if "SKYLYN_FIELD_START " in l)
    origin=re.search(r"\borigin=(-?\d+),\s*(-?\d+),\s*(-?\d+)",marker_line)
    if origin:mark["origin_xyz"]=[int(v) for v in origin.groups()]
    regs=[EVENT.search(l) for l in lines]
    regs=[m for m in regs if m and m.group(5)=="REGISTER"]
    ids={m.group(2) for m in regs}
    groups={fields(m.group(6)).get("group") for m in regs}
    reg_counts=collections.Counter(m.group(2) for m in regs)
    respawns=collections.Counter()
    for line in lines:
        if "SKYLYN_RESPAWN " in line:
            receipt=json.loads(line.split("SKYLYN_RESPAWN ",1)[1])
            if all(receipt.get(k) is True for k in ("lease_restored","inventory_equal","equipment_equal","expiry_unchanged")):
                respawns[receipt["actor"]]+=1
    if len(ids)!=16 or len(groups)!=1 or None in groups or mark.get("requested")!="16" or mark.get("profile","").upper()!="FULL" or any(fields(m.group(6)).get("profile","").upper()!="FULL" for m in regs) or any(n!=1+respawns[a] for a,n in reg_counts.items()):
        raise ValueError(f"{path}: not one reconciled 16 FULL group")
    registration_world=max(min(int(m.group(1)) for m in regs if m.group(2)==a) for a in ids)
    marker_server=int(mark["server_tick"])
    # Same boundary as server_research.experiment_gate: the first PERF
    # following all registrations, not FIELD_START or server uptime.
    seen=set();perf=[];snapshots={};offsets=set();first_line=None
    for number,line in enumerate(lines,1):
        if (m:=EVENT.search(line)) and m.group(5)=="REGISTER":seen.add(m.group(2))
        if (m:=PERF.search(line)) and seen==ids and int(m.group(1))>=marker_server:
            if first_line is None:first_line=number
            perf.append((int(m.group(1)),int(m.group(2)),number))
        if "SKYLYN_STATE " in line:
            try:
                state=parse_state(line)
                if state is not None:snapshots[state["server_tick"]]=state
            except (ValueError,KeyError,TypeError,OverflowError):pass # review records invalid raw rows
    if not perf:raise ValueError(f"{path}: no post-registration PERF baseline")
    server_start=perf[0][0]
    baseline=snapshots.get(server_start)
    # Native state at the actual baseline is preferable to inference.
    clocks={a["world_tick"] for a in baseline["actors"] if a["id"] in ids} if baseline else set()
    if baseline and {a["id"] for a in baseline["actors"]}==ids and len(clocks)==1:
        world_start=next(iter(clocks));clock_source="BASELINE_STATE"
    elif mark.get("world_tick","").isdigit():
        world_start=int(mark["world_tick"])+server_start-marker_server;clock_source="FIELD_MARKER_OFFSET"
    else:
        world_start=registration_world+server_start-marker_server;clock_source="REGISTRATION_OFFSET_ESTIMATE"
    timing="sprint" if any("The game is sprinting" in l or "Sprint completed with " in l for l in lines) else "unconfirmed_or_realtime"
    return dict(path=str(path),sha256=hashlib.sha256(data).hexdigest(),lines=lines,marker=mark,
        ids=ids,group=next(iter(groups)),world_start=world_start,server_start=server_start,
        perf_boundaries={t:n for t,count,n in perf},baseline_line=first_line,clock_source=clock_source,timing_mode=timing,
        elapsed=max(0,max(t-server_start for t,count,n in perf)))
def logistics_summary(receipts,effect_rows):
    """Correlate real equal-quantity transfer receipts with task inventory
    deltas. Reverse transfers are investigation leads, never automatic waste."""
    by_task=collections.defaultdict(list)
    for rec in receipts:by_task[(rec["actor"],rec["task"])].append(rec)
    matched=set(); last={}; reversals=[]; net=collections.Counter()
    deposits=collections.Counter(); withdrawals=collections.Counter()
    participants=collections.defaultdict(lambda:{"deposit":set(),"withdraw":set()})
    observed=0
    for num,row in effect_rows:
        before=row["before"]["stock"];after=row["after"]["stock"];actor=row["actor"]
        changes={k:after.get(k,0)-before.get(k,0) for k in before.keys()|after.keys()
                 if after.get(k,0)!=before.get(k,0)}
        rr=by_task.get((actor,row["task"]),[])
        actual=None
        if len(rr)==1 and row["kind"]=="HAUL" and row["reported_ok"] and row["outcome"]=="TRANSFER_OBSERVED":
            rec=rr[0];item=rec["item"]
            if (rec["delta"]!=0 and row.get("item")==item and changes.get(item,0)==-rec["delta"]
                and row["before"].get("site") is not None and row["before"].get("site")==row["after"].get("site")):
                actual=rec;matched.add((actor,row["task"]));observed+=1
        for item in changes:
            key=(actor,item)
            if actual is None or item!=actual["item"]:
                # A different actual inventory effect can explain the need.
                last.pop(key,None);continue
            previous=last.get(key)
            tick=row["after"]["world_tick"]
            delta=actual["delta"];store=actual["store"];pair=(store,item)
            if previous is not None and previous["store"]==store and 0<=tick-previous["tick"]<=120 and delta*previous["delta"]<0:
                reversals.append({"actor":actor,"store":store,"item":item,
                                  "first_tick":previous["tick"],"second_tick":tick,
                                  "first_delta":previous["delta"],"second_delta":delta,
                                  "first_line":previous["line"],"second_line":actual["line"],
                                  "first_task":previous["task"],"second_task":row["task"]})
            last[key]={**actual,"tick":tick}
            net[item]+=delta
            if delta>0:
                deposits[item]+=delta;participants[pair]["deposit"].add(actor)
            else:
                withdrawals[item]+=-delta;participants[pair]["withdraw"].add(actor)
    cross=[{"store":k[0],"item":k[1],"donors":sorted(p["deposit"]),"recipients":sorted(p["withdraw"])}
           for k,p in sorted(participants.items()) if any(a!=b for a in p["deposit"] for b in p["withdraw"])]
    return {"matched_normal_transfers":observed,"unmatched_stock_delta_records":len(receipts)-len(matched),
            "deposited_units":dict(deposits),"withdrawn_units":dict(withdrawals),"net_warehouse_change_from_matched_transfers":dict(net),
            "reversal_leads_within_120_ticks":len(reversals),"reversal_examples":reversals[:30],
            "cross_member_store_item_pairs":cross,
            "note":"Matched receipt and actual actor stock change, not chest-unit provenance. Adjacent opposite transfers with no intervening recorded item change are leads, not proof of waste. Missing boundaries can hide changes."}

MINERAL_OUTPUTS={
    "stone":"cobblestone","cobblestone":"cobblestone","deepslate":"cobbled_deepslate","cobbled_deepslate":"cobbled_deepslate",
    "coal_ore":"coal","iron_ore":"raw_iron","copper_ore":"raw_copper","gold_ore":"raw_gold","diamond_ore":"diamond",
    "redstone_ore":"redstone","lapis_ore":"lapis_lazuli"
}
MINERAL_OUTPUTS.update({"deepslate_"+k:v for k,v in list(MINERAL_OUTPUTS.items()) if k.endswith("_ore")})
MINERAL_OUTPUTS={"minecraft:"+k:"minecraft:"+v for k,v in MINERAL_OUTPUTS.items()}
def mining_summary(plans,native,bindings,effect_rows):
    """Counts exact process receipts separately from completed-task stock gains.
    A drop-observation flag or a completed geometric project proves no inventory yield."""
    blocks=collections.Counter(); related=collections.defaultdict(set); unmatched=0; duplicate=0; seen=set()
    for row in native:
        key=(row.get("actor"),row.get("process"))
        if key in seen:duplicate+=1;continue
        seen.add(key)
        if row.get("outcome")!="OBSERVED":continue
        ref=bindings.get(key)
        if ref is None:unmatched+=1;continue
        block=row.get("block","?")
        blocks[block]+=1
        if block in MINERAL_OUTPUTS:
            related[ref].add(MINERAL_OUTPUTS[block])
    actual=collections.Counter(); zero=[]; pickup=collections.Counter(); matched=0
    for line,row in effect_rows:
        key=(row["actor"],row["task"]);item=row.get("item")
        if item not in MINERAL_OUTPUTS.values():continue
        gain=row["after"]["stock"].get(item,0)-row["before"]["stock"].get(item,0)
        if row["kind"]=="ACQUIRE" and item in related.get(key,set()):
            matched+=1
            if gain>0 and row["reported_ok"]:actual[item]+=gain
            elif gain<=0:zero.append({"actor":key[0],"task":key[1],"item":item,"gain":gain,"line":line,"outcome":row["outcome"]})
        elif row["kind"]=="PICKUP" and row["reported_ok"] and gain>0:
            # Separate ordinary pickups: source provenance is not established.
            pickup[item]+=gain
    return {"project_events":dict(collections.Counter(p["event"] for p in plans)),
            "planned_modes":dict(collections.Counter(p.get("mode","level") for p in plans if p["event"]=="L2_MINE_PLANNED")),
            "terminal_reasons":dict(collections.Counter(p.get("reason","geometry_finished") for p in plans if p["event"]=="MINE_PROJECT_TERMINAL")),
            "bound_observed_blocks":dict(blocks),"unbound_observed_results":unmatched,"duplicate_native_process_records":duplicate,
            "bound_mineral_cuts":sum(n for k,n in blocks.items() if k in MINERAL_OUTPUTS),
            "bound_soil_cuts":sum(blocks[k] for k in ("minecraft:dirt","minecraft:grass_block","minecraft:coarse_dirt")),
            "matched_mineral_task_rows":matched,"confirmed_mineral_task_inventory_gain":dict(actual),
            "zero_gain_mineral_task_examples":zero[:20],"ordinary_pickup_gain_provenance_unknown":dict(pickup),
            "note":"Native result and task-process binding must agree; unbound records may be outside the elapsed prefix. Task-boundary gains are not individual item provenance; pickups are separate, no addition to mine yield. Missing logs or incomplete tasks are unknown, not zero."}

def organization_summary(events,effect_rows,stock_receipts=()):
    """Track actual identity-bound assignments and effects after blocked release.
    A short change of goal is a hypothesis only, not a proven wasted mission."""
    missions={}; releases=[]; pending={}; by_actor=collections.defaultdict(list)
    scope_events=0; offer_shapes=collections.Counter(); empty_scope=collections.Counter()
    scope_goals=collections.Counter(); unparsed_scope=0; superseded=0
    replacements=collections.Counter()
    for line,tick,actor,task,mission,event,detail in events:
        f=fields(detail)
        if event=="IDLE_SCOPE_DETAIL":
            scope_events+=1
            # Full raw identity can contain commas; use the scope/restriction
            # delimiters rather than splitting BlockPos or map contents.
            offers=re.findall(r"(.+?) scopes=(\{[^}]*\}) restricted=(true|false)(?:, |\] goals_available=)",detail.split("offers=[",1)[-1])
            if not offers:unparsed_scope+=1
            for identity,scope,restricted in offers:
                kind=identity.split(":",1)[0]
                offer_shapes[(kind,restricted)]+=1
                if scope=="{}":empty_scope[kind]+=1
            match=re.search(r" goals_available=\[([^\]]*)\]",detail)
            if match:scope_goals.update(x for x in match.group(1).split(", ") if x)
        elif event=="L2_RECONCILE" and f.get("action")=="release_blocked_member":
            row={"actor":actor,"old_mission":mission,"old_goal":f.get("goal"),"release_tick":tick,"release_line":line,
                 "proposed_goal":f.get("replacement"),"next_mission":None}
            if actor in pending:superseded+=1
            releases.append(row);pending[actor]=row
        elif event=="MISSION_ASSIGNED" and f.get("id"):
            key=(actor,f["id"])
            if key in missions:continue # duplicate record is not a second assignment
            row={"actor":actor,"mission":f["id"],"goal":f.get("goal"),"assigned_tick":tick,"assigned_line":line,
                 "progress":0,"terminal":None,"effect_rows":0,"strict_effect_rows":0,"confirmed_transfer_rows":0,"strict_effect_classes":collections.Counter()}
            missions[key]=row;by_actor[actor].append(row)
            if actor in pending:
                rel=pending.pop(actor)
                rel.update(next_mission=f["id"],next_goal=f.get("goal"),assigned_tick=tick,assigned_line=line,delay_ticks=tick-rel["release_tick"])
        elif event=="MISSION_PROGRESS" and (actor,f.get("id")) in missions:
            try: missions[(actor,f["id"])]["progress"]+=max(0,int(f.get("delta","0")))
            except ValueError:pass
        elif event in ("MISSION_ACCEPTED","MISSION_PAUSED","MISSION_REVOKED","MISSION_FAILED") and (actor,f.get("id")) in missions:
            missions[(actor,f["id"])]["terminal"]=event
        elif event=="L2_REPLACEMENT_RESULT":
            replacements[f.get("status","unknown")]+=1
    transfer_receipts=collections.defaultdict(list)
    for rec in stock_receipts:transfer_receipts[(rec["actor"],rec["task"])].append(rec)
    for line,row in effect_rows:
        m=missions.get((row["actor"],row.get("mission")))
        if m is None:continue
        m["effect_rows"]+=1
        hits=classify(row)
        if hits:
            m["strict_effect_rows"]+=1;m["strict_effect_classes"].update(hits)
        rr=transfer_receipts[(row["actor"],row["task"])]
        if len(rr)==1 and row["kind"]=="HAUL" and row["reported_ok"] and row["outcome"]=="TRANSFER_OBSERVED":
            rec=rr[0];item=rec["item"];b=row["before"];a=row["after"]
            if rec["delta"]!=0 and row.get("item")==item and a["stock"].get(item,0)-b["stock"].get(item,0)==-rec["delta"] and b.get("site") is not None and b["site"]==a.get("site"):
                m["confirmed_transfer_rows"]+=1
    transitions=collections.Counter(); outcomes=collections.Counter(); examples=[]; exact=0; mismatch=0
    for rel in releases:
        m=missions.get((rel["actor"],rel["next_mission"]))
        if m is None:
            outcomes["no_next_assignment_in_window"]+=1;continue
        transitions[(rel["old_goal"],m["goal"])]+=1
        if rel["proposed_goal"] is not None:
            if rel["proposed_goal"]==m["goal"]:exact+=1
            else:mismatch+=1
        rel.update(next_progress=m["progress"],next_terminal=m["terminal"],next_effect_rows=m["effect_rows"],
                   next_strict_effect_rows=m["strict_effect_rows"],next_confirmed_transfer_rows=m["confirmed_transfer_rows"],next_strict_effect_classes=dict(m["strict_effect_classes"]))
        if m["strict_effect_rows"]>0:outcomes["strict_effect_observed"]+=1
        elif m["progress"]>0:outcomes["mission_credit_without_strict_effect"]+=1
        elif m["terminal"] is None:outcomes["unfinished_or_missing_terminal"]+=1
        elif m["effect_rows"]==0:outcomes["terminal_missing_effect_rows"]+=1
        else:outcomes["terminal_no_credit_or_strict_effect"]+=1
        if len(examples)<30 and m["progress"]==0 and m["strict_effect_rows"]==0:examples.append(rel.copy())
    cycles=[];release_index={(r["actor"],r["old_mission"]):r for r in releases}
    for actor,seq in by_actor.items():
        for a,b,c in zip(seq,seq[1:],seq[2:]):
            first=release_index.get((actor,a["mission"]));second=release_index.get((actor,b["mission"]))
            if first and second and first["next_mission"]==b["mission"] and second["next_mission"]==c["mission"] and a["goal"]==c["goal"]!=b["goal"] and c["assigned_tick"]-first["release_tick"]<=600:
                cycles.append({"actor":actor,"goals":[a["goal"],b["goal"],c["goal"]],"missions":[a["mission"],b["mission"],c["mission"]],
                  "release_ticks":[first["release_tick"],second["release_tick"]],"return_tick":c["assigned_tick"],"middle_credit":b["progress"],"middle_strict_effect_rows":b["strict_effect_rows"]})
    pairs=lambda counter:[{"from":a,"to":b,"count":n} for (a,b),n in counter.most_common()]
    transferred=[r for r in releases if r.get("next_confirmed_transfer_rows",0)>0]
    return {"paired_missions_with_matched_transfer":len(transferred),
        "paired_missions_with_matched_transfer_without_credit_or_strict_effect":sum(r["next_progress"]==0 and r["next_strict_effect_rows"]==0 for r in transferred),
        "scope_detail_events":scope_events,"unparsed_scope_records":unparsed_scope,
        "sampled_offer_shapes":[{"kind":k,"restricted":v=="true","count":n} for (k,v),n in offer_shapes.most_common()],
        "sampled_empty_scope_by_kind":dict(empty_scope),"available_goal_mentions":dict(scope_goals),
        "blocked_releases":len(releases),"superseded_unpaired_releases":superseded,
        "paired_next_assignments":sum(r["next_mission"] is not None for r in releases),
        "paired_within_100_ticks":sum(0<=r.get("delay_ticks",-1)<=100 for r in releases),
        "replacement_transitions":pairs(transitions),"replacement_outcome_evidence":dict(outcomes),
        "replacement_examples_no_credit_or_strict_effect":examples,"short_return_cycle_leads_600_ticks":len(cycles),"short_return_cycle_examples":cycles[:30],
        "proposed_matches_next_goal":exact,"proposed_differs_from_next_goal":mismatch,"replacement_recheck_status":dict(replacements),
        "note":"Next assignment paired by actor and chronological mission ID, not causal proof. Strict effect classes exclude warehouse transfer, map gain and many preparatory effects; mission credit is reported separately and is not independent production evidence. Scope details sample up to eight offers per event, not unique targets. Missing/unfinished outcomes are unknown; short cycles require review, not automatic waste."}

def snapshot_work_time(states,ids,respawned,begin,end):
    """Use exact adjacent native-state sample deltas, never interpolate missing
    samples or attribute a reset generation's counters to the old member."""
    totals=collections.Counter();covered=collections.Counter();skipped=collections.Counter();invalid=[]
    ticks=sorted(t for t in states if begin<=t<=end)
    for ta,tb in zip(ticks,ticks[1:]):
        if tb-ta!=100:continue
        a={x["id"]:x for x in states[ta]["actors"]};b={x["id"]:x for x in states[tb]["actors"]}
        for ident in ids:
            x=a.get(ident);y=b.get(ident)
            if x is None or y is None or not x["alive"] or not y["alive"] or not x["lease_live"] or not y["lease_live"] or "work_time" not in x or "work_time" not in y:
                skipped["absent_or_unobserved"]+=1;continue
            if (x.get("worker_generation")!=y.get("worker_generation")
                or (x.get("worker_generation") is None and ident in respawned)):
                skipped["generation_boundary"]+=1;continue
            before=x["work_time"];after=y["work_time"]
            delta={k:after.get(k,0)-before.get(k,0) for k in before.keys()|after.keys()}
            if any(n<0 for n in delta.values()) or sum(delta.values())>tb-ta:
                invalid.append({"actor":ident,"first_server_tick":ta,"last_server_tick":tb,"error":"invalid work counter delta"});continue
            totals.update(delta);covered[ident]+=sum(delta.values())
    expected=(end-begin)*len(ids);n=sum(totals.values())
    return {"work_time":{k:v for k,v in totals.items() if v},"recorded_actor_ticks":n,
      "expected_actor_ticks":expected,"unknown_actor_ticks":max(0,expected-n),"covered_members":dict(covered),
      "skipped_intervals":dict(skipped),"invalid_intervals":invalid[:30],"invalid_interval_count":len(invalid),
      "method":"adjacent_state_counter_deltas","note":"Skipped/reset/missing intervals unknown. ACTIVE_TASK is occupancy, not effective work; pending reasons need effect/dependency review."}

def review(run,elapsed):
    ids=run["ids"]; start=run["world_start"]; begin=run["server_start"]; end=begin+elapsed
    counts=collections.Counter(); failures=collections.Counter(); repeats=collections.defaultdict(list)
    work={}; first_work={}; quantities=collections.Counter(); craft=collections.Counter()
    work_delta=collections.Counter();reset=[];epoch_reset=set();deaths=collections.Counter();respawn_events=collections.Counter()
    effects=collections.Counter(); receipts=[]; invalid=[]; seen=set(); states={}; perf=[]; transfers=[]
    stock_receipts=[];effect_rows=[]
    nutrition_points=collections.Counter(); nutrition_receipts=[]
    mining_plans=[]; mining_native=[]; mining_bindings={}; organization_events=[]
    baseline_line=run["baseline_line"];end_line=run["perf_boundaries"].get(end)
    # A partial prefix not at a sample cannot safely assign untimestamped native
    # results after the last observed boundary.
    if end_line is None:end_line=max((n for t,n in run["perf_boundaries"].items() if t<=end),default=baseline_line)
    for num,l in enumerate(run["lines"],1):
        m=EVENT.search(l)
        if m and m.group(2) in ids and start<=int(m.group(1))<=start+elapsed:
            tick,actor,task,mission,event,detail=m.groups()
            # State at baseline already includes effects from that tick.
            # Keep its cumulative work sample; other effects must be afterward.
            if event!="WORK_TIME" and (num<=baseline_line or num>end_line):continue
            counts[event]+=1
            if event in ("IDLE_SCOPE_DETAIL","L2_RECONCILE","MISSION_ASSIGNED","MISSION_PROGRESS","MISSION_ACCEPTED","MISSION_PAUSED","MISSION_REVOKED","MISSION_FAILED","L2_REPLACEMENT_RESULT"):
                organization_events.append((num,int(tick),actor,task,mission,event,detail))
            if event in ("L2_MINE_PLANNED","MINE_PROJECT_TERMINAL","MINE_PROJECT_EXTENDED","MINE_PROJECT_REDIRECTED"):
                mining_plans.append({"event":event,**fields(detail)})
            if event=="L4_PROCESS_RESULT":
                f=fields(detail)
                if f.get("capability")=="skylyn:break_block" and f.get("state")=="OBSERVED" and f.get("confirmed")=="1" and task!="none" and f.get("id"):
                    mining_bindings[(actor,f["id"])]=(actor,task)
            if event=="ACTOR_DEATH":deaths[actor]+=1
            if event=="REGISTER" and actor in work:epoch_reset.add(actor)
            if event=="WORK_TIME":
                z=re.search(r"ticks=\{([^}]*)\}",detail)
                if z:
                    a={k:int(v) for k,v in re.findall(r"(\w+)=(\d+)",z.group(1))}
                    first_work.setdefault(actor,(int(tick),a))
                    if actor in work:
                        _,prior=work[actor]
                        if actor in epoch_reset:
                            work_delta.update(a);epoch_reset.discard(actor)
                        elif any(a.get(k,0)<val for k,val in prior.items()):
                            reset.append(actor)
                        else:work_delta.update({k:val-prior.get(k,0) for k,val in a.items()})
                    work[actor]=(int(tick),a)
            if event=="TASK_BLOCKED":
                parts=detail.split(" ",3); body=parts[3] if len(parts)==4 else detail
                why=body.split(" kind=",1)[0]; f=fields(detail)
                failures[why]+=1
                # Full raw references, not a proof of unchanged conditions.
                repeats[(actor,f.get("kind","?"),detail.split(" target=",1)[-1],why)].append((int(tick)-start,num))
            if event in ("FACILITY_SHARED","SHELTER_CONSTRUCTION_OBSERVED","L1_STOCK_STATE"):
                receipts.append({"line":num,"elapsed":int(tick)-start,"event":event,"detail":detail})
            if event=="EFFECT_OBSERVED" and "TRANSFER_OBSERVED" in detail:transfers.append({"line":num,"actor":actor,"task":task,"detail":detail})
            if event=="STOCK_DELTA":
                f=fields(detail)
                try:
                    stock_receipts.append({"actor":actor,"task":task,"store":f["store"],"item":f["item"],"delta":int(f["delta"]),"line":num})
                except (KeyError,ValueError):invalid.append({"line":num,"error":"malformed stock delta"})
        if "SKYLYN_MINE_RESULT " in l and baseline_line<num<=end_line:
            f=fields(l.split("SKYLYN_MINE_RESULT ",1)[1])
            if f.get("actor") in ids:mining_native.append(f)
        p=PERF.search(l)
        if p and begin<=int(p.group(1))<=end:
            perf.append({"tick":int(p.group(1)),"actors":int(p.group(2)),"mod_avg_ms":float(p.group(3)),"interval_ms":float(p.group(10))})
        try:
            if "SKYLYN_STATE_ERROR" in l or "SKYLYN_EFFECT_ERROR" in l: invalid.append({"line":num,"error":"host diagnostic error"})
            state=parse_state(l)
            if state is not None and begin<=state["server_tick"]<=end:
                tick=state["server_tick"]
                if tick in states:raise ValueError("duplicate state tick")
                states[tick]=state
            if "SKYLYN_RESPAWN " in l:
                row=json.loads(l.split("SKYLYN_RESPAWN ",1)[1])
                if begin<=row["server_tick"]<=end and row["actor"] in ids:
                    respawn_events[row["actor"]]+=1
            if "SKYLYN_EFFECT " not in l:continue
            row=parse_effect(l); b,a=row["before"],row["after"]
            if not begin<=b["server_tick"]<=a["server_tick"]<=end or a["server_tick"]==begin:continue
            if row["actor"] not in ids or row["group"]!=run["group"]:raise ValueError("effect identity")
            key=(row["actor"],row["task"])
            if key in seen:raise ValueError("duplicate task effect")
            seen.add(key);effect_rows.append((num,row));hits=classify(row);effects.update(hits)
            item=row.get("item");gain=a["stock"].get(item,0)-b["stock"].get(item,0)
            if "gathering" in hits and item and item.endswith(("_log","_stem")):quantities["log_gain"]+=gain
            if "mining" in hits and item in ("minecraft:cobblestone","minecraft:cobbled_deepslate"):quantities["stone_gain"]+=gain
            if "crafting" in hits:craft[item]+=gain
            if "nutrition" in hits:
                nutrition_points[row["actor"]]+=a["hunger"]-b["hunger"]
                if len(nutrition_receipts)<20:
                    nutrition_receipts.append({"line":num,"actor":row["actor"],"task":row["task"],"item":item,"before":b["hunger"],"after":a["hunger"]})
        except (ValueError,KeyError,TypeError,OverflowError) as ex: invalid.append({"line":num,"error":str(ex)})
    snapshot_work=snapshot_work_time(states,ids,set(respawn_events),begin,end)
    # Prefer aligned native snapshots. Legacy files without counters keep
    # bounded WORK_TIME log deltas as a separately identified estimate.
    has_snapshot_counters=any("work_time" in a for st in states.values() for a in st["actors"])
    total=collections.Counter(snapshot_work["work_time"]) if has_snapshot_counters else work_delta
    if snapshot_work["invalid_interval_count"]:invalid.append({"error":"invalid snapshot work counters","count":snapshot_work["invalid_interval_count"]})
    expected_actor_ticks=elapsed*len(ids)
    sampled_work_ticks=sum(total.values())
    if sampled_work_ticks>expected_actor_ticks:invalid.append({"error":"cumulative work deltas exceed measured actor-ticks","observed":sampled_work_ticks,"expected":expected_actor_ticks})
    clock_mismatches=[]
    for t,state in states.items():
        for member in state["actors"]:
            if member["id"] in ids and member["world_tick"]-t!=start-begin:
                clock_mismatches.append({"actor":member["id"],"server_tick":t,"world_tick":member["world_tick"]})
    last_by_actor={}; zero_hunger_samples=collections.Counter()
    sample_counts=collections.Counter()
    for tick,state in sorted(states.items()):
        for a in state["actors"]:
            if a["id"] not in ids:continue
            actor=a["id"];sample_counts[actor]+=1
            if a["hunger"]==0:zero_hunger_samples[actor]+=1
            last_by_actor[actor]={"tick":tick,"hunger":a["hunger"],"health":a["health"],"nutrition":a["nutrition"],"lease_live":a["lease_live"]}
    perf_ticks=[p["tick"] for p in perf]
    full_samples=[tick for tick,s in states.items() if {a["id"] for a in s["actors"]}==ids and len(s["groups"])==1 and all(a["alive"] and a["lease_live"] and a["profile"].upper()=="FULL" and a["group"]==run["group"] for a in s["actors"])]
    repeated=[]
    for (actor,kind,target,why),pairs in repeats.items():
        if len(pairs)>=3:repeated.append(dict(actor=actor,kind=kind,target=target,reason=why,count=len(pairs),occurrences=pairs))
    repeated.sort(key=lambda r:-r["count"])
    return dict(source=run["path"],sha256=run["sha256"],marker=run["marker"],requested_prefix_ticks=elapsed,
        elapsed_available_ticks=run["elapsed"],measurement={"server_start":begin,"server_end":end,"world_start":start,"world_end_expected":start+elapsed,
          "clock_source":run["clock_source"],"baseline_line":baseline_line,"final_perf_line":run["perf_boundaries"].get(end),"timing_mode":run["timing_mode"],
          "world_clock_mismatch_count":len(clock_mismatches),"world_clock_mismatch_examples":clock_mismatches[:10]},
        expected_actor_ticks=expected_actor_ticks,recorded_work_delta_ticks=sampled_work_ticks,
        unknown_actor_ticks=max(0,expected_actor_ticks-sampled_work_ticks),event_counts=dict(counts),failure_counts=failures.most_common(30),
        repeated_failure_leads=repeated[:30],work_time=dict(total),work_time_actor_coverage=len(snapshot_work["covered_members"]) if has_snapshot_counters else len(work)-len(set(reset)),
        death_events=dict(deaths),respawn_events=dict(respawn_events),
        death_free=not deaths and not respawn_events,
        survival={"last_by_actor":last_by_actor,"zero_hunger_samples":dict(zero_hunger_samples),
                  "sample_counts":dict(sample_counts),"last_state_actor_count":len(states[max(states)]["actors"]) if states else None,
                  "confirmed_eat_hunger_gain":dict(nutrition_points),"eat_examples":nutrition_receipts,
                  "nutrition_evidence_scope":"Actual item decrement and hunger increase, when present; old schema lacks vitals and is not proof of zero consumption."},
        work_time_first_last={a:[first_work[a][0]-start,work[a][0]-start] for a in work},work_time_reset=reset,
        work_time_source="aligned_native_state" if has_snapshot_counters else "legacy_work_log",
        work_time_snapshot=snapshot_work,legacy_work_time_log=dict(work_delta),
        native_effect_records=len(seen),native_effect_class_counts=dict(effects) if seen else None,
        observed_acquisition_gain_lower_bound={k:quantities[k] for k in ("log_gain","stone_gain")} if seen and not invalid else None,
        observed_craft_gains=dict(craft) if seen and not invalid else None,
        transfer_event_count=len(transfers),transfer_examples=transfers[:12],facility_and_stock_events=receipts,
        logistics=logistics_summary(stock_receipts,effect_rows),
        mining=mining_summary(mining_plans,mining_native,mining_bindings,effect_rows),
        organization=organization_summary(organization_events,effect_rows,stock_receipts),
        state_samples=len(states),full_live_state_samples=len(full_samples),perf_samples=len(perf),
        continuous_population_samples=bool(perf) and len(perf_ticks)==len(set(perf_ticks)) and all(p["actors"]==16 for p in perf) and all(b-a==100 for a,b in zip(perf_ticks,perf_ticks[1:])),
        state_matches_performance=bool(perf) and set(full_samples)==set(perf_ticks),
        mean_mod_ms=sum(p["mod_avg_ms"] for p in perf)/len(perf) if perf else None,
        evidence_errors=invalid[:50],evidence_error_count=len(invalid),verdict=None,
        note="Triage only. Work-time counters use consecutive deltas and explicitly registered reset epochs; coverage gaps and unobserved intervals remain unknown, not exact effective work. Gain is strict task-boundary observation, not total yield; zero with coverage gaps is not proof of absence. Repeated failures are leads for review, not proof of identical conditions. World and server elapsed clocks anchored separately. No causal or acceptance pass.")
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("log",type=pathlib.Path);p.add_argument("--baseline",type=pathlib.Path,action="append",default=[])
    p.add_argument("--ticks",type=int,default=24000);p.add_argument("--output",type=pathlib.Path,required=True);a=p.parse_args()
    if a.ticks<=0 or a.output.exists():p.error("positive ticks and new output required")
    try:
        current=load(a.log)
        result={"mode":"S01_TRIAGE_NOT_ACCEPTANCE","candidate":review(current,min(current["elapsed"],a.ticks)),"comparisons":[]}
        for path in a.baseline:
            prior=load(path);n=min(current["elapsed"],prior["elapsed"],a.ticks)
            result["comparisons"].append({"elapsed_ticks":n,"candidate":review(current,n),"baseline":review(prior,n),
              "comparability":"UNVERIFIED; actual post-registration elapsed ticks only. Sprint and realtime have different wall-clock CPU/async budgets; compare outcomes provisionally, do not attribute timing/cost differences to behavior changes without same-mode validation. Check seed, terrain, config and coverage."})
        with a.output.open("x",encoding="utf-8") as f:json.dump(result,f,ensure_ascii=False,indent=2)
    except (OSError,ValueError,KeyError,TypeError) as e:p.error(str(e))
if __name__=="__main__":main()
