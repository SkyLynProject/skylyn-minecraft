#!/usr/bin/env python3
"""AR2-05 L3 intent lifecycle log audit. Does not certify native effects."""
import argparse,json,pathlib,re
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(L3_INTENT_CREATED|L3_INTENT_EXECUTION|L3_INTENT_FEEDBACK|L3_INTENT_BLOCKED|L3_INTENT_CLOSED|CX5_INITIALIZED|CX5_FINAL_OBSERVATION|CX5_TIMEOUT|CX5_ABORTED) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    intents={};actors={};leases=set();fixtures=[];errors=[]
    for line in lines:
        m=EVENT.search(line)
        if not m:continue
        tick,actor,task,mission,event=m.groups();d=dict(KV.findall(line[m.end():]));i=d.get("intent")
        try:
            if event.startswith("CX5_"):
                fixtures.append({"event":event,"actor":actor,"tick":int(tick),**d});continue
            if event=="L3_INTENT_CREATED":
                if not i or i in intents or actor in actors:raise ValueError("duplicate active intent")
                intents[i]={"actor":actor,"mission":d["mission_ref"],"state":"READY","active":None,"executions":0,"feedback":{}}
                actors[actor]=i;continue
            r=intents[i]
            if actors.get(actor)!=i or r["mission"]!=d["mission_ref"]:raise ValueError("stale intent or mission")
            if event=="L3_INTENT_EXECUTION":
                lease=d["lease"]
                if r["active"] or lease in leases or task!=lease or r["state"]=="UNCERTAIN":raise ValueError("conflicting execution")
                leases.add(lease);r["active"]=lease;r["state"]="RUNNING";r["executions"]+=1
            elif event=="L3_INTENT_FEEDBACK":
                if r["active"]!=d["lease"] or task!=d["lease"]:raise ValueError("late or mismatched feedback")
                state={"OBSERVED":"READY","BLOCKED":"BLOCKED","INTERRUPTED":"INTERRUPTED","UNKNOWN":"UNCERTAIN"}[d["feedback"]]
                if state!=d["state"]:raise ValueError("inconsistent feedback state")
                r["active"]=None;r["state"]=state
                r["feedback"][d["feedback"]]=r["feedback"].get(d["feedback"],0)+1
            elif event=="L3_INTENT_BLOCKED":
                if r["active"] or r["state"]=="UNCERTAIN":raise ValueError("invalid blocked transition")
                r["state"]="BLOCKED"
            else:
                if d["state"] not in ("CLOSED","SATISFIED"):raise ValueError("invalid terminal state")
                r["state"]=d["state"];r["active"]=None;actors.pop(actor)
        except (KeyError,ValueError,TypeError) as e:errors.append(f"{event} intent={i}: {e}")
    return {"status":"OBSERVED" if intents or fixtures else "NOT_OBSERVED","intents":intents,"fixtures":fixtures,"errors":errors,"c2_status":"UNTESTED"}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
