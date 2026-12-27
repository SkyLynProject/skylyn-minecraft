#!/usr/bin/env python3
"""RG2-B1 read-only protocol audit. Original RG1 screens remain authoritative."""
from __future__ import annotations
import argparse
from collections import Counter, defaultdict
from pathlib import Path
import re
import sys

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from rg_evidence import check_seal, read, require, seal, sha, write_new
from playability_evidence import parse_effect, classify
from server_research import EVENT

HELD="b8e06a907a3779823b2820dcc57bbf9ff9f86e1d"
STORAGE="general","materials","minerals","food"

def fields(line):
    return dict(re.findall(r"\b(\w+)=([^\s]+)",line))

def xyz(detail, name):
    m=re.search(r"\b"+re.escape(name)+r"=(-?\d+),\s*(-?\d+),\s*(-?\d+)",detail)
    require(m is not None,"missing XYZ: "+name)
    return tuple(map(int,m.groups()))

def physical_placement(e,site):
    return (e["item"]=="minecraft:chest" and "facility_placement" in classify(e)
            and tuple(e["after"]["site"])==site)

def historical(rows,states,role):
    events=Counter()
    missions=set();blocked=set();first=[];bounds=[];releases=[];shared=[]
    for tick,actor,task,mission,event,detail in rows:
        d=fields(detail)
        if d.get("role")!=role and d.get("goal")!="FACILITY:"+role:continue
        if event in {"MISSION_ASSIGNED","FACILITY_PREPARATION_BOUND","FACILITY_CONDITION_BLOCKED","L2_RECONCILE","FACILITY_SHARED","L2_FACILITY_SITE_RELEASED"}:
            events[event]+=1
        if event=="MISSION_ASSIGNED":missions.add(mission)
        if event=="FACILITY_CONDITION_BLOCKED" and d.get("held")=="1":
            if mission not in blocked:first.append(tick)
            blocked.add(mission)
        if event=="FACILITY_PREPARATION_BOUND":bounds.append({"tick":tick,"actor":d["carrier"],"site":xyz(detail,"site")})
        if event=="L2_FACILITY_SITE_RELEASED": releases.append(tick)
        if event=="FACILITY_SHARED": shared.append(tick)
    plan=Counter();registered=0;holders=0
    for s in states.values():
        for a in s["facility_plan"]:
            if a["role"]==role:
                plan[tuple(a["site"])]+=1;registered+=int(a["registered"])
        for a in s["oa_assets"]:
            if a.get("holdings",{}).get("minecraft:chest",0)>0:holders+=1
    return {"role":role,"events":dict(events),"assigned_missions":len(missions),
            "blocked_distinct_missions":len(blocked),"first_blocked_ticks":first,
            "preparation_bindings":bounds,"site_releases":releases,"shares":shared,
            "planned_site_samples":[{"site":site,"samples":count} for site,count in sorted(plan.items())],
            "registered_samples":registered,"all_chest_holder_actor_samples":holders,
            "note":"Old broad service_pose_or_site denials are historical context; they do not prove the new qualified predicates."}

