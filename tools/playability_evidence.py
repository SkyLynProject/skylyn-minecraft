"""M71e evidence screen over actual task-boundary observations and a qualified runtime window.
OBSERVED means a matching host observation, not an independent causal proof or an acceptance pass.
"""
import argparse, collections, json, math, pathlib, re, sys
from server_research import EVENT, PERF, experiment_gate, VERSION
from state_evidence import summarize, stock, position, integer, number
from longitudinal import analyze_run
from movement_evidence import analyze as movement
from perception_evidence import analyze as perception_evidence
from settlement_evidence import analyze as settlement_evidence
PREFIX="SKYLYN_EFFECT "
KINDS=("movement","gathering","mining","tilling","planting","renewal","crafting","smelting","combat_damage","combat_defeat","storage_deposit","resume","replanting","animal_feed","road_placement","facility_placement","ranged_launch","ranged_damage","shelter_placement","light_placement","water_pickup","water_placement","seed_gather","crop_harvest","food_acquire","nutrition")
def parse_effect(line):
    row=json.loads(line.split(PREFIX,1)[1])
    if not isinstance(row,dict) or row.get("schema")!=1:raise ValueError("effect schema")
    for key in ("actor","group","task","kind","outcome"):
        if not isinstance(row.get(key),str) or not row[key]:raise ValueError(key)
    if type(row.get("reported_ok")) is not bool:raise ValueError("reported_ok")
    for key in ("before","after"):
        b=row[key]
        if not isinstance(b,dict) or not integer(b.get("server_tick")) or not integer(b.get("world_tick")) or not stock(b.get("stock")) or not position(b.get("pos")):raise ValueError("boundary")
        if "site" in b:
            if not position(b["site"]) or any(type(x) is not int for x in b["site"]):raise ValueError("site")
            if not isinstance(b.get("block"),str) or any(type(b.get(k)) is not bool for k in ("log","mineral")):raise ValueError("block")
        if "mature" in b and type(b["mature"]) is not bool:raise ValueError("mature")
        if "hunger" in b and (not integer(b["hunger"]) or b["hunger"]>20):raise ValueError("hunger")
        if "health" in b and (not number(b["health"]) or b["health"]<0):raise ValueError("health")
        if "berry_age" in b and (not integer(b["berry_age"]) or b["berry_age"]>3):raise ValueError("berry_age")
        for flag in ("animal_in_love","animal_juvenile"):
            if flag in b and type(b[flag]) is not bool:raise ValueError(flag)
        if "enemy" in b and (not isinstance(b["enemy"],str) or type(b.get("enemy_alive")) is not bool or not number(b.get("enemy_health")) or b["enemy_health"]<0):raise ValueError("enemy")
    if row["after"]["server_tick"]<row["before"]["server_tick"] or row["after"]["world_tick"]<row["before"]["world_tick"]:raise ValueError("time order")
    return row
