#!/usr/bin/env python3
"""AR3-00: separate historical activity, measured skill effects and ordered
single-actor recovery milestones. Never declares autonomy or native causality."""
import argparse, collections, hashlib, json, pathlib, re, sys
from server_research import EVENT, experiment_gate
from playability_evidence import parse_effect, classify, window_lines, analyze_folder, PREFIX
STAGES=("log_acquired","planks_crafted","table_crafted","table_placed",
        "pickaxe_crafted","stone_acquired","furnace_crafted","furnace_placed","iron_collected")
TERMINAL={"EFFECT_OBSERVED","TASK_BLOCKED","HEAT_LOAD_EFFECT"}
def fields(text):
    return dict(re.findall(r"\b(\w+)=([^\s]+)",text))
def historical(lines):
    decisions=collections.Counter();idle=collections.Counter();events=collections.Counter()
    results=collections.Counter();accepted=collections.Counter();before=collections.Counter();after=collections.Counter()
    table_tick=None;seen=set();ticks=[];actor_set=set()
    for line in lines:
        m=EVENT.search(line)
        if not m:continue
        tick,actor,task,mission,event,detail=m.groups();tick=int(tick)
        events[event]+=1;ticks.append(tick);actor_set.add(actor);f=fields(detail)
        if event=="FACILITY_SHARED" and f.get("role")=="table" and table_tick is None:table_tick=tick
        if event=="DECISION" and (actor,task) not in seen:
            seen.add((actor,task));decisions[f.get("kind","UNKNOWN")]+=1
        if event=="IDLE_REASON":idle[f.get("reason","UNKNOWN")]+=1
        if event=="MISSION_PROGRESS":results[f.get("outcome","UNKNOWN")]+=1
        if event=="MISSION_ACCEPTED":accepted[f.get("goal","UNKNOWN")]+=1
    if table_tick is not None:
        seen.clear()
        for line in lines:
            m=EVENT.search(line)
            if m and m[5]=="DECISION" and (m[2],m[3]) not in seen:
                seen.add((m[2],m[3]))
                (before if int(m[1])<table_tick else after)[fields(m[6]).get("kind","UNKNOWN")]+=1
    return {"mode":"HISTORICAL_LABELS_ONLY","tick_range":[min(ticks),max(ticks)] if ticks else None,
        "distinct_reported_actors":len(actor_set),"decisions":dict(decisions),"idle_reason_reports":dict(idle),
        "mission_progress_labels":dict(results),"mission_acceptance_labels":dict(accepted),
        "first_reported_table_tick":table_tick,"before_table_decisions":dict(before) if table_tick is not None else None,
        "at_or_after_table_decisions":dict(after) if table_tick is not None else None,
        "recipe_grace_reports":events["RECIPE_DECISION_GRACE"],"tree_stem_reports":events["TREE_STEM_RESULT"],
        "raw_effect_records":sum(PREFIX in line for line in lines),
        "raw_state_records":sum("SKYLYN_STATE " in line for line in lines),
        "ordered_skill_chain":None,"autonomy_pass":None,
        "note":"Reports, not durations, unique failures or independently measured effects. Missing records are not zero effects."}
def stage(row):
    hits=classify(row);item=row.get("item","")
    if not isinstance(item,str):return None
    if "gathering" in hits and row["before"].get("log"):return "log_acquired"
    if "crafting" in hits:
        if item.endswith("_planks"):return "planks_crafted"
        if item=="minecraft:crafting_table":return "table_crafted"
        if item.endswith("_pickaxe"):return "pickaxe_crafted"
        if item=="minecraft:furnace":return "furnace_crafted"
    if "mining" in hits and item in ("minecraft:cobblestone","minecraft:cobbled_deepslate"):return "stone_acquired"
    if "facility_placement" in hits:
        if item=="minecraft:crafting_table":return "table_placed"
        if item=="minecraft:furnace":return "furnace_placed"
    if "smelting" in hits and item=="minecraft:iron_ingot":return "iron_collected"
    return None
