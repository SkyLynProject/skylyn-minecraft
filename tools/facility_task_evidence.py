#!/usr/bin/env python3
"""AR2-02 organization/task evidence; log consistency only, not C2 certification."""
import argparse,json,pathlib,re,uuid
from placement_evidence import analyze as placement, EVENT as PLACE_EVENT
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(ORG_TASK_CREATED|ORG_TASK_ATTACHED|ORG_TASK_DETACHED|ORG_TASK_ACCEPTED|ORG_TASK_UNCERTAIN|INTENT_CONDITION|CX0_INITIALIZED|CX0_FINAL_OBSERVATION|CX0_TIMEOUT|CX0_ABORTED) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    lines=list(lines); tasks={};active={};accepted={};fixtures={};errors=[];conditions=[]
    proposals={};registrations=set()
    for line in lines:
        p=PLACE_EVENT.search(line)
        if p:
            d=dict(KV.findall(line[p.end():]))
            if p.group(4)=="HOST_PLACE_PROPOSED": proposals[d.get("operation")]=d
            elif p.group(4)=="HOST_PLACE_REGISTERED": registrations.add(d.get("operation"))
        m=EVENT.search(line)
        if not m:continue
        tick,actor,lease,mission,event=m.groups();d=dict(KV.findall(line[m.end():]));t=d.get("org_task")
        try:
            if event.startswith("CX0_"):
                row=fixtures.setdefault(actor,{})
                if event in row:raise ValueError("duplicate fixture event")
                row[event]={"tick":int(tick),**d}
                continue
            uuid.UUID(t or "")
            if event=="ORG_TASK_CREATED":
                if t in tasks:raise ValueError("duplicate task")
                tasks[t]={"state":"WAITING","attachments":0}
                continue
            if t not in tasks:raise ValueError("unknown task")
            row=tasks[t]
            if event=="ORG_TASK_ATTACHED":
                ref=d["mission_ref"]; intent=d["intent"];uuid.UUID(ref);uuid.UUID(intent)
                if row["state"] not in ("WAITING","PAUSED") or actor in active or ref in [a[1] for a in active.values()]:
                    raise ValueError("conflicting or terminal attachment")
                row["state"]="ACTIVE";row["attachments"]+=1
                active[actor]=(t,ref,intent)
            elif event=="ORG_TASK_DETACHED":
                if active.get(actor,())[:2]!=(t,d["mission_ref"]):
                    raise ValueError("detach not current")
                active.pop(actor);row["state"]="PAUSED"
            elif event=="INTENT_CONDITION":
                if active.get(actor)!=(t,d["mission_ref"],d["intent"]):
                    raise ValueError("condition not current")
                held=int(d["held"])
                if held<0 or d["condition"]!=("REACH_AND_PLACE" if held else "ACQUIRE_ITEM"):
                    raise ValueError("condition contradicts stock")
                conditions.append(d["condition"])
            elif event=="ORG_TASK_ACCEPTED":
                if active.get(actor,())[:2]!=(t,d["mission_ref"]):
                    raise ValueError("acceptance not current")
                op=d["operation"]
                if op in accepted:raise ValueError("duplicate effect")
                accepted[op]=t
                active.pop(actor);row["state"]="ACCEPTED"
            elif event=="ORG_TASK_UNCERTAIN":
                if row["state"] not in ("ACTIVE","PAUSED"):raise ValueError("invalid uncertainty transition")
                if active.get(actor,())[:1]==(t,):active.pop(actor)
                row["state"]="UNCERTAIN"
        except (ValueError,KeyError,TypeError) as e: errors.append(f"{event} task={t}: {e}")
    port=placement(lines)
    for op,t in accepted.items():
        if op not in registrations or proposals.get(op,{}).get("org_task")!=t:
            errors.append(f"accepted task {t} missing matching registered host effect")
    for actor,row in fixtures.items():
        start=row.get("CX0_INITIALIZED");end=row.get("CX0_FINAL_OBSERVATION")
        if not start:row["evidence_status"]="INCOMPLETE"
        elif end:
            row["evidence_status"]="OBSERVED_MATCH" if (end.get("org_task") in accepted.values() and end.get("block")=="minecraft:crafting_table" and end.get("held")=="0" and end.get("registered")=="true" and end["tick"]-start["tick"]<=1200) else "OBSERVED_MISMATCH"
        elif "CX0_TIMEOUT" in row or "CX0_ABORTED" in row:row["evidence_status"]="STOPPED"
        else:row["evidence_status"]="INCOMPLETE"
    return {"status":"OBSERVED" if tasks or fixtures else "NOT_OBSERVED","tasks":tasks,"accepted_effects":accepted,"conditions":conditions,"fixtures":fixtures,"placement":port,"errors":errors,"c2_status":"UNTESTED"}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
