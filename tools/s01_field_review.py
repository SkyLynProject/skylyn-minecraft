#!/usr/bin/env python3
"""Read-only S01 field triage. Compare equal elapsed prefixes, not unmatched total counts."""
import argparse, collections, hashlib, json, pathlib, re
from server_research import EVENT, PERF
from state_evidence import parse as parse_state
from playability_evidence import parse_effect, classify

def fields(s): return dict(re.findall(r"\b(\w+)=([^\s]+)",s))
def load(path):
    data=path.read_bytes()
    lines=data.decode("utf-8",errors="replace").splitlines()
    marks=[fields(l.split("SKYLYN_FIELD_START ",1)[1]) for l in lines if "SKYLYN_FIELD_START " in l]
    if len(marks)!=1: raise ValueError(f"{path}: expected exactly one field start marker")
    mark=marks[0]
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
    world_start=max(min(int(m.group(1)) for m in regs if m.group(2)==a) for a in ids)
    server_start=int(mark["server_tick"])
    perf=[(int(m.group(1)),int(m.group(2))) for l in lines if (m:=PERF.search(l)) and int(m.group(1))>=server_start]
    return dict(path=str(path),sha256=hashlib.sha256(data).hexdigest(),lines=lines,marker=mark,
        ids=ids,group=next(iter(groups)),world_start=world_start,server_start=server_start,
        elapsed=max(0,max((t-server_start for t,n in perf),default=0)))
def review(run,elapsed):
    ids=run["ids"]; start=run["world_start"]; begin=run["server_start"]; end=begin+elapsed
    counts=collections.Counter(); failures=collections.Counter(); repeats=collections.defaultdict(list)
    work={}; first_work={}; quantities=collections.Counter(); craft=collections.Counter()
    work_delta=collections.Counter();reset=[];epoch_reset=set();deaths=collections.Counter();respawn_events=collections.Counter()
    effects=collections.Counter(); receipts=[]; invalid=[]; seen=set(); states={}; perf=[]; transfers=[]
    for num,l in enumerate(run["lines"],1):
        m=EVENT.search(l)
        if m and m.group(2) in ids and start<=int(m.group(1))<=start+elapsed:
            tick,actor,task,mission,event,detail=m.groups(); counts[event]+=1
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
            if not begin<=b["server_tick"]<=a["server_tick"]<=end:continue
            if row["actor"] not in ids or row["group"]!=run["group"]:raise ValueError("effect identity")
            key=(row["actor"],row["task"])
            if key in seen:raise ValueError("duplicate task effect")
            seen.add(key);hits=classify(row);effects.update(hits)
            item=row.get("item");gain=a["stock"].get(item,0)-b["stock"].get(item,0)
            if "gathering" in hits and item and item.endswith(("_log","_stem")):quantities["log_gain"]+=gain
            if "mining" in hits and item in ("minecraft:cobblestone","minecraft:cobbled_deepslate"):quantities["stone_gain"]+=gain
            if "crafting" in hits:craft[item]+=gain
        except (ValueError,KeyError,TypeError,OverflowError) as ex: invalid.append({"line":num,"error":str(ex)})
    total=work_delta
    perf_ticks=[p["tick"] for p in perf]
    full_samples=[tick for tick,s in states.items() if {a["id"] for a in s["actors"]}==ids and len(s["groups"])==1 and all(a["alive"] and a["lease_live"] and a["profile"].upper()=="FULL" and a["group"]==run["group"] for a in s["actors"])]
    repeated=[]
    for (actor,kind,target,why),pairs in repeats.items():
        if len(pairs)>=3:repeated.append(dict(actor=actor,kind=kind,target=target,reason=why,count=len(pairs),occurrences=pairs))
    repeated.sort(key=lambda r:-r["count"])
    return dict(source=run["path"],sha256=run["sha256"],marker=run["marker"],requested_prefix_ticks=elapsed,
        elapsed_available_ticks=run["elapsed"],event_counts=dict(counts),failure_counts=failures.most_common(30),
        repeated_failure_leads=repeated[:30],work_time=dict(total),work_time_actor_coverage=len(work)-len(set(reset)),
        death_events=dict(deaths),respawn_events=dict(respawn_events),
        death_free=not deaths and not respawn_events,
        work_time_first_last={a:[first_work[a][0]-start,work[a][0]-start] for a in work},work_time_reset=reset,
        native_effect_records=len(seen),native_effect_class_counts=dict(effects) if seen else None,
        observed_acquisition_gain_lower_bound={k:quantities[k] for k in ("log_gain","stone_gain")} if seen and not invalid else None,
        observed_craft_gains=dict(craft) if seen and not invalid else None,
        transfer_event_count=len(transfers),transfer_examples=transfers[:12],facility_and_stock_events=receipts,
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
              "comparability":"UNVERIFIED; equal elapsed time only. Agent must check seed, terrain, versions, config and coverage before causal claims."})
        with a.output.open("x",encoding="utf-8") as f:json.dump(result,f,ensure_ascii=False,indent=2)
    except (OSError,ValueError,KeyError,TypeError) as e:p.error(str(e))
if __name__=="__main__":main()
