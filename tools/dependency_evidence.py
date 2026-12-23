#!/usr/bin/env python3
"""AR2-04 consistency audit. A log is not independent native-world proof."""
import argparse, json, pathlib, re
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(ORG_DEPENDENCY_REQUEST|ORG_DEPENDENCY_DEPOSIT|ORG_DEPENDENCY_RECEIVED|ORG_TASK_ATTACHED|ORG_TASK_DETACHED|ORG_TASK_ACCEPTED|CX4_INITIALIZED|CX4_FINAL_OBSERVATION|CX4_TIMEOUT|CX4_ABORTED) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    requests={}; attachments={};effects=set();accepted=set();fixtures=[];errors=[]
    for line in lines:
        m=EVENT.search(line)
        if not m:continue
        tick,actor,lease,mission,event=m.groups()
        d=dict(KV.findall(line[m.end():]));task=d.get("org_task");dep=d.get("dependency")
        try:
            if event=="ORG_TASK_ATTACHED":
                if task in attachments:raise ValueError("multiple active task attachments")
                attachments[task]=(actor,d["mission_ref"])
            elif event=="ORG_TASK_DETACHED":
                if attachments.get(task)!=(actor,d["mission_ref"]):raise ValueError("detach does not match attachment")
                attachments.pop(task,None)
            elif event=="ORG_TASK_ACCEPTED":
                if attachments.get(task)!=(actor,d["mission_ref"]):raise ValueError("acceptance does not match attachment")
                attachments.pop(task,None);accepted.add(task)
            elif event=="ORG_DEPENDENCY_REQUEST":
                if dep in requests or attachments.get(task)!=(actor,d["mission_ref"]):raise ValueError("duplicate request or no task attachment")
                n=int(d["qty"])
                if not 1<=n<=16:raise ValueError("invalid requested quantity")
                requests[dep]={"task":task,"store":d["store"],"item":d["item"],"requested":n,"deposited":0,"received":0,"donors":[],"receivers":[]}
            elif event in ("ORG_DEPENDENCY_DEPOSIT","ORG_DEPENDENCY_RECEIVED"):
                r=requests[dep]
                if (r["task"],r["store"],r["item"])!=(task,d["store"],d["item"]):raise ValueError("dependency identity mismatch")
                if lease=="none" or lease in effects:raise ValueError("missing or duplicate operation")
                qty,debit,credit=int(d["quantity"]),int(d["debit"]),int(d["credit"])
                if not 0<qty<=debit==credit:raise ValueError("unconfirmed inventory deltas")
                attached=attachments.get(task)
                if event.endswith("DEPOSIT"):
                    if not attached or actor==attached[0] or r["deposited"]+qty>r["requested"]:raise ValueError("invalid donor or excess credit")
                    r["deposited"]+=qty;r["donors"].append(actor)
                else:
                    if attached!=(actor,d["mission_ref"]) or debit!=qty or r["received"]+qty>r["deposited"]:raise ValueError("invalid withdrawal")
                    r["received"]+=qty;r["receivers"].append(actor)
                effects.add(lease)
            else:fixtures.append({"event":event,"actor":actor,"tick":int(tick),**d})
        except (ValueError,KeyError,TypeError) as e:errors.append(f"{event} dependency={dep}: {e}")
    for r in requests.values():
        r["confirmed_cross_member_transfer"]=r["received"]>0 and bool(set(r["donors"])-set(r["receivers"]))
        r["facility_accepted"]=r["task"] in accepted
    return {"status":"OBSERVED" if requests or fixtures else "NOT_OBSERVED","dependencies":requests,"fixtures":fixtures,"errors":errors,"c2_status":"UNTESTED"}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