def adjudicate(rows,states,effects):
    denials=defaultdict(dict);relocations=[];shares=[];stock=[];deferred=Counter();attempts=Counter()
    for tick,actor,task,mission,event,detail in rows:
        d=fields(detail)
        if event=="FACILITY_SHARED":shares.append((tick,actor,task,mission,d.get("group"),d.get("role"),xyz(detail,"site")))
        if event=="STOCK_DELTA" and "haul" not in d and "request" not in d:
            stock.append((tick,actor,task,mission,d))
        if event not in {"RG2B_SITE_DENIAL","RG2B_SITE_RELOCATED","RG2B_SITE_REVIEW_DEFERRED"}:continue
        group,role,generation=d.get("group"),d.get("role"),d.get("generation")
        require(role and role in STORAGE and group in {g["id"] for g in states.values()},"recovery scope")
        if event=="RG2B_SITE_DENIAL":
            require(d["absence_observed"]=="true" and d["credit"]=="0" and d["mission_ref"]==mission and generation is not None,"invalid denial provenance")
            require(d["reason"] in {"CHEST_NEIGHBOR_CONDITION","CHEST_HEADROOM","FACILITY_SCORE_REJECTED"},"unqualified denial reason")
            key=group,role,actor,generation,xyz(detail,"site")
            require(mission not in denials[key],"duplicate mission witness")
            denials[key][mission]=[tick]
        elif event=="RG2B_SITE_REVIEW_DEFERRED":
            attempts[group,role]+=1
            require(int(d["attempt"])==attempts[group,role],"review attempt sequence")
            require(d["physical_write"]=="false" and d["credit"]=="0" and 1<=int(d["attempt"])<=3,"invalid deferred review")
            deferred[group,role]+=1
        else:
            attempts[group,role]+=1
            require(int(d["attempt"])==attempts[group,role],"review attempt sequence")
            old,new=xyz(detail,"old"),xyz(detail,"new")
            require(old!=new and d["physical_write"]=="false" and d["credit"]=="0" and
                    d["mission_ref"]==mission and 1<=int(d["attempt"])<=3,"invalid relocation")
            ids=d["missions"].split(",");key=group,role,actor,generation,old
            require(len(set(ids))==len(ids)==int(d["witnesses"]) and 3<=len(ids)<=8 and mission in ids,"distinct mission bound")
            require(all(i in denials[key] for i in ids),"missing qualified denial witness")
            times=[denials[key][i][0] for i in ids]
            require(min(times)==int(d["first"]) and max(times)==int(d["last"]) and
                    120<=max(times)-min(times) and 0<=tick-max(times) and tick-min(times)<=2400,"stale/short witness")
            require(not any(x["group"]==group and x["role"]==role for x in relocations),"relocation budget exceeded")
            relocations.append({"group":group,"role":role,"actor":actor,"mission":mission,"tick":tick,
                                "old":old,"new":new,"witness_missions":ids,"placement":None,"deposit":None})
    require(all(n<=3 for n in deferred.values()),"review budget exceeded")
    for r in relocations:
        for tick,actor,task,mission,group,role,site in shares:
            if (group,role,site)!=(r["group"],r["role"],r["new"]) or tick<r["tick"]:continue
            e=effects.get((actor,task))
            if e is None or e["group"]!=group or e["mission"]!=mission or not physical_placement(e,site) or e["after"]["world_tick"]!=tick or e["before"]["world_tick"]<r["tick"]:continue
            # Physical placement and later registered, observed native chest.
            matches=[(t,w["id"]) for t,g in states.items() if t>=e["after"]["server_tick"] and g["id"]==group
                     for w in g["warehouses"] if w["role"]==role and tuple(w["pos"])==site and w["observed"] is True]
            if not matches:continue
            st,store=min(matches);r["placement"]={"tick":tick,"actor":actor,"task":task,"mission":mission,"store":store,"observed_state_tick":st}
            for dt,da,dta,dm,d in stock:
                if dt<tick or d.get("store")!=store or d.get("role")!=role:continue
                delta=int(d.get("delta","0"))
                if delta<=0:continue
                ef=effects.get((da,dta));item=d.get("item")
                if (not ef or ef["group"]!=group or ef["mission"]!=dm or
                    ef["kind"]!="HAUL" or ef["outcome"]!="TRANSFER_OBSERVED" or not ef["reported_ok"]):
                    continue
                a,b=ef["after"],ef["before"]
                if (ef["item"]==item and a["world_tick"]==dt and b["world_tick"]>=tick and tuple(b.get("site",[]))==tuple(a.get("site",[]))==site
                    and b["stock"].get(item,0)-a["stock"].get(item,0)==delta):
                    r["deposit"]={"tick":dt,"actor":da,"task":dta,"item":item,"quantity":delta,
                                  "evidence":"ACTOR_DELTA_AND_STOCK_RECEIPT_ONLY"};break
            break
    return {"qualified_denial_missions":sum(len(x) for x in denials.values()),
            "relocations":relocations,"deferred_reviews":sum(deferred.values()),
            "confirmed_placement_chains":sum(x["placement"] is not None for x in relocations),
            "confirmed_deposit_chains":sum(x["deposit"] is not None for x in relocations)}

def verify_art(path,artifact):
    p=Path(path or artifact["path"])
    require(p.is_file() and p.stat().st_size==artifact["bytes"] and sha(p)==artifact["sha256"],"artifact missing/changed: "+str(p))
    return p