def classify(row):
    b,a=row["before"],row["after"];kind=row["kind"];out=row["outcome"];item=row.get("item")
    diff={k:a["stock"].get(k,0)-b["stock"].get(k,0) for k in a["stock"].keys()|b["stock"].keys()}
    gain=diff.get(item,0)
    same_site="site" in b and b["site"]==a.get("site")
    hits=[]
    if kind=="DEFEND" and b.get("enemy") and b["enemy"]==a.get("enemy") and b.get("enemy_alive") is True:
        if a["enemy_health"]<b["enemy_health"]:hits.append("combat_damage")
        if out=="COMBAT_TARGET_DEFEATED" and a["enemy_alive"] is False and a["enemy_health"]<b["enemy_health"]:hits.append("combat_defeat")
    if not row["reported_ok"]:return hits
    if kind=="ACQUIRE" and same_site and a.get("block")=="minecraft:air" and gain>0:
        if b.get("log"):hits.append("gathering")
        if b.get("mineral"):hits.append("mining")
    if kind=="TILL" and same_site and out=="SOIL_TILLED" and b.get("soil") in ("minecraft:dirt","minecraft:grass_block") and a.get("soil")=="minecraft:farmland":hits.append("tilling")
    if kind=="PLANT" and same_site and out=="CROP_PLANTED" and b.get("block")=="minecraft:air" and a.get("block")=="minecraft:wheat" and a.get("soil")=="minecraft:farmland" and diff.get("minecraft:wheat_seeds",0)<0:hits.append("planting")
    if kind=="HARVEST" and same_site and out=="RENEWAL_OBSERVED" and b.get("block")==a.get("block")=="minecraft:wheat" and b.get("mature") is True and a.get("mature") is False and a.get("soil")=="minecraft:farmland" and diff.get("minecraft:wheat",0)>0:hits.append("renewal")
    # Actual source effects, not recipe names or mission assignments.
    if kind=="SEED_GATHER" and same_site and b.get("block")=="minecraft:short_grass" and a.get("block")=="minecraft:air" and diff.get("minecraft:wheat_seeds",0)>0 and out.startswith("SEED_OBSERVED"):hits.append("seed_gather")
    if kind=="HARVEST" and same_site and b.get("block")=="minecraft:wheat" and b.get("mature") is True and a.get("soil")=="minecraft:farmland" and diff.get("minecraft:wheat",0)>0 and (out=="RENEWAL_OBSERVED" and a.get("mature") is False or out=="HARVEST_OBSERVED_NEEDS_SEED" and a.get("block")=="minecraft:air"):hits.append("crop_harvest")
    if kind=="ACQUIRE_FOOD" and same_site and out=="RENEWAL_OBSERVED" and b.get("block")==a.get("block")=="minecraft:sweet_berry_bush" and b.get("berry_age",-1)>=2 and a.get("berry_age")==1 and diff.get("minecraft:sweet_berries",0)>0:hits.append("food_acquire")
    if kind=="EAT" and out=="NUTRITION_OBSERVED" and isinstance(item,str) and gain==-1 and integer(b.get("hunger")) and integer(a.get("hunger")) and 0<=b["hunger"]<a["hunger"]<=20:hits.append("nutrition")
    if kind=="PRODUCE" and out=="NATIVE_CRAFT_OBSERVED" and gain>0 and any(v<0 for v in diff.values()):hits.append("crafting")
    if kind=="PRODUCE" and out=="HEAT_COLLECTED" and gain>0:hits.append("smelting")
    if kind=="REPLANT" and out=="SAPLING_PLANTED" and same_site and b.get("block")=="minecraft:air" and item and item.endswith("_sapling") and a.get("block")==item and gain==-1:hits.append("replanting")
    if kind=="ROAD" and out=="PLACED" and same_site and b.get("block") in ("minecraft:dirt","minecraft:grass_block") and item=="minecraft:cobblestone" and a.get("block")==item and gain==-1:hits.append("road_placement")
    if kind=="ROAD" and out=="PLACED" and same_site and b.get("block")=="minecraft:air" and a.get("block")==item and isinstance(item,str) and (item=="minecraft:cobblestone" or item in ("minecraft:oak_planks","minecraft:spruce_planks","minecraft:birch_planks","minecraft:jungle_planks","minecraft:acacia_planks","minecraft:dark_oak_planks","minecraft:mangrove_planks","minecraft:cherry_planks")) and gain==-1:hits.append("shelter_placement")
    if kind=="LIGHT" and out=="PLACED" and same_site and b.get("block")=="minecraft:air" and a.get("block")==item=="minecraft:torch" and gain==-1:hits.append("light_placement")
    if kind=="ROAD" and out=="IRRIGATION_FILLED" and same_site and b.get("block")=="minecraft:water" and a.get("block")=="minecraft:air" and diff.get("minecraft:bucket")==-1 and diff.get("minecraft:water_bucket")==1:hits.append("water_pickup")
    if kind=="ROAD" and out=="IRRIGATION_PLACED" and same_site and b.get("block")=="minecraft:air" and a.get("block")=="minecraft:water" and diff.get("minecraft:water_bucket")==-1 and diff.get("minecraft:bucket")==1:hits.append("water_placement")
    if kind=="FACILITY" and out=="PLACED" and same_site and b.get("block")=="minecraft:air" and item in ("minecraft:chest","minecraft:crafting_table","minecraft:furnace") and a.get("block")==item and gain==-1:hits.append("facility_placement")
    if kind=="FEED_ANIMAL" and out=="ANIMAL_FEED_OBSERVED" and b.get("enemy") and b["enemy"]==a.get("enemy") and b.get("enemy_alive") is True and a.get("enemy_alive") is True and b.get("animal_juvenile") is False and a.get("animal_juvenile") is False and b.get("animal_in_love") is False and a.get("animal_in_love") is True and gain==-1:hits.append("animal_feed")
    # Inventory decrease alone is insufficient for storage: correlate with actual warehouse receipt below.
    return hits
