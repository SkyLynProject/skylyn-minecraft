#!/usr/bin/env python3
"""AR4-12 commissioning/production report. Log-only diagnostics are never an acceptance pass."""
import argparse,collections,json,math,pathlib,re,statistics
from ar4_collective_audit import WORK
from playability_evidence import parse_effect,classify
from server_research import PERF

def audit(lines):
    decisions={}
    terminals=collections.defaultdict(list)
    receipts=collections.defaultdict(set)
    raw=collections.defaultdict(list)
    events=collections.Counter()
    root_status=collections.Counter()
    missions=collections.Counter()
    blocked=collections.Counter()
    milestones={}
    actors=set()
    perf=[]
    invalid=0
    work_ticks=[]
    for line in lines:
        p=PERF.search(line)
        if p and int(p[2])==16:
            values=[float(p[i]) for i in (3,4,7,10)]
            if all(math.isfinite(x) and x>=0 for x in values):
                perf.append((int(p[1]),*values))
        if "SKYLYN_EFFECT_ERROR" in line:invalid+=1
        if "SKYLYN_EFFECT " in line:
            try:
                r=parse_effect(line);raw[(r["actor"],r["task"])].append(r)
            except (ValueError,KeyError,TypeError):invalid+=1
        m=WORK.search(line)
        if not m:continue
        tick,actor,task,mission,event,_,tail=m.groups()
        tick=int(tick);work_ticks.append(tick);actors.add(actor)
        key=(actor,task);events[event]+=1
        if event in ("BASE_SELECTED","L2_FACILITY_SITE","ORG_TASK_CREATED","L3_PLAN_SELECTED","FACILITY_SHARED"):
            if event in ("L2_FACILITY_SITE","ORG_TASK_CREATED","FACILITY_SHARED") and "role=table" not in tail:continue
            milestones.setdefault(event,tick)
        if event=="MISSION_ASSIGNED":
            goal=re.search(r"\bgoal=(\S+)",tail)
            if goal:
                missions[goal[1]]+=1
                if goal[1]=="FACILITY:table":milestones.setdefault("TABLE_MISSION_ASSIGNED",tick)
        if event=="L0_ROOT_RESULT":
            fields=dict(re.findall(r"\b(goal|statuses)=(\S+)",tail))
            if "goal" in fields and "statuses" in fields:
                for status in fields["statuses"].split(","):root_status[fields["goal"]+":"+status]+=1
        if event=="DECISION":
            d=re.search(r"kind=(\S+) target=(.*?) score=",tail)
            if not d or task=="none":invalid+=1;continue
            kind,target=d.groups()
            label=kind if kind!="SCOUT" else ("directed_transit" if target.startswith(("resource-trip:","district-trip:","base-return:","escape-return:")) else "survey")
            if key in decisions:invalid+=1
            else:decisions[key]=(tick,label)
        if event in ("TASK_BLOCKED","EFFECT_OBSERVED","HEAT_LOAD_EFFECT"):
            terminals[key].append((tick,event,tail))
            if event=="TASK_BLOCKED":blocked[tail.split(" kind=",1)[0]]+=1
        if event=="FACILITY_SHARED":receipts[key].add(event)
    decision_counts=collections.Counter(label for _,label in decisions.values())
    closed_ticks=collections.Counter()
    closed_counts=collections.Counter()
    for key,(start,label) in decisions.items():
        end=terminals.get(key,[])
        if len(end)!=1 or end[0][0]<start:
            if end:invalid+=1
            continue
        closed_ticks[label]+=end[0][0]-start
        closed_counts[label]+=1
    verified=collections.Counter()
    verified_items=collections.Counter()
    verified_ticks=collections.Counter()
    producers=set()
    for key,rows in raw.items():
        if len(rows)!=1:invalid+=1;continue
        r=rows[0];end=terminals.get(key,[])
        if key not in decisions or len(end)!=1:continue
        if end[0][1]!="EFFECT_OBSERVED" or not end[0][2].startswith(r["outcome"]+" "):continue
        for hit in classify(r):
            if hit not in ("gathering","mining","crafting","smelting","facility_placement"):continue
            if hit=="facility_placement" and "FACILITY_SHARED" not in receipts[key]:continue
            verified[hit]+=1
            item=r.get("item")
            if item:
                quantity=r["after"]["stock"].get(item,0)-r["before"]["stock"].get(item,0)
                verified_items[hit+":"+item]+=abs(quantity)
            verified_ticks[hit]+=r["after"]["server_tick"]-r["before"]["server_tick"]
            if hit in ("crafting","smelting","facility_placement"):producers.add(r["actor"])
    denom=sum(closed_ticks.values())
    return {"status":"DIAGNOSTIC_ONLY","autonomy_pass":None,"regression_pass":None,
        "work_tick_range":[min(work_ticks),max(work_ticks)] if work_ticks else None,
        "reported_actors":len(actors),"decision_counts":dict(decision_counts),
        "closed_task_counts":dict(closed_counts),"closed_task_actor_ticks":dict(closed_ticks),
        "closed_task_survey_tick_share":closed_ticks["survey"]/denom if denom else None,
        "reported_milestone_world_ticks":milestones,"mission_assignments":dict(missions),
        "root_status_reports":dict(root_status),"blocked_reports":dict(blocked),
        "recipe_grace_reports":events["RECIPE_DECISION_GRACE"],
        "raw_effect_rows":sum(map(len,raw.values())),"invalid_or_duplicate_records":invalid,
        "observed_production":None if not raw else {"effect_counts":dict(verified),"absolute_item_deltas":dict(verified_items),"actor_ticks":dict(verified_ticks),"distinct_producers":len(producers)},
        "perf_16_windows":None if not perf else {"windows":len(perf),"server_tick_range":[min(p[0] for p in perf),max(p[0] for p in perf)],
            "mean_reported_mod_avg_ms":statistics.mean(p[1] for p in perf),"max_reported_mod_max_ms":max(p[2] for p in perf),
            "mean_reported_settlement_avg_ms":statistics.mean(p[3] for p in perf),"mean_reported_interval_ms":statistics.mean(p[4] for p in perf)},
        "limitations":"World ticks and server ticks are different clocks; closed task ticks exclude idle, unclosed and detached boundaries. Reports and partial stock deltas are not causal proof. Missing raw boundaries are unmeasured. Use a fresh, matched seeded run and existing acceptance suite; never infer regression from this report alone."}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path)
    a=p.parse_args();print(json.dumps(audit(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),ensure_ascii=False,indent=2))
if __name__=="__main__":main()
