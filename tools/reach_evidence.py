#!/usr/bin/env python3
"""AR2-03 reach/support audit: actual logged effects, not independent host proof."""
import argparse, collections, json, pathlib, re

SUPPORT = re.compile(r"SKYLYN_SUPPORT actor=(\S+) event=(PLACED|REMOVED|UNCERTAIN) pos=(.*?) item=(\S+) support_id=(\S+) world=(\S+)")
WORK = re.compile(r"SKYLYN_WORK .*?actor=(\S+) task=(\S+) mission=(\S+) event=(REACH_CANDIDATE|REACH_BLOCKED|REACH_SUPPORT_BLOCKED|SUPPORT_PLAN|SUPPORT_PREPARE|SUPPORT_PREPARE_RESULT|SUPPORT_RETURNED|SUPPORT_RETAINED) ")
KV = re.compile(r"\b([a-z_]+)=([^\s]+)")
CHEAP = {"minecraft:dirt","minecraft:cobblestone"}

def analyze(lines):
    methods=collections.Counter(); blocks=collections.Counter(); prep=collections.Counter()
    sessions={}; errors=[]
    for line in lines:
        m=WORK.search(line)
        if m:
            actor,lease,mission,event=m.groups();d=dict(KV.findall(line[m.end():]))
            if event=="REACH_CANDIDATE": methods[d.get("mechanism","unknown")]+=1
            elif event in ("REACH_BLOCKED","REACH_SUPPORT_BLOCKED"): blocks[d.get("status",d.get("reason","unknown"))]+=1
            elif event.startswith("SUPPORT_PREPARE"): prep[event]+=1
            else:
                sid=d.get("support_id")
                if not sid: continue # historical logs are not AR2-03 evidence
                if event=="SUPPORT_PLAN":
                    if sid in sessions: errors.append(f"duplicate support plan {sid}");continue
                    sessions[sid]={"actor":actor,"item":d.get("item"),"placed":set(),"removed":set(),"uncertain":set(),"returned":False,"retained":False}
                    if d.get("item") not in CHEAP:errors.append(f"unsupported material {sid}")
                    try:
                        n=int(d["debit_budget"])
                        if not 1<=n<=5 or int(d["cleanup_budget"])!=n:raise ValueError()
                    except (KeyError,ValueError):errors.append(f"invalid budget {sid}")
                elif sid in sessions:
                    row=sessions[sid]
                    if row["actor"]!=actor:errors.append(f"actor mismatch {sid}")
                    if event=="SUPPORT_RETURNED":
                        row["returned"]=True
                        if row["placed"]!=row["removed"] or row["uncertain"]:errors.append(f"return without clean observed column {sid}")
                    else:row["retained"]=True
                else:errors.append(f"unknown support plan {sid}")
        m=SUPPORT.search(line)
        if m:
            actor,event,pos,item,sid,world=m.groups()
            row=sessions.get(sid)
            if row is None:errors.append(f"effect without plan {sid}");continue
            if actor!=row["actor"] or item!=row["item"] or item not in CHEAP:errors.append(f"effect identity/material mismatch {sid}")
            cell=world+":"+pos
            if event=="PLACED":
                if cell in row["placed"] or row["returned"] or row["uncertain"]:errors.append(f"invalid placement {sid}")
                row["placed"].add(cell)
                if len(row["placed"])>5:errors.append(f"column budget exceeded {sid}")
            elif event=="REMOVED":
                if cell not in row["placed"] or cell in row["removed"] or row["uncertain"]:errors.append(f"unverified cleanup {sid}")
                row["removed"].add(cell)
            else:row["uncertain"].add(cell)
    records={k:{**v,"placed":len(v["placed"]),"removed":len(v["removed"]),"uncertain":len(v["uncertain"]),
                  "observed_remaining":len(v["placed"]-v["removed"])} for k,v in sessions.items()}
    return {"status":"OBSERVED" if sessions or methods or blocks else "NOT_OBSERVED","reach_requests":dict(methods),"blocked":dict(blocks),
            "preparation_events":dict(prep),"support_sessions":records,"errors":errors,"c2_status":"UNTESTED"}

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
