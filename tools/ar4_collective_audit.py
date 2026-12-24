#!/usr/bin/env python3
"""AR4 diagnostic: separate survey from transit and distinguish reported service effects."""
import argparse,collections,json,pathlib,re
WORK=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(\S+) pos=(-?\d+, -?\d+, -?\d+) (.*)")
LABELS={"SHARED_SURVEY_PUBLISHED","SHARED_RESOURCE_ADMITTED","SHARED_RESOURCE_RESULT","TOOL_SUPPLY_OBSERVED","TOOL_ENABLEMENT_OBSERVED"}
def audit(lines):
    decisions=collections.Counter()
    events=collections.Counter()
    actors=collections.defaultdict(set)
    effects=set()
    engineering=collections.Counter()
    blocked_reasons=collections.Counter()
    route_states=collections.Counter()
    ticks=[]
    state=raw_effect=0
    for line in lines:
        if "SKYLYN_STATE " in line: state+=1
        if "SKYLYN_EFFECT " in line: raw_effect+=1
        m=WORK.search(line)
        if not m:continue
        tick,actor,task,mission,event,_,tail=m.groups()
        ticks.append(int(tick))
        if event=="DECISION":
            d=re.search(r"kind=(\S+) target=(.*?) score=",tail)
            if not d:continue
            kind,target=d.groups()
            decisions["total"]+=1
            decisions[kind]+=1
            if kind=="SCOUT":
                cls=("resource_transit" if target.startswith("resource-trip:") else "district_transit" if target.startswith("district-trip:") else "base_return" if target.startswith("base-return:") else "survey")
                decisions[cls]+=1
                actors[cls].add(actor)
        if event in {"L2_BASE_TEMPLATE_SELECTED","MINE_RETURN_GEOMETRY","MINE_CONDITION_BLOCKED","MINE_SERVICE_APPROACH","MINE_GEOMETRY_OBSERVED","MINE_CELL_REMOVED"}:
            engineering[event]+=1
            if event=="MINE_CONDITION_BLOCKED":
                reason=re.search(r"\breason=(\S+)",tail)
                if reason:blocked_reasons[reason.group(1)]+=1
            if event=="MINE_RETURN_GEOMETRY":
                status=re.search(r"\bstate=(\S+)",tail)
                if status:route_states[status.group(1)]+=1
        if event in LABELS:
            identity=(actor,task,event)
            if identity not in effects:
                effects.add(identity);events[event]+=1;actors[event].add(actor)
    return {"status":"LOG_DIAGNOSTIC_ONLY","autonomy_pass":None,
            "raw_state_records":state,"raw_effect_records":raw_effect,
            "decision_counts":dict(decisions),"report_counts":dict(events),
            "engineering_report_counts":dict(engineering),"mine_blocked_reason_reports":dict(blocked_reasons),
            "mine_return_geometry_reports":dict(route_states),
            "distinct_actors_by_report_or_decision_class":{k:len(v) for k,v in sorted(actors.items())},
            "tick_range":[min(ticks),max(ticks)] if ticks else None,
            "note":"Decision counts are not actor-time. Missing report categories are unmeasured, not zero effects. Shared-resource reports show attribution at admission, not proof of time saved. Tool receipts require raw effect/stock reconciliation. Engineering counts are reports, not unique builds or native traversal proof."}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path)
    a=p.parse_args();print(json.dumps(audit(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
if __name__=="__main__":main()