def window_lines(lines,start,end):
    active=False
    for line in lines:
        m=PERF.search(line)
        if m and int(m.group(1))==start:active=True;continue
        if m and int(m.group(1))==end:break
        if active:yield line
def screen(lines,gate,profile,qualified=False):
    start,end=gate.get("start_server_tick"),gate.get("end_server_tick")
    registered=set(gate.get("registered",[]))
    support=collections.Counter()
    counts=collections.Counter();examples={};invalid=0;duplicates=0;seen=set();blocked=collections.Counter();uncertain=[];farm=collections.defaultdict(set)
    groups={}
    for line in lines:
        if (m:=EVENT.search(line)) and m.group(5)=="REGISTER":
            g=re.search(r"\bgroup=(\S+)",m.group(6))
            if g:groups[m.group(2)]=g.group(1)
    selected=list(window_lines(lines,start,end)) if start is not None and end is not None else []
    events={};decisions=set();interruptions=set();replans={};resumed=set();deposits=set();heat_loaded=set();heat_collected=set();combat_reports={};ranged_reports={};projectiles=set();matched=set();extra_receipts=collections.defaultdict(set)
    for line in selected:
        sp=re.search(r"SKYLYN_SUPPORT actor=(\S+) event=(PLACED|REMOVED) ",line)
        if sp and sp.group(1) in registered:support[sp.group(2)]+=1
        if "SKYLYN_EFFECT_ERROR" in line:invalid+=1
        m=EVENT.search(line)
        if not m or m.group(2) not in registered:continue
        tick,actor,task,mission,event,detail=m.groups()
        if event.startswith("SUPPORT_"):support[event]+=1
        if event=="DECISION":decisions.add((actor,task))
        if event in ("EFFECT_OBSERVED","TASK_BLOCKED","HEAT_LOAD_EFFECT"):
            events.setdefault((actor,task),[]).append((event,detail))
        if event in ("FOREST_REPLANTED","ANIMAL_FEED","ENGINEERING_PLACED","FACILITY_SHARED","SHELTER_BLOCK_OBSERVED","LIGHTING_BLOCK_OBSERVED","IRRIGATION_FILLED","IRRIGATION_PLACED"):extra_receipts[(actor,task)].add(event)
        if event=="RANGED_REPORT":
            fields=dict(re.findall(r"\b(combat|target|projectile|launched|state|damage|status)=(\S+)",detail))
            try:
                key=(actor,task);amount=float(fields["damage"])
                if key in ranged_reports or fields["launched"] not in ("true","false") or not math.isfinite(amount) or amount<0:
                    raise ValueError("ranged receipt")
                if fields["launched"]=="true":
                    if fields["projectile"]=="none" or fields["projectile"] in projectiles:raise ValueError("projectile identity")
                    projectiles.add(fields["projectile"])
                if (fields["state"]=="DAMAGE_OBSERVED")!=(amount>0) or amount>0 and fields["launched"]!="true":
                    raise ValueError("damage receipt")
                ranged_reports[key]=fields
            except (ValueError,KeyError):invalid+=1
        if event=="COMBAT_REPORT":
            target=re.search(r"\btarget=([0-9a-f-]+)",detail)
            damage=re.search(r"\bdamageDealt=([0-9.]+)",detail)
            hits=re.search(r"\bobservedHits=(\d+)",detail)
            if target and damage and hits and float(damage.group(1))>0 and int(hits.group(1))>0:combat_reports[(actor,task)]=target.group(1)
        if event=="TASK_BLOCKED":
            detail2=detail.split(" kind=",1)[0]
            # pos text precedes outcome, preserve entire diagnostic for manual review
            blocked[detail2.split()[-1] if detail2.split() else detail2]+=1
        if event=="STOCK_DELTA":
            d=re.search(r"\bdelta=(\d+)\b",detail)
            if d and int(d.group(1))>0:deposits.add((actor,task))
        if event in ("MISSION_INTERRUPTED","MISSION_REPLANNED"):
            m2=re.search(r"\bid=(\S+)",detail)
            if m2:
                key=(actor,m2.group(1))
                if event=="MISSION_INTERRUPTED":interruptions.add(key)
                elif key in interruptions:
                    new_task=re.search(r"\bnew_task=(\S+)",detail)
                    if new_task:replans[(actor,new_task.group(1))]=key
        if event in ("HEAT_LOADED","HEAT_COLLECTED"):
            batch=re.search(r"\bbatch=(\S+)",detail)
            if batch:
                key=(actor,batch.group(1))
                if event=="HEAT_LOADED":heat_loaded.add(key)
                elif key in heat_loaded:heat_collected.add((actor,task))
    for line in selected:
        if PREFIX not in line:continue
        try:
            row=parse_effect(line)
            a,b=row["after"],row["before"]
            if start is None or end is None or not start<=b["server_tick"]<=a["server_tick"]<=end:continue
            key=(row["actor"],row["task"])
            if row["actor"] not in registered or row["group"]!=groups.get(row["actor"]):raise ValueError("identity")
            if key in seen:duplicates+=1;continue
            seen.add(key)
            if key not in events:continue # boundary at edge of sampled interval is not comparable
            matching=[e for e,d in events[key] if row["outcome"]+" kind="+row["kind"] in d]
            if not matching:raise ValueError("terminal mismatch")
            expected="HEAT_LOAD_EFFECT" if row["outcome"]=="HEAT_LOADED_PENDING_OUTPUT" else "EFFECT_OBSERVED" if row["reported_ok"] else "TASK_BLOCKED"
            if expected not in matching:raise ValueError("terminal status mismatch")
            matched.add(key)
            out=row["outcome"]
            if "UNKNOWN" in out or "UNCONFIRMED" in out or out.startswith("EXCEPTION_"):uncertain.append({"actor":row["actor"],"task":row["task"],"outcome":out})
            hits=classify(row)
            if combat_reports.get(key)!=b.get("enemy") or key not in combat_reports:
                hits=[hit for hit in hits if hit not in ("combat_damage","combat_defeat")]
            if row["kind"]=="DEFEND" and out.startswith("COMBAT_RANGED_") and key not in ranged_reports:
                hits=[h for h in hits if h not in ("combat_damage","combat_defeat")]
                invalid+=1
            if row["kind"]=="DEFEND" and key in ranged_reports:
                receipt=ranged_reports[key]
                debit=b["stock"].get("minecraft:arrow",0)-a["stock"].get("minecraft:arrow",0)
                # The launch receipt may survive cancellation. Only matching physical
                # task observations can contribute to the qualified ability screen.
                launch=receipt["launched"]=="true" and debit==1 and b.get("enemy")==a.get("enemy")==receipt["target"]
                if launch:hits.append("ranged_launch")
                if launch and receipt["state"]=="DAMAGE_OBSERVED" and b.get("enemy_alive") is True and a["enemy_health"]<b["enemy_health"]:
                    hits.append("ranged_damage")
                else:hits=[h for h in hits if h not in ("combat_damage","combat_defeat")]
            if "smelting" in hits and key not in heat_collected:hits.remove("smelting")
            required={"replanting":"FOREST_REPLANTED","animal_feed":"ANIMAL_FEED","road_placement":"ENGINEERING_PLACED","facility_placement":"FACILITY_SHARED","shelter_placement":"SHELTER_BLOCK_OBSERVED","light_placement":"LIGHTING_BLOCK_OBSERVED","water_pickup":"IRRIGATION_FILLED","water_placement":"IRRIGATION_PLACED"}
            hits=[h for h in hits if h not in required or required[h] in extra_receipts[key]]
            if row["kind"]=="HAUL" and row["reported_ok"] and key in deposits and b["stock"].get(row.get("item"),0)>a["stock"].get(row.get("item"),0):hits.append("storage_deposit")
            if hits and row["reported_ok"] and replans.get(key)==(row["actor"],row.get("mission")):resumed.add(replans[key])
            for hit in hits:
                counts[hit]+=1;examples.setdefault(hit,{"actor":row["actor"],"task":row["task"],"site":b.get("site"),"outcome":out})
                if hit in ("tilling","planting","renewal"):farm[(row["group"],tuple(b["site"]))].add(hit)
        except (ValueError,KeyError,TypeError,AttributeError,OverflowError):invalid+=1
    mv=movement(selected,registered)
    for l in selected:
        m=re.search(r"SKYLYN_MOVE actor=(\S+) target=.*? result=ARRIVED .*?drive_ticks=(\d+) wait_ticks=\d+ distance=([0-9.]+)",l)
        if m and m.group(1) in registered and int(m.group(2))>0 and float(m.group(3))>0:counts["movement"]+=1
    counts["resume"]=len(resumed)
    missing=len((decisions&events.keys())-matched)
    repeated_terminals=sum(len(v)>1 for k,v in events.items() if k in decisions)
    complete_farm=sum({"tilling","planting","renewal"}<=v for v in farm.values())
    report={"runtime_qualified":bool(qualified),"boundary_records":len(seen),"invalid_records":invalid,"duplicate_records":duplicates,
      "missing_task_boundaries":missing,"repeated_terminal_records":repeated_terminals,
      "reported_replans":len(replans),"support_event_counts":dict(support),"uncertain_effects":uncertain,"movement":mv,"counts":dict(counts),"examples":examples,
      "same_plot_full_cycle_observed":complete_farm,
      "abilities":{k:("OBSERVED" if counts[k] else "NOT_OBSERVED") if qualified and not invalid and not duplicates and not missing and not repeated_terminals else "INCOMPLETE" for k in KINDS},
      "repeated_noop_review":any(r["count"]>=8 for r in mv["repeated_noop_targets"]),
      "blocked_outcomes":dict(blocked.most_common(20)),"autonomy_pass":None,
      "note":"Task-boundary host observations and matching action receipts, not independent causation. Missing opportunities are not failures. No overall playability verdict."}
    return report
