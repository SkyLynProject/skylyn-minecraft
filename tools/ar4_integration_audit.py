#!/usr/bin/env python3
"""AR4-14I receipt consistency audit. Whole run log, not a proof of native correctness."""
import argparse,collections,json,pathlib,re,sys
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(\S+) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
KINDS={"FORESTRY_PROJECT_BEGIN","FORESTRY_PROJECT_REATTACHED","FORESTRY_REMOVAL_SETTLED",
       "FORESTRY_PICKUP_SETTLED","FORESTRY_PROJECT_RESULT","FORESTRY_PROJECT_ATTACH_DEFERRED",
       "FORESTRY_EFFECT_RECONCILED","L1_MISSION_RETAINED","L1_RELAY_POLICY","L1_STOCK_STATE"}
def analyze(lines):
    projects={};active={};receipts=set();events=collections.Counter();errors=[];reviews=[]
    def integer(d,key):
        n=int(d[key])
        if n<0:raise ValueError(key)
        return n
    def flag(d,key):
        if d[key] not in ("true","false"):raise ValueError(key)
        return d[key]=="true"
    for line in lines:
        m=EVENT.search(line)
        if not m:continue
        tick,actor,task,mission,event=m.groups()
        if event not in KINDS:continue
        events[event]+=1
        d=dict(KV.findall(line[m.end():]))
        try:
            if event=="FORESTRY_PROJECT_ATTACH_DEFERRED":
                if d.get("reason")=="JOURNAL_CAPACITY":reviews.append("forestry journal capacity reached")
                continue
            if event=="L1_RELAY_POLICY":
                if integer(d,"admission_limit")>2:raise ValueError("relay policy limit")
                continue
            if event=="L1_STOCK_STATE":
                actual=integer(d,"actual_deficit");acquisition=integer(d,"acquisition_deficit")
                if d["state"] not in ("ACQUIRE","DELIVERY_PENDING","SATISFIED","INSPECT") or acquisition>actual or (d["state"]!="ACQUIRE" and acquisition!=0):raise ValueError("stock state quantity")
                if d["state"]=="SATISFIED" and actual!=0:raise ValueError("false satisfaction")
                continue
            if event=="L1_MISSION_RETAINED":
                if d["reason"]=="FORECAST_COVERS_ACQUISITION" and d["task"] in ("none","mission"):raise ValueError("unscoped continuation")
                continue
            pid=d["project"]
            if event in ("FORESTRY_PROJECT_BEGIN","FORESTRY_PROJECT_REATTACHED"):
                if actor in active or task=="none":raise ValueError("duplicate actor binding or absent task")
                if event=="FORESTRY_PROJECT_BEGIN":
                    if pid in projects:raise ValueError("duplicate project")
                    projects[pid]={"state":"ACTIVE","removed":0,"clearance":0,"collected":0}
                else:
                    if pid not in projects or projects[pid]["state"]!="PAUSED":raise ValueError("handoff lacks paused predecessor")
                    projects[pid]["state"]="ACTIVE"
                active[actor]=(pid,task)
                continue
            if pid not in projects or active.get(actor)!=(pid,task):raise ValueError("missing or mismatched original task binding")
            p=projects[pid]
            if event in ("FORESTRY_REMOVAL_SETTLED","FORESTRY_PICKUP_SETTLED"):
                rid=d["receipt"]
                if rid in receipts:raise ValueError("duplicate native receipt")
                if event=="FORESTRY_REMOVAL_SETTLED":
                    p["clearance" if flag(d,"clearance") else "removed"]+=1
                else:
                    n=integer(d,"quantity")
                    if n==0 or d["native_state"] not in ("OBSERVED","BLOCKED","CANCELLED","UNCONFIRMED"):raise ValueError("invalid terminal transfer")
                    if not flag(d,"support"):p["collected"]+=n
                receipts.add(rid)
            elif event=="FORESTRY_PROJECT_RESULT":
                for k in ("removed","clearance","collected"):
                    if integer(d,k)!=p[k]:raise ValueError("cumulative receipt mismatch "+k)
                debts=integer(d,"drop_debts")+integer(d,"terrain_debts")
                unknown=flag(d,"unknown");stem=flag(d,"stem_verified")
                if d["state"] not in ("PAUSED","COMPLETED"):raise ValueError("unexpected project state")
                if d["state"]=="COMPLETED" and (debts or unknown or not stem or p["collected"]<=0 or p["removed"]<=0):
                    raise ValueError("unverified project acceptance")
                if unknown:reviews.append("unknown forestry effect "+pid)
                p.update(state=d["state"],debts=debts,unknown=unknown)
                del active[actor]
        except (KeyError,ValueError,TypeError) as ex:errors.append(f"{event} tick={tick}: {ex}")
    return {"status":"REVIEW_REQUIRED" if errors or reviews else "OBSERVED" if events else "NOT_OBSERVED",
        "events":dict(events),"receipt_count":len(receipts),"project_count":len(projects),
        "completed":sum(p["state"]=="COMPLETED" for p in projects.values()),
        "active_at_end":len(active),"errors":errors,"reviews":reviews,
        "note":"Whole-log consistency only; active end-of-window work is not a failure or acceptance. Missing observations do not prove absence of an ability."}
if __name__=="__main__":
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument("log",type=pathlib.Path);a=ap.parse_args()
    r=analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines())
    print(json.dumps(r,indent=2));sys.exit(0 if r["status"]=="OBSERVED" else 2)
