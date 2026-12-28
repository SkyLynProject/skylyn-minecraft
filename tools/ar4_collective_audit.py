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
    traversals=set()
    lifecycle=collections.Counter()
    road_users=collections.defaultdict(set)
    engineering_costs=collections.defaultdict(lambda:{"actor_ticks":0,"actions":0,"placed":0})
    cost_receipts=set()
    cost_invalid=0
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
        if event in {"L2_BASE_TEMPLATE_SELECTED","MINE_RETURN_GEOMETRY","MINE_RETURN_TRAVERSED","MINE_CONDITION_BLOCKED","MINE_SERVICE_APPROACH","MINE_GEOMETRY_OBSERVED","MINE_CELL_REMOVED"}:
            engineering[event]+=1
            if event=="MINE_CONDITION_BLOCKED":
                reason=re.search(r"\breason=(\S+)",tail)
                if reason:blocked_reasons[reason.group(1)]+=1
            if event=="MINE_RETURN_GEOMETRY":
                status=re.search(r"\bstate=(\S+)",tail)
                if status:route_states[status.group(1)]+=1
            if event=="MINE_RETURN_TRAVERSED":
                proof=re.search(r"\bproject=(\S+) move=(\S+) stands=(\d+)\b",tail)
                if proof and 2<=int(proof.group(3))<=10 and " traversal_proven=true credit=0" in tail:
                    traversals.add((actor,proof.group(1),proof.group(2)))
        if event in {"ENGINEERING_ASSET_REVALIDATED","ENGINEERING_MAINTENANCE_NEEDED","ENGINEERING_ROAD_USER","ENGINEERING_ACTION_COST","L0_ECONOMIC_ADVICE","SHARED_TRAVEL_EXPERIENCE"}:
            lifecycle[event]+=1
            asset=re.search(r"\basset=(\S+)",tail)
            if event=="ENGINEERING_ROAD_USER" and asset and "physical_transition=true" in tail:
                road_users[asset.group(1)].add(actor)
            if event=="ENGINEERING_ACTION_COST":
                mcost=re.search(r"\bactor_ticks=(\d+) placed=(true|false) includes_upstream=false",tail)
                if not asset or not mcost or task in ("none","-") or int(mcost.group(1))>24000:
                    cost_invalid+=1
                elif (actor,task) not in cost_receipts:
                    cost_receipts.add((actor,task))
                    cost=engineering_costs[asset.group(1)]
                    cost["actor_ticks"]+=int(mcost.group(1))
                    cost["actions"]+=1
                    cost["placed"]+=int(mcost.group(2)=="true")
        if event in LABELS:
            identity=(actor,task,event)
            if identity not in effects:
                effects.add(identity);events[event]+=1;actors[event].add(actor)
    return {"status":"LOG_DIAGNOSTIC_ONLY","autonomy_pass":None,
            "raw_state_records":state,"raw_effect_records":raw_effect,
            "decision_counts":dict(decisions),"report_counts":dict(events),
            "engineering_report_counts":dict(engineering),"mine_blocked_reason_reports":dict(blocked_reasons),
            "mine_return_geometry_reports":dict(route_states),
            "mine_return_traversal_receipts":len(traversals),
            "lifecycle_report_counts":dict(lifecycle),
            "road_distinct_reported_users":{k:len(s) for k,s in road_users.items()},
            "reported_engineering_action_costs":dict(engineering_costs),
            "invalid_cost_reports":cost_invalid,
            "distinct_actors_by_report_or_decision_class":{k:len(v) for k,v in sorted(actors.items())},
            "tick_range":[min(ticks),max(ticks)] if ticks else None,
            "note":"Decision counts are not actor-time. Missing report categories are unmeasured, not zero effects. Shared-resource reports show attribution at admission, not proof of time saved. Tool receipts require raw effect/stock reconciliation. Engineering counts are reports, not unique builds. Traversal receipts are distinct reported native edge sequences, not an independent replay or current route safety guarantee. Action cost excludes upstream production; road use is not evidence of time saved."}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path)
    a=p.parse_args();print(json.dumps(audit(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
if __name__=="__main__":main()
