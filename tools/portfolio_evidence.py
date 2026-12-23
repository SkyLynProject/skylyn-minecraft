#!/usr/bin/env python3
"""AR2-08a trace-only causal evidence; no aggregate intelligence score."""
import argparse,collections,json,pathlib,re
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(PORTFOLIO_PUBLISHED|EXECUTION_INVALIDATED|MISSION_ASSIGNED|MISSION_PAUSED|MISSION_ACCEPTED|MISSION_REVOKED|MISSION_FAILED) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    groups={};events=collections.Counter();linked=[];unlinked=[];errors=[]
    for l in lines:
        m=EVENT.search(l)
        if not m:continue
        tick,actor,lease,mission,event=m.groups();d=dict(KV.findall(l[m.end():]))
        if "group" not in d or "revision" not in d:continue
        events[event]+=1
        try:
            group=d["group"];rev=int(d["revision"]);g=groups.setdefault(group,{"last":0,"revisions":{},"assignments":0,"closures":0})
            if event=="PORTFOLIO_PUBLISHED":
                if int(d["previous"])!=g["last"] or rev!=g["last"]+1:raise ValueError("missing or repeated portfolio revision")
                g["last"]=rev;g["revisions"][rev]={"removed":d["removed"].split(",") if d["removed"]!="none" else [],"added":d["added"].split(",") if d["added"]!="none" else [],"invalidations":[]}
            elif event=="MISSION_ASSIGNED":g["assignments"]+=1
            elif event=="EXECUTION_INVALIDATED":
                row={"actor":actor,"lease":lease,"mission":d["mission_ref"],"goal":d["goal"],"cause":d["cause"],"revision":rev,"group":group,"tick":int(tick)}
                r=g["revisions"].get(rev)
                if d["cause"]=="PORTFOLIO_REMOVED" and r and d["goal"] in r["removed"]:
                    r["invalidations"].append(row);linked.append(row)
                else:unlinked.append(row)
            else:g["closures"]+=1
        except (KeyError,ValueError,TypeError) as ex:errors.append(f"{event}: {ex}")
    return {"status":"OBSERVED" if events else "NOT_OBSERVED","events":dict(events),"groups":groups,
        "same_revision_removal_links":linked,"unlinked_invalidations":unlinked,"errors":errors,
        "note":"Only explicit matching removal predicates are linked. This is not full cross-layer causality, action cost or a regression verdict."}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