def ordered_screen(lines,registered,start,end,qualified):
    registered=set(registered)
    if not qualified or len(registered)!=1 or start is None or end is None:
        return {"status":"UNMEASURED","stages":None,"ordered_prefix":None,"reason":"requires qualified single-actor window"}
    actor=next(iter(registered));selected=list(window_lines(lines,start,end))
    decisions=collections.Counter();terminal=collections.defaultdict(list);facility=set();heats=set();loaded=set()
    for line in selected:
        m=EVENT.search(line)
        if not m or m[2]!=actor:continue
        task=m[3];event=m[5];f=fields(m[6])
        if event=="DECISION":decisions[task]+=1
        if event in TERMINAL:terminal[task].append(event)
        if event=="FACILITY_SHARED":facility.add(task)
        if event=="HEAT_LOADED" and "batch" in f:loaded.add(f["batch"])
        if event=="HEAT_COLLECTED" and f.get("batch") in loaded:heats.add(task)
    rows=[];seen=set();errors=[]
    for line in selected:
        if PREFIX not in line:continue
        try:
            row=parse_effect(line)
            if row["actor"]!=actor:continue
            task=row["task"]
            if task in seen:raise ValueError("duplicate task effect")
            seen.add(task)
            if not start<=row["before"]["server_tick"]<=row["after"]["server_tick"]<=end:continue
            k=stage(row)
            if k is None:continue
            if decisions[task]!=1 or terminal[task]!=["EFFECT_OBSERVED"]:
                raise ValueError("missing or ambiguous terminal")
            if k.endswith("_placed") and task not in facility:raise ValueError("missing facility registration")
            if k=="iron_collected" and task not in heats:raise ValueError("missing heat lifecycle")
            rows.append((row["before"]["server_tick"],row["after"]["server_tick"],k,row["group"]))
        except (ValueError,KeyError,TypeError) as ex:errors.append(str(ex))
    if not seen or errors:return {"status":"UNMEASURED","stages":None,"ordered_prefix":None,"errors":errors,
        "reason":"effect records absent or inconsistent"}
    counts=collections.Counter(k for _,_,k,_ in rows)
    prefix=[];last=-1;group=None
    # This is an ordered observation sequence in one organization, not material
    # lineage, proof of initial empty inventory, or proof of tool use.
    for wanted in STAGES:
        candidates=sorted(r for r in rows if r[2]==wanted and r[0]>=last and (group is None or r[3]==group))
        if not candidates:break
        a,b,k,group=candidates[0];prefix.append({"stage":k,"end_server_tick":b});last=b
    return {"status":"OBSERVED_SEQUENCE_REVIEW_REQUIRED","stages":{k:{"observations":counts[k],
        "status":"OBSERVED" if counts[k] else "NOT_OBSERVED"} for k in STAGES},"ordered_prefix":prefix,
        "first_unobserved_ordered_stage":STAGES[len(prefix)] if len(prefix)<len(STAGES) else None,
        "autonomy_pass":None,"note":"Ordered observations only. Not proof of material lineage, initial empty inventory, usable facilities or a capability pass."}
def run_folder(folder):
    r=analyze_folder(folder);m=r["manifest"];e=r["evidence"]
    lines=(folder/"measurement.log").read_text(encoding="utf-8").splitlines()
    summary=json.loads((folder/"summary.json").read_text(encoding="utf-8"))
    g=experiment_gate(lines,m["actors"],m["profile"],m["planned_ticks"],summary["reason"],summary["exit_code"],summary["startup_observed"])
    clean=bool(e.get("runtime_qualified") and r["longitudinal"].get("qualified_for_comparison")
        and all(e.get(k)==0 for k in ("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records")))
    return {"mode":"RUN_FOLDER","version":m["version"],"runtime_qualified":clean,
        "sequence":ordered_screen(lines,g.get("registered",[]),g.get("start_server_tick"),g.get("end_server_tick"),clean),
        "autonomy_pass":None}
def main():
    p=argparse.ArgumentParser(description=__doc__)
    g=p.add_mutually_exclusive_group(required=True)
    g.add_argument("--historical-log",type=pathlib.Path);g.add_argument("--run-dir",type=pathlib.Path)
    a=p.parse_args()
    try:
        if a.historical_log:
            data=a.historical_log.read_bytes();out=historical(data.decode("utf-8",errors="replace").splitlines())
            out["sha256"]=hashlib.sha256(data).hexdigest()
        else:out=run_folder(a.run_dir)
        print(json.dumps(out,indent=2,ensure_ascii=False))
        return 0 if a.historical_log or out["sequence"]["status"]!="UNMEASURED" else 2
    except (ValueError,KeyError,TypeError,OSError) as ex:
        print("RECOVERY AUDIT BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
