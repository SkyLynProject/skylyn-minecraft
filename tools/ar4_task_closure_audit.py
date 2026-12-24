#!/usr/bin/env python3
"""AR4-13 task-closure diagnostics. Never a substitute for actual acceptance."""
import argparse, collections, json, pathlib, re
from ar4_collective_audit import WORK
from ar4_production_audit import audit as production
from playability_evidence import parse_effect, classify

def field(tail, name):
    m = re.search(r"(?:^|\s)" + re.escape(name) + r"=(\S+)", tail)
    return m[1] if m else None

def position(tail, name):
    m = re.search(r"(?:^|\s)" + re.escape(name) + r"=(-?\d+), (-?\d+), (-?\d+)", tail)
    return tuple(map(int,m.groups())) if m else None

def audit(lines, expected_actors=None):
    lines=list(lines)
    base=production(lines)
    actors=set()
    groups=collections.defaultdict(set)
    snapshots=collections.defaultdict(dict)
    decisions=collections.Counter()
    mission_states=collections.Counter()
    missions={}
    positive_credit=collections.Counter()
    mission_progress=collections.defaultdict(list)
    lead_last={}
    lead_switches=collections.Counter()
    epochs=collections.defaultdict(set)
    repeated_waypoints=collections.Counter()
    waypoints=set()
    org={}
    intent_ready={}
    reacquire=[]
    self_occupancy=[]
    zero_credit_directed=0
    pose_departure_conflicts=0
    prep_events=collections.Counter()
    service_events=[]
    raw=collections.defaultdict(list)
    registration=collections.defaultdict(list)
    terminal=collections.defaultdict(list)
    org_accept=collections.defaultdict(list)
    mission_accepted=collections.defaultdict(list)
    invalid=0
    for line in lines:
        if "SKYLYN_EFFECT " in line:
            try:
                r=parse_effect(line);raw[(r["actor"],r["task"])].append(r)
            except (ValueError,KeyError,TypeError):invalid+=1
        m=WORK.search(line)
        if not m:continue
        tick, actor, task, mission, event, pos, tail=m.groups()
        tick=int(tick);actors.add(actor);key=(actor,task)
        at=tuple(map(int,pos.split(", ")))
        if event=="WORK_TIME":
            group=field(tail,"group")
            counter=re.search(r"\bticks=\{([^}]*)\}",tail)
            if not group or not counter:invalid+=1;continue
            vals={}
            try:
                for part in counter[1].split(", "):
                    if not part:continue
                    k,v=part.split("=",1)
                    if k in vals or int(v)<0:raise ValueError()
                    vals[k]=int(v)
            except ValueError:invalid+=1;continue
            groups[group].add(actor)
            if actor in snapshots[(group,tick)]:invalid+=1;continue
            snapshots[(group,tick)][actor]=vals
        elif event=="DECISION":
            name=re.search(r"kind=(\S+) target=(.*?) score=",tail)
            if not name:continue
            kind,target=name.groups()
            label=kind
            if kind=="SCOUT":
                label="resource_trip" if target.startswith("resource-trip:") else "district_trip" if target.startswith("district-trip:") else "other_directed" if target.startswith(("base-return:","escape-return:")) else "ordinary_survey"
            decisions[label]+=1
            if label in ("resource_trip","district_trip") and mission!="none":
                mark=(mission,target)
                if mark in waypoints:repeated_waypoints[mission]+=1
                waypoints.add(mark)
        elif event=="MISSION_ASSIGNED":
            mid=field(tail,"id");goal=field(tail,"goal")
            if mid:missions[mid]={"goal":goal,"actor":actor,"tick":tick}
        elif event in ("MISSION_ACCEPTED","MISSION_PAUSED","MISSION_REVOKED"):
            mission_states[event.removeprefix("MISSION_")]+=1
            if event=="MISSION_ACCEPTED":mission_accepted[field(tail,"id")].append((actor,tick,field(tail,"goal")))
        elif event=="MISSION_ATTENTION":
            mid=field(tail,"mission_ref");lead=field(tail,"lead")
            if not mid or not lead:continue
            if mid in lead_last and lead_last[mid]!=lead:lead_switches[mid]+=1
            lead_last[mid]=lead;epochs[mid].add(lead)
        elif event=="MISSION_PROGRESS":
            mid=field(tail,"id");goal=field(tail,"goal")
            try:delta=int(field(tail,"delta"))
            except (ValueError,TypeError):invalid+=1;continue
            if delta>0:positive_credit[goal]+=delta
            if delta==0 and field(tail,"outcome") in ("DISTRICT_APPROACH","EXPEDITION_APPROACH"):zero_credit_directed+=1
            mission_progress[key].append((mid,goal,delta,field(tail,"outcome")))
        elif event=="ORG_TASK_CREATED":
            oid=field(tail,"org_task")
            if oid:org.setdefault(oid,{"site":position(tail,"site"),"created":tick,"role":field(tail,"role"),"attachments":[]})
        elif event=="ORG_TASK_ATTACHED":
            oid=field(tail,"org_task")
            if oid:org.setdefault(oid,{"site":None,"created":None,"role":None,"attachments":[]})["attachments"].append({"actor":actor,"mission":field(tail,"mission_ref"),"tick":tick})
        elif event=="INTENT_CONDITION":
            oid=field(tail,"org_task")
            try:held=int(field(tail,"held"))
            except (TypeError,ValueError):invalid+=1;continue
            if oid and held>0:intent_ready[oid]=(actor,tick)
            elif oid in intent_ready and intent_ready[oid][0]!=actor:
                reacquire.append({"org_task":oid,"prior_carrier":intent_ready[oid][0],"prior_held_tick":intent_ready[oid][1],"new_actor":actor,"tick":tick})
        elif event=="DISTRICT_TRIP_RESULT" and field(tail,"result")=="ARRIVED":
            lead=field(tail,"lead") or ""
            if lead.startswith("district-trip:FACILITY:"):
                for oid,t in org.items():
                    if t["site"]==at and any(a["mission"]==mission for a in t["attachments"]):
                        self_occupancy.append({"org_task":oid,"actor":actor,"tick":tick,"site":at})
        elif event in ("FACILITY_PREPARATION_BOUND","FACILITY_PREPARATION_CHANGED","FACILITY_CARRIER_HANDOFF","L2_PREPARED_CLOSURE_ASSIGNED","FACILITY_CONDITION_BLOCKED","FACILITY_PREPARATION_WAIT","FACILITY_POSE_DEPART","DIRECTED_LEAD_WAIT","L1_BOTTLENECK","L1_BOTTLENECK_CLEARED"):
            prep_events[event]+=1
            if event=="FACILITY_POSE_DEPART" and position(tail,"effect") is not None and position(tail,"effect")==position(tail,"waypoint"):pose_departure_conflicts+=1
        elif event=="FACILITY_SERVICE_READY":
            service_events.append({"actor":actor,"mission":mission,"tick":tick,"effect":position(tail,"effect"),"stance":position(tail,"stance"),"actual_reach":field(tail,"actual_reach")=="true"})
        elif event=="FACILITY_SHARED":registration[key].append((field(tail,"role"),position(tail,"site"),field(tail,"group")))
        elif event=="ORG_TASK_ACCEPTED":org_accept[key].append((field(tail,"org_task"),field(tail,"mission_ref"),field(tail,"operation")))
        elif event=="EFFECT_OBSERVED":terminal[key].append(tail)
    complete=[]
    for group,members in groups.items():
        target=expected_actors if expected_actors is not None else len(members)
        if len(members)!=target:continue
        matching=[(tick,rows) for (g,tick),rows in snapshots.items() if g==group and set(rows)==members]
        if not matching:continue
        tick,rows=max(matching,key=lambda x:x[0])
        sums=collections.Counter()
        for counters in rows.values():sums.update(counters)
        total=sum(sums.values())
        complete.append({"group":group,"tick":tick,"actors":len(rows),"total_actor_ticks":total,
            "state_ticks":dict(sums),"state_shares":{k:v/total for k,v in sums.items()} if total else {}})
    closures=[]
    for key,items in raw.items():
        if len(items)!=1:continue
        row=items[0]
        if "facility_placement" not in classify(row) or len(registration[key])!=1 or len(terminal[key])!=1 or not terminal[key][0].startswith("PLACED "):continue
        role,site,group=registration[key][0]
        if not role or not site or tuple(row["after"].get("site",[]))!=site or row["group"]!=group:continue
        progress=[v for v in mission_progress[key] if v[1]=="FACILITY:"+role and v[2]>0 and v[3]=="PLACED"]
        if len(progress)!=1:continue
        mid=progress[0][0]
        if len(mission_accepted[mid])!=1 or mission_accepted[mid][0][0]!=key[0] or mission_accepted[mid][0][2]!="FACILITY:"+role:continue
        oid=None
        if role=="table":
            if len(org_accept[key])!=1:continue
            oid,ref,operation=org_accept[key][0]
            if not oid or ref!=mid or operation!=key[1] or oid not in org or org[oid]["site"]!=site:continue
            if not any(v["mission"]==mid and v["actor"]==key[0] for v in org[oid]["attachments"]):continue
        closures.append({"role":role,"org_task":oid,"mission":mid,"actor":key[0],"task":key[1],"site":site,
                         "world_tick":row["after"].get("world_tick"),"server_tick":row["after"]["server_tick"]})
    return {"status":"DIAGNOSTIC_ONLY","autonomy_pass":None,"regression_pass":None,
            "expected_actors":expected_actors,"reported_actors":len(actors),"decision_counts":dict(decisions),
            "mission_assignments":len(missions),"mission_terminals":dict(mission_states),"reported_positive_credit":dict(positive_credit),
            "lead_switches":sum(lead_switches.values()),"missions_with_multiple_leads":sum(len(x)>1 for x in epochs.values()),
            "directed_missions":len(epochs),"repeated_directed_waypoints":sum(repeated_waypoints.values()),
            "successful_zero_credit_directed":zero_credit_directed,"pose_departure_effect_cell_conflicts":pose_departure_conflicts,
            "reported_organization_tasks":org,"reacquire_after_prior_held":reacquire,"effect_cell_arrivals":self_occupancy,
            "prepared_closure_events":dict(prep_events),"service_ready_reports":service_events,
            "latest_complete_work_time":complete,"raw_effect_rows":sum(map(len,raw.values())),
            "raw_state_rows":sum("SKYLYN_STATE " in line for line in lines),
            "verified_facility_closures":closures if raw else None,
            "observed_production":base["observed_production"],
            "reported_work_tick_range":base["work_tick_range"],
            "extraction_errors":invalid+base["invalid_or_duplicate_records"],
            "limitations":"Reported events and complete cumulative WORK_TIME snapshots are diagnostic. A held report on a prior actor does not establish current possession. Missing raw effects/state are unmeasured, not zero. Facility closure requires joined raw native block + inventory, registry, mission credit/acceptance and table organization acceptance. No autonomy or regression verdict; compare matched seeded runs and existing independent acceptance gates."}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("log",type=pathlib.Path);p.add_argument("--expected-actors",type=int,choices=(1,4,16))
    a=p.parse_args()
    print(json.dumps(audit(a.log.read_text(encoding="utf-8",errors="replace").splitlines(),a.expected_actors),ensure_ascii=False,indent=2))
if __name__=="__main__":main()