def analyze_folder(folder):
    folder=pathlib.Path(folder)
    longitudinal=analyze_run(folder);m=longitudinal["manifest"]
    summary=json.loads((folder/"summary.json").read_text(encoding="utf-8"))
    lines=(folder/"measurement.log").read_text(encoding="utf-8").splitlines()
    gate=experiment_gate(lines,m["actors"],m["profile"],m["planned_ticks"],summary["reason"],summary["exit_code"],summary["startup_observed"])
    return {"version":VERSION,"actors":m["actors"],"manifest":m,"longitudinal":longitudinal,"evidence":screen(lines,gate,m["profile"],longitudinal["qualified_for_comparison"]),
            "settlement_evidence":settlement_evidence(lines),
            "perception_evidence":perception_evidence(window_lines(lines,gate["start_server_tick"],gate["end_server_tick"]),gate["registered"]) if gate["start_server_tick"] is not None and gate["end_server_tick"] is not None else perception_evidence([],gate["registered"])}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("run_dir",type=pathlib.Path);a=p.parse_args()
    try:
        result=analyze_folder(a.run_dir);print(json.dumps(result,indent=2))
        sys.exit(0 if result["evidence"]["runtime_qualified"] and not result["evidence"]["invalid_records"] and not result["evidence"]["duplicate_records"] and not result["evidence"]["missing_task_boundaries"] and not result["evidence"]["repeated_terminal_records"] else 2)
    except (OSError,ValueError,KeyError,TypeError) as ex:print("EVIDENCE INCOMPLETE:",ex,file=sys.stderr);sys.exit(2)