def audit(report_path,log_path=None,field_path=None,expected=None):
    report=check_seal(read(report_path))
    require(report["status"]=="HARD_READY" and report["release"]=="HOLD","not hard-ready")
    require(report["identity"]["commit"]==expected,"source identity mismatch")
    log=verify_art(log_path,report["artifacts"]["server.log"])
    field=read(verify_art(field_path,report["replay_artifacts"]["field-review.json"]))["candidate"]
    m=field["measurement"];start,end=m["server_start"],m["server_end"];offset=m["world_start"]-start
    require(field["sha256"]==report["artifacts"]["measurement.log"]["sha256"] and end-start==24000 and field["evidence_error_count"]==field["unknown_actor_ticks"]==m["world_clock_mismatch_count"]==0,
            "invalid canonical window")
    rows=[];states={};effects={}
    with log.open(encoding="utf8") as stream:
        for line in stream:
            if "SKYLYN_STATE " in line:
                import json
                state=json.loads(line.split("SKYLYN_STATE ",1)[1]);tick=state["server_tick"]
                if start<=tick<=end:
                    require(state["schema"]==1 and len(state["actors"])==16 and len(state["groups"])==1 and tick not in states,"invalid state")
                    states[tick]=state["groups"][0]
            if "SKYLYN_EFFECT " in line:
                e=parse_effect(line)
                if e["kind"] in {"FACILITY","HAUL"} and start<=e["after"]["server_tick"]<=end:
                    require(e["after"]["world_tick"]-e["after"]["server_tick"]==offset,"effect clock")
                    k=e["actor"],e["task"];require(k not in effects,"duplicate effect");effects[k]=e
            mo=EVENT.search(line)
            if not mo:continue
            tick,actor,task,mission,event,detail=mo.groups();tick=int(tick)
            if start+offset<=tick<=end+offset and event in {"MISSION_ASSIGNED","FACILITY_PREPARATION_BOUND",
                "FACILITY_CONDITION_BLOCKED","L2_RECONCILE","FACILITY_SHARED","L2_FACILITY_SITE_RELEASED",
                "STOCK_DELTA","RG2B_SITE_DENIAL","RG2B_SITE_RELOCATED","RG2B_SITE_REVIEW_DEFERRED"}:
                rows.append((tick,actor,task,mission,event,detail))
    require(set(states)==set(range(start,end+1,100)) and len({g["id"] for g in states.values()})==1,"state coverage")
    require(sum(w["observed"] for w in states[end]["warehouses"])==report["metrics"]["final_observed_warehouses"],"warehouse count conflict")
    trace=adjudicate(rows,states,effects)
    return seal({"kind":"RG2B_FACILITY_RECOVERY","source_commit":expected,"report_sha256":sha(report_path),
                 "server_sha256":sha(log),"window":[start,end],"world_window":[start+offset,end+offset],"state_samples":len(states),
                 "roles":[historical(rows,states,r) for r in STORAGE],
                 "witnesses":trace,"rg1_signals":report["screen"]["signals"],"rg1_gaps":report["screen"]["gaps"],
                 "non_regression_pass":None,"gate2_pass":None,"release":"HOLD",
                 "status":"REFERENCE_ONLY" if expected==HELD else
                          "NATIVE_PLACEMENT_AND_DEPOSIT_OBSERVED" if trace["confirmed_deposit_chains"] else
                          "NATIVE_PLACEMENT_ONLY" if trace["confirmed_placement_chains"] else
                          "NO_DIRECT_CLOSURE"})

def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--report",required=True,type=Path);p.add_argument("--server-log",type=Path)
    p.add_argument("--field-review",type=Path);p.add_argument("--expected-commit",required=True);p.add_argument("--output",required=True,type=Path)
    a=p.parse_args(argv)
    try:
        result=audit(a.report,a.server_log,a.field_review,a.expected_commit)
        write_new(a.output,result);print(result["status"])
        return 0 if result["status"] in {"REFERENCE_ONLY","NATIVE_PLACEMENT_AND_DEPOSIT_OBSERVED"} else 3
    except (ValueError,KeyError,TypeError,OSError) as e:
        print("RG2B BLOCKED",e,file=sys.stderr);return 2
if __name__=="__main__":raise SystemExit(main())
