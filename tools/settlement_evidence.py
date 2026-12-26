"""M72 integration evidence, also usable with a manually collected debug.log.
Reports host receipts, not independent proof of a complete tree, crash safety or autonomy.
A missing opportunity is NOT_OBSERVED, not success or failure.
"""
import argparse, collections, json, pathlib, re, math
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
    workload={};assignments=collections.Counter();processes={};process_counts=collections.Counter();plans=collections.Counter();layout={};survey_sectors=collections.Counter();forest=collections.Counter();husbandry=collections.Counter();engineering=collections.Counter();engineering_cells=set();defense=collections.Counter();equipment=collections.Counter();recovery=collections.Counter();recovery_totals={};returns=collections.Counter();material=collections.Counter();ranged=collections.Counter();ranged_ids=set();expeditions=collections.Counter();mine_projects={};mine_removed={};mine_receipts=collections.Counter();districts=collections.Counter();facility_plans={};work_time={};epochs={};admission_retries=collections.Counter();releases=collections.Counter()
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
            epochs[actor]=epochs.get(actor,0)+1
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
        if event=="L2_WORKLOAD":
            group=groups.get(actor,actor)
            if (match:=re.search(r"\bgroup=(\S+)",detail)):group=match.group(1)
            if (match:=re.search(r"\blanes=\{([^}]*)\}",detail)):
                try:
                    counts={}
                    for part in match.group(1).split(","):
                        if not part.strip():continue
                        key,val=part.strip().rsplit("=",1);n=int(val)
                        if not key or n<0 or key in counts:raise ValueError("lane")
                        counts[key]=n
                    workload[group]={"tick":int(tick),"lanes":counts}
                except ValueError:invalid.append("malformed workload")
        if event=="L2_WORK_ASSIGNED":
            if (match:=re.search(r"\blane=(\S+)",detail)):assignments[match.group(1)]+=1
        if event=="L4_PROCESS_RESULT":
            match=re.search(r"\bid=(\S+) capability=(\S+) state=(\S+) confirmed=(\d+) reason=(.*)",detail)
            if match:
                ident,cap,state,qty,reason=match.groups()
                receipt=(actor,task,cap,state,int(qty),reason)
                if state not in ("OBSERVED","BLOCKED","CANCELLED","UNCONFIRMED"):
                    invalid.append("nonterminal process receipt: "+ident)
                elif ident in processes:
                    if processes[ident]!=receipt:invalid.append("conflicting process receipt: "+ident)
                else:
                    processes[ident]=receipt;process_counts[cap+":"+state]+=1
            else:invalid.append("malformed process receipt")
        if event in ("L3_PLAN_SELECTED","L3_PLAN_ADVANCED","L3_PLAN_RECHECK"):plans[event]+=1
        if event=="BASE_LAYOUT":
            fields=dict(re.findall(r"\b(connected|access|warehouse|workshop)=(\d+)",detail))
            if len(fields)==4:layout[groups.get(actor,actor)]={"tick":int(tick),**{k:int(n) for k,n in fields.items()}}
        if event=="SURVEY_RESULT":
            for key in ("map_gain","actor_sector_entries","shared_sector_delta"):
                if (match:=re.search(r"\b"+key+r"=(-?\d+)",detail)):survey_sectors[key]+=int(match.group(1))
        if event=="SEED_YIELD":
            if (qty:=re.search(r"\bquantity=(\d+)",detail)):
                seeds["sources"]+=1;seeds["units"]+=int(qty.group(1));seeds["zero_yield"]+=int(qty.group(1)=="0")
        if event=="ENGINEERING_RECHECK":engineering["recheck_reports"]+=1
        if event in ("ENGINEERING_PLANNED","ENGINEERING_TERMINAL"):
            engineering[event]+=1
            if event=="ENGINEERING_TERMINAL" and "accepted=true" in detail:engineering["accepted_reported"]+=1
        if event in ("ENGINEERING_PLACED","ENGINEERING_INVALIDATED","ENGINEERING_UNCONFIRMED"):
            ident=re.search(r"\bproject=(\S+)",detail)
            cell=re.search(r"\bsite=(.*?)(?: material=|$)",detail)
            if ident and cell:
                key=(ident.group(1),cell.group(1))
                if key not in engineering_cells:
                    engineering_cells.add(key);engineering[event]+=1
            else:invalid.append("malformed engineering cell receipt")
        if event=="RANGED_REPORT":
            fields=dict(re.findall(r"\b(combat|target|projectile|launched|state|damage|status)=(\S+)",detail))
            try:
                key=(actor,task,fields["combat"])
                amount=float(fields["damage"])
                if fields["launched"] not in ("true","false") or not math.isfinite(amount) or amount<0 or key in ranged_ids:
                    raise ValueError("invalid or duplicate ranged report")
                if fields["state"]=="DAMAGE_OBSERVED" and (fields["launched"]!="true" or fields["projectile"]=="none" or amount<=0):
                    raise ValueError("missing ranged evidence")
                ranged_ids.add(key);ranged["reports"]+=1
                if fields["launched"]=="true":ranged["launches"]+=1
                if fields["state"]=="DAMAGE_OBSERVED":ranged["confirmed_damage_events"]+=1
                else:ranged["no_confirmed_damage"]+=1
            except (ValueError,KeyError):invalid.append("invalid ranged report")
        if event=="DEFENSE_ADVICE":
            fields=dict(re.findall(r"\b(engage|slot|strong)=(true|false)",detail))
            if "engage" in fields:
                defense["advice_engage" if fields["engage"]=="true" else "advice_evade"]+=1
                if fields.get("slot")=="false":defense["capacity_limited"]+=1
        if event=="COMBAT_REPORT":
            if (result:=re.search(r"\bstatus=(\S+)\s*$",detail)):defense["reported_"+result.group(1)]+=1
        if event=="EQUIPMENT_READY":
            if (qty:=re.search(r"\bcount=(\d+)",detail)):equipment["reported_changes"]+=int(qty.group(1))
            equipment["maintenance_events"]+=1
        if event=="ANIMAL_FEED":husbandry["feed_observed"]+=1
        if event=="ANIMAL_PAIR_STARTED":husbandry["pair_started"]+=1
        if event=="ANIMAL_PAIR_READY":
            husbandry["pair_ready"]+=1
            if "same_mission_first_feed=true" in detail:husbandry["pair_both_fed_same_mission"]+=1
        if event=="ANIMAL_PAIR_ABANDONED":husbandry["pair_abandoned"]+=1
        if event=="ANIMAL_SIGHTING":
            husbandry["sighting_events"]+=1
            if "juvenile=true" in detail:husbandry["juvenile_sighting_events"]+=1
        if event in ("FOREST_STUMP","FOREST_REPLANTED"):forest[event]+=1
        if event.startswith("PLOT_") or event=="FARM_BLOCKED":farm[event]+=1
        if event.startswith("SUPPORT_"):support[event]+=1
        if event=="MATERIAL_DEMAND":material["requests"]+=1
        if event=="MATERIAL_WAIT":material["wait_reports"]+=1
        if event=="MATERIAL_DEPOSIT_OBSERVED":
            match=re.search(r"\bquantity=(\d+)\b",detail)
            if match and 0<int(match.group(1))<=16 and "receipt_only=true" in detail:
                material["deposit_receipts"]+=1;material["deposited_units"]+=int(match.group(1))
            else:invalid.append("malformed material deposit receipt")
        if event=="L2_DISTRICT":
            kind=re.search(r"\bkind=(\w+)",detail)
            if kind:districts["established_"+kind.group(1)]+=1
        if event=="L2_FACILITY_SITE_RELEASED":
            match=re.search(r"\brole=(\S+) site=(.*?) reason=",detail)
            if match:
                role,site=match.groups();key=(groups.get(actor,actor),role)
                if facility_plans.get(key)==site:
                    del facility_plans[key];districts["released_slots"]+=1
        if event=="L2_FACILITY_SITE" and "source=portfolio_plan" in detail:
            match=re.search(r"\brole=(\S+) site=(.*?) source=portfolio_plan",detail)
            if match:
                role,site=match.groups();group=groups.get(actor,actor);key=(group,role)
                if key in facility_plans and facility_plans[key]!=site:invalid.append("changed stable facility site")
                elif any(k[0]==group and k[1]!=role and p==site for k,p in facility_plans.items()):invalid.append("overlapping facility sites")
                else:facility_plans[key]=site;districts["planned_slots"]+=1
        if event=="DISTRICT_TRIP_DEPART":districts["legs_started"]+=1
        if event=="DISTRICT_TRIP_RESULT":districts["legs_arrived" if "result=ARRIVED" in detail else "legs_not_arrived"]+=1
        if event=="EXPEDITION_DEPART":expeditions["legs_started"]+=1
        if event=="EXPEDITION_RESULT":
            expeditions["arrived" if "result=ARRIVED" in detail else "not_arrived"]+=1
        if event=="EXPEDITION_RESOURCE_RECHECK":
            expeditions["resource_reobserved" if "result=observed" in detail else "resource_changed"]+=1
        if event=="L2_MINE_PLANNED":
            match=re.search(r"\bproject=(\S+)",detail)
            if match:
                mine_projects.setdefault(match.group(1),0);mine_receipts["planned"]+=1
        if event=="MINE_CELL_REMOVED":
            match=re.search(r"\bproject=(\S+).*?\bprogress=(\d+)/(\d+)\b",detail)
            if match:
                project=match.group(1);n=int(match.group(2));total=int(match.group(3))
                prior=mine_projects.get(project)
                removed=re.search(r"\bremoved=(\d+)\b",detail)
                if not 1<=n<=total:invalid.append("inconsistent mine cell sequence")
                elif removed is not None:
                    count=int(removed.group(1));last=mine_removed.get(project)
                    if last is not None and count!=last+1:invalid.append("inconsistent mine cell sequence")
                    else:
                        mine_projects[project]=n;mine_removed[project]=count;mine_receipts["observed_cell_removals"]+=1
                elif prior is not None and n!=prior+1:invalid.append("inconsistent mine cell sequence")
                else:
                    mine_projects[project]=n;mine_receipts["observed_cell_removals"]+=1
            else:invalid.append("malformed mine cell receipt")
        if event=="MINE_PROJECT_TERMINAL":mine_receipts["terminal_reports"]+=1
        if event=="RESOURCE_RETURN_BEGIN":returns["begins"]+=1
        if event=="RESOURCE_RETURN_LEG":returns["attempted_legs"]+=1
        if event=="RESOURCE_RETURN_RESULT":
            match=re.search(r"\bstatus=(ARRIVED|BLOCKED|INTERRUPTED)\b",detail)
            if match:returns[match.group(1).lower()]+=1
            else:invalid.append("malformed resource return result")
        if event=="RESOURCE_RECOVERY_BEGIN":
            match=re.search(r"\brequested=(\d+) observed_entities=(\d+) previously_recovered=(\d+) resume=(true|false)",detail)
            if match:
                requested,entities,previous=map(int,match.groups()[:3])
                if 0<requested<=16-previous and 0<entities<=32:
                    recovery["slice_begins"]+=1
                    recovery["intermediate_begins"]+=int(match.group(4)=="true")
                else:invalid.append("invalid recovery begin budget")
            else:invalid.append("malformed recovery begin")
        if event=="RESOURCE_RECOVERY_RESULT":
            match=re.search(r"\bconfirmed=(\d+) cumulative=(\d+) reason=",detail)
            if match:
                qty,total=map(int,match.groups());key=(actor,task)
                previous=recovery_totals.get(key,0)
                if 0<=qty<=total<=16 and total==previous+qty:
                    recovery_totals[key]=total;recovery["slice_results"]+=1
                    recovery["confirmed_units"]+=qty;recovery["zero_yield_slices"]+=int(qty==0)
                else:invalid.append("inconsistent recovery cumulative receipt")
            else:invalid.append("malformed recovery result")
        if event=="RESOURCE_PROCESS_CONTINUE":
            if (method:=re.search(r"\bmethod=(\w+)",detail)):support["continue_"+method.group(1)]+=1
        if event=="WORK_TIME":
            match=re.search(r"\bticks=\{([^}]*)\}",detail)
            state=re.search(r"\bstate=(\w+)",detail)
            try:
                if not match or not state:raise ValueError("missing work time")
                counts={}
                for part in match.group(1).split(","):
                    if not part.strip():continue
                    k,val=part.strip().split("=",1)
                    if k in counts or not re.fullmatch(r"[A-Z_]+",k) or int(val)<0:raise ValueError("work time value")
                    counts[k]=int(val)
                key=(actor,epochs.get(actor,0))
                prior=work_time.get(key,{})
                if any(counts.get(k,0)<n for k,n in prior.items()):raise ValueError("work time counter decreased")
                work_time[key]=counts
            except (ValueError,TypeError):invalid.append("invalid work time receipt")
        if event=="ADMISSION_RETRY":
            if (m:=re.search(r"\breason=(\w+)",detail)):admission_retries[m.group(1)]+=1
        if event=="L2_RECONCILE" and "action=release_blocked_member" in detail:
            releases["alternate_ready" if "alternate_ready=true" in detail else "other_or_unknown"]+=1
        if event=="IDLE_REASON":
            match=re.search(r"\breason=(\w+)",detail)
            idle[match.group(1) if match else detail.split(" ",3)[-1]]+=1
        if event=="BASE_SELECTED":
            if (site:=re.search(r"\bsite=(.*?) (?:source|clear_faces)=",detail)):base[groups.get(actor,actor)]=site.group(1)
        if event=="WAREHOUSE_CAPACITY":
            if (store:=re.search(r"\bstore=(\S+)",detail)):capacity[store.group(1)]+=1
        if event=="STOCK_DELTA":
            if (store:=re.search(r"\bstore=(\S+)",detail)) and (delta:=re.search(r"\bdelta=(-?\d+)",detail)):
                if int(delta.group(1))>0:stock[store.group(1)]+=int(delta.group(1))
    time_totals=collections.Counter()
    for counts in work_time.values():time_totals.update(counts)
    time_total=sum(time_totals.values())
    total=sum(decisions.values())
    finished_multi=sum(len(v)>1 and task_results.get(k)==("EFFECT_OBSERVED","ACQUIRE") for k,v in batch.items())
    return {"actors":len(actors),"decisions":dict(decisions),"reported_results":dict(results),
      "scout_decision_fraction":decisions["SCOUT"]/total if total else None,
      "survey":dict(surveys),"seed":dict(seeds),"farm":dict(farm),"base_reports":base,
      "latest_workload_by_group":workload,"assignment_events":dict(assignments),"unique_process_receipts":dict(process_counts),
      "forest_receipts":dict(forest),"husbandry_receipts":dict(husbandry),"engineering_receipts":dict(engineering),"defense_receipts":dict(defense),"equipment_receipts":dict(equipment),"plan_events":dict(plans),"latest_layout_by_group":layout,"survey_cache_events":dict(survey_sectors),
      "support":dict(support),"unmatched_placed_receipts":[{"actor":a,"pos":pos,"item":item} for (a,pos),item in sorted(placed.items())],
      "ranged_receipts":dict(ranged),"material_demand_receipts":dict(material),"district_receipts":dict(districts),"expedition_receipts":dict(expeditions),"mine_project_receipts":dict(mine_receipts),"resource_return_receipts":dict(returns),"resource_recovery_receipts":dict(recovery),"resource_steps":sum(map(len,batch.values())),"multi_step_tasks_reported_success":finished_multi,
      "capacity_reports_by_store":dict(capacity),"positive_stock_delta_by_store":dict(stock),
      "respawn_receipts":respawns,"respawn_consistent_receipts":sum(r["receipt_consistent"] for r in respawns),
       "work_time":{"status":"OBSERVED" if time_total else "NOT_OBSERVED","registration_samples":len(work_time),"actor_ticks":dict(time_totals),"total_actor_ticks":time_total,"task_occupancy_fraction":time_totals["ACTIVE_TASK"]/time_total if time_total else None},
      "admission_retries":dict(admission_retries),"blocked_releases":dict(releases),"idle_reasons":dict(idle.most_common(20)),"diagnostic_errors":invalid[:50],"diagnostic_error_count":len(invalid),
      "movement":movement(lines,actors),"autonomy_pass":None,
      "note":"Counts are host receipts in supplied log, not a controlled comparison. Unmatched support placements may be in progress or missing log segments. No respawn receipt means NOT_OBSERVED. Workloads are latest reported samples, not duration; assignment events are not concurrent membership. Map sector entries can include re-entry after eviction. No automatic release verdict."}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);a=p.parse_args()
    print(json.dumps(analyze(a.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
