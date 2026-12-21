#!/usr/bin/env python3
"""AR2-06 lifecycle trace consistency. Not a native restart or inventory audit."""
import argparse,json,pathlib,re
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(REGISTER|ACTOR_CONTROL_LOST|REVOKED|ORG_ARCHIVE_RESTORED|ORG_ARCHIVE_REJECTED|RECOVERY_GRANTED|RECOVERY_REVIEW|ORG_RECOVERY_RECONCILED|ORG_RECOVERY_OBSERVED_LOSS) ")
KV=re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    active={};seen=set();epochs=set();restored=[];reviews=[];reconciled=[];errors=[];events=0
    for line in lines:
        m=EVENT.search(line)
        if not m:continue
        tick,actor,task,mission,event=m.groups();d=dict(KV.findall(line[m.end():]))
        if event=="REGISTER" and "generation" not in d:continue
        events+=1
        try:
            if event=="REGISTER":
                gen=d["generation"];epoch=d["epoch"]
                if actor in active or gen in seen or epoch in epochs:raise ValueError("reused or overlapping control identity")
                active[actor]=(gen,epoch);seen.add(gen);epochs.add(epoch)
            elif event=="ACTOR_CONTROL_LOST":
                if active.get(actor)!=(d["generation"],d["epoch"]):raise ValueError("lost control does not match active generation")
                active.pop(actor)
            elif event=="REVOKED":
                if actor in active:raise ValueError("revocation without invalidation")
            elif event=="ORG_ARCHIVE_RESTORED":
                if actor not in active or d.get("active_claims")!="0" or d.get("historical_only")!="true":raise ValueError("restore is not detached")
                restored.append({"actor":actor,**d})
            elif event=="RECOVERY_GRANTED":
                if actor not in active or d.get("fresh_lease")!="true":raise ValueError("missing fresh grant")
            elif event=="RECOVERY_REVIEW":
                if actor not in active or d.get("replay")!="false":raise ValueError("replay or no current grant")
                reviews.append({"actor":actor,**d})
            elif event=="ORG_RECOVERY_RECONCILED":
                if actor not in active or d.get("replay")!="false":raise ValueError("reconciliation without active authority")
                reconciled.append({"actor":actor,**d})
        except (ValueError,KeyError,TypeError) as e:errors.append(f"{event} actor={actor}: {e}")
    return {"status":"OBSERVED" if events else "NOT_OBSERVED","generations":len(seen),"active":active,"restored":restored,"reviews":reviews,"reconciled":reconciled,"errors":errors,"c2_status":"UNTESTED"}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("logs",type=pathlib.Path,nargs="+");a=p.parse_args()
    print(json.dumps(analyze(line for path in a.logs for line in path.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
