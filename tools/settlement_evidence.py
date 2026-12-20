"""M72 integration evidence, also usable with a manually collected debug.log.
Reports host receipts, not independent proof of a complete tree, crash safety or autonomy.
A missing opportunity is NOT_OBSERVED, not success or failure.
"""
import argparse, collections, json, pathlib, re
from server_research import EVENT
from movement_evidence import analyze as movement

SUPPORT=re.compile(r"SKYLYN_SUPPORT actor=(\S+) event=(PLACED|REMOVED) pos=(.*?) item=(\S+)")
def analyze(lines):
    lines=list(lines)
    actors=set();groups={};decisions=collections.Counter();results=collections.Counter()
    surveys=collections.Counter();seeds=collections.Counter();farm=collections.Counter()
    capacity=collections.Counter();stock=collections.Counter();base={}
    placed={};support=collections.Counter();batch={};respawns=[];invalid=[]
    task_results={};idle=collections.Counter()
    for line in lines:
        if (m:=SUPPORT.search(line)):
            actor,event,pos,item=m.groups()
            key=(actor,pos)
            support[event]+=1
            if event=="PLACED":
                if key in placed:invalid.append("duplicate support placement: "+str(key))
                placed[key]=item
            elif placed.get(key)==item:del placed[key]
            else:support["unmatched_removal"]+=1
        for prefix in ("SKYLYN_RESOURCE_STEP ","SKYLYN_RESPAWN "):
            if prefix not in line:continue
            try:
                row=json.loads(line.split(prefix,1)[1])
                actor=row["actor"]
                if prefix.startswith("SKYLYN_RESOURCE"):
                    key=(actor,row["task"]);site=tuple(row["site"]);ordinal=row["ordinal"]
                    if row["air"] is not True or len(site)!=3 or not all(type(x) is int for x in site) or type(ordinal) is not int or not 1<=ordinal<=6:raise ValueError("resource step")
                    prior=batch.setdefault(key,[])
                    if site in prior or ordinal!=len(prior)+1:raise ValueError("duplicate or missing step")
                    prior.append(site)
                else:
                    fields=("lease_restored","inventory_equal","equipment_equal","expiry_unchanged")
                    if not all(type(row[k]) is bool for k in fields):raise ValueError("respawn flags")
                    home,site=row["home"],row["site"]
                    if len(home)!=3 or len(site)!=3 or not all(type(x) is int for x in home+site):raise ValueError("respawn coordinates")
                    row["receipt_consistent"]=all(row[k] for k in fields) and max(abs(home[0]-site[0]),abs(home[2]-site[2]))<=4 and abs(home[1]-site[1])<=3
                    respawns.append(row)
            except (ValueError,KeyError,TypeError,AttributeError) as ex:invalid.append(str(ex))
        m=EVENT.search(line)
        if not m:continue
        tick,actor,task,mission,event,detail=m.groups()
        if event=="REGISTER":
            actors.add(actor)
            if (g:=re.search(r"\bgroup=(\S+)",detail)):groups[actor]=g.group(1)
        kind=re.search(r"\bkind=(\w+)",detail)
        if event=="DECISION" and kind:
            decisions[kind.group(1)]+=1
        if event in ("EFFECT_OBSERVED","TASK_BLOCKED") and kind:
            results[event+":"+kind.group(1)]+=1
            task_results[(actor,task)]=(event,kind.group(1))
        if event=="SURVEY_RESULT":
            if (gain:=re.search(r"\brelevant=(\d+)",detail)):
                surveys["gain" if int(gain.group(1))>0 else "no_gain"]+=1
                surveys["relevant_facts"]+=int(gain.group(1))
        if event=="SEED_YIELD":
            if (qty:=re.search(r"\bquantity=(\d+)",detail)):
                seeds["sources"]+=1;seeds["units"]+=int(qty.group(1));seeds["zero_yield"]+=int(qty.group(1)=="0")
        if event.startswith("PLOT_") or event=="FARM_BLOCKED":farm[event]+=1
        if event.startswith("SUPPORT_"):support[event]+=1
        if event=="RESOURCE_PROCESS_CONTINUE":
            if (method:=re.search(r"\bmethod=(\w+)",detail)):support["continue_"+method.group(1)]+=1
        if event=="IDLE_REASON":idle[detail.split(" ",3)[-1]]+=1
        if event=="BASE_SELECTED":
            if (site:=re.search(r"\bsite=(.*?) (?:source|clear_faces)=",detail)):base[groups.get(actor,actor)]=site.group(1)
        if event=="WAREHOUSE_CAPACITY":
            if (store:=re.search(r"\bstore=(\S+)",detail)):capacity[store.group(1)]+=1
        if event=="STOCK_DELTA":
            if (store:=re.search(r"\bstore=(\S+)",detail)) and (delta:=re.search(r"\bdelta=(-?\d+)",detail)):
                if int(delta.group(1))>0:stock[store.group(1)]+=int(delta.group(1))
    total=sum(decisions.values())
    finished_multi=sum(len(v)>1 and task_results.get(k)==("EFFECT_OBSERVED","ACQUIRE") for k,v in batch.items())
    return {"actors":len(actors),"decisions":dict(decisions),"reported_results":dict(results),
      "scout_decision_fraction":decisions["SCOUT"]/total if total else None,
      "survey":dict(surveys),"seed":dict(seeds),"farm":dict(farm),"base_reports":base,
      "support":dict(support),"unmatched_placed_receipts":[{"actor":a,"pos":pos,"item":item} for (a,pos),item in sorted(placed.items())],
      "resource_steps":sum(map(len,batch.values())),"multi_step_tasks_reported_success":finished_multi,
      "capacity_reports_by_store":dict(capacity),"positive_stock_delta_by_store":dict(stock),
      "respawn_receipts":respawns,"respawn_consistent_receipts":sum(r["receipt_consistent"] for r in respawns),
      "idle_reasons":dict(idle.most_common(20)),"diagnostic_errors":invalid[:50],"diagnostic_error_count":len(invalid),
      "movement":movement(lines,actors),"autonomy_pass":None,
      "note":"Counts are host receipts in supplied log, not a controlled comparison. Unmatched support placements may be in progress or missing log segments. No respawn receipt means NOT_OBSERVED. No automatic release verdict."}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
