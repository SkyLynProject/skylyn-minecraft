#!/usr/bin/env python3
"""Read-only startup census and 16x6000 diagnostic funnel; never an acceptance pass."""
from __future__ import annotations
import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import re

PREFIX = "SKYLYN_FOOD_STARTUP_SOURCE "
KEYS = tuple([f"berry_age_{i}" for i in range(4)] + [f"wheat_age_{i}" for i in range(8)] +
             ["short_grass", "water_block", "water_source_block", "farmland", "grass_block", "dirt"])


def require(test, message):
    if not test:
        raise ValueError(message)


def inte(v):
    return type(v) is int


def xyz(v):
    return isinstance(v, list) and len(v) == 3 and all(inte(x) for x in v)


def section_cells(homes, ymin, ymax):
    """Independent geometry union. Count via per-section x/z columns and y intervals."""
    columns = defaultdict(dict)
    for hx, hy, hz in homes:
        y0, y1 = max(ymin, hy - 96), min(ymax - 1, hy + 12)
        for cx in range((hx - 24)//16, (hx + 24)//16 + 1):
            for cz in range((hz - 24)//16, (hz + 24)//16 + 1):
                for cy in range(y0//16, y1//16 + 1):
                    sec = columns[(cx, cz, cy)]
                    lo, hi = max(y0, cy*16)-cy*16, min(y1, cy*16+15)-cy*16
                    mask = ((1 << (hi-lo+1))-1) << lo
                    for x in range(max(hx-24, cx*16), min(hx+24, cx*16+15)+1):
                        for z in range(max(hz-24, cz*16), min(hz+24, cz*16+15)+1):
                            sec[(x,z)] = sec.get((x,z), 0) | mask
    return {k: sum(x.bit_count() for x in v.values()) for k,v in columns.items()}


def inside(p, homes, ymin, ymax):
    x,y,z = p
    return ymin <= y < ymax and any(abs(x-hx)<=24 and abs(z-hz)<=24 and hy-96<=y<=hy+12
                                   for hx,hy,hz in homes)


def validate_source(s, registered, group, marker):
    require(s["schema"] == 1 and s["stage"] == "POST_REGISTRATION_PRE_COMMAND_RETURN", "schema/stage")
    require(s["seed"] == 19970823 and s["dimension"] == "minecraft:overworld", "seed/dimension")
    require(s["group"] == group and s["homes"] == registered and len(registered) == 16, "registered homes/group")
    require(s["origin"] == marker["origin_xyz"] and (s["radius"],s["below"],s["above"]) == (24,96,12), "scope/origin")
    require(s["server_tick"] == int(marker["server_tick"]) and s["world_tick"] == int(marker["world_tick"]), "not same spawn command tick")
    ymin,ymax = s["min_y"],s["max_y_exclusive"]
    require((ymin,ymax)==(-64,320), "unexpected overworld build height")
    homes=list(registered.values())
    require(all(xyz(h) and ymin<=h[1]<ymax for h in homes), "home out of height")
    required=section_cells(homes,ymin,ymax)
    seen=set(); read_keys=set(); observed=Counter(); read=0; read_sections=0
    for r in s["sections"]:
        require(xyz(r["section"]), "bad section coordinate")
        k=tuple(r["section"])
        require(k in required and k not in seen, "unexpected/duplicate section")
        seen.add(k)
        require(inte(r["required_cells"]) and r["required_cells"]==required[k], "section geometry mismatch")
        require(isinstance(r["counts"],dict) and set(r["counts"])<=set(KEYS), "unknown block class")
        require(all(inte(v) and 0<=v<=required[k] for v in r["counts"].values()), "bad block counts")
        n=r["read_cells"]
        require(inte(n), "read cell type")
        require(r["status"] in ("READ","MISSING_LOADED_CHUNK"), "section read status")
        if r["status"]=="READ":
            require(n==required[k],"incomplete READ section")
            require(r["counts"].get("water_source_block",0)<=r["counts"].get("water_block",0),"source water count")
            require(sum(r["counts"].values())-r["counts"].get("water_source_block",0)<=n,"overlapping block counts")
            read_sections+=1;read_keys.add(k)
        else:
            require(n==0 and not r["counts"],"unavailable section reported data")
        read+=n; observed.update(r["counts"])
    require(seen==set(required), "section coverage rows missing")
    require(s["scope_required_cells"]==sum(required.values()) and s["scope_read_cells"]==read
            and s["scope_required_sections"]==len(required) and s["scope_read_sections"]==read_sections, "coverage totals")
    complete=read==sum(required.values())
    require(s["coverage_complete"] is complete,"coverage claim mismatch")
    counts={k:observed[k] for k in KEYS}
    require(s["observed_block_counts"]==counts,"observed count reconciliation")
    require(s["exact_block_counts"]==(counts if complete else None),"exact counts with incomplete scope")
    mature=counts["berry_age_2"]+counts["berry_age_3"]
    require(s["mature_berry_observed"]==mature and s["mature_berry_exact"]==(mature if complete else None),"berry total")
    def read_site(p):
        return xyz(p) and inside(p,homes,ymin,ymax) and (p[0]//16,p[2]//16,p[1]//16) in read_keys
    for key,sites in s["block_samples"].items():
        require(key in counts and len(sites)<=min(12,counts[key]),"bad sample key/count")
        require(len({tuple(p) for p in sites})==len(sites) and all(read_site(p) for p in sites),"sample outside scope/duplicate")
    clear,wet=s["contained_clear_soil_observed"],s["contained_clear_wet_soil_observed"]
    require(inte(clear) and inte(wet) and 0<=wet<=clear<=counts["grass_block"]+counts["dirt"],"farm geometry counts")
    require(s["contained_clear_wet_soil_exact"]==(wet if complete else None),"farm exact with incomplete scope")
    wet_sites=s["wet_crop_site_samples"]
    require(len(wet_sites)<=min(wet,12) and len({tuple(p) for p in wet_sites})==len(wet_sites)
            and all(read_site(p) for p in wet_sites),"wet site samples")
    require(set(s["held"])==set(registered) and s["shared_food"] is None,"held roster/shared unknown")
    for h in s["held"].values():
        require(all(inte(h[k]) and h[k]>=0 for k in ("wheat_seeds","vanilla_hoes","nutrition_units")),"bad held amount")
        require(isinstance(h["edible_items"],dict) and all(inte(n) and n>0 for n in h["edible_items"].values()),"bad held items")
    for key,num,exact in (("food_or_seed_drops","observed_food_or_seed_drop_count","food_or_seed_drop_exact_count"),
                          ("animals","observed_animal_count","animal_exact_count")):
        rows=s[key]
        require(inte(s[num]) and s[num]>=0 and len(rows)==min(s[num],256) and s[exact] is None,"entity coverage claim")
        require(len({r["uuid"] for r in rows})==len(rows) and all(read_site(r["site"]) for r in rows),"entity identity/site")
    for r in s["food_or_seed_drops"]:
        require(inte(r["quantity"]) and r["quantity"]>0 and inte(r["nutrition_per_unit"]) and r["nutrition_per_unit"]>=0
                and type(r["seed"]) is bool and type(r["pickup_delay"]) is bool and (r["nutrition_per_unit"]>0 or r["seed"]),"bad drop record")
    require(s["entity_rows_truncated"] is (s["observed_food_or_seed_drop_count"]>256 or s["observed_animal_count"]>256),"entity cap")
    return ("COMPLETE_LOADED_SCOPE_STARTUP" if complete else "PARTIAL_LOADED_SCOPE_STARTUP")


def audit(run,c, *, expected_ticks=6000):
    # Imports intentionally here: pure geometry/coverage tests do not need host tooling.
    from server_research import EVENT
    from s01_field_review import fields
    from state_evidence import parse as parse_state
    m=c["measurement"];start,end=m["server_start"],m["server_end"];lo,hi=m["baseline_line"],m["final_perf_line"]
    require(run["sha256"]==c["sha256"] and c["evidence_error_count"]==0 and m["world_clock_mismatch_count"]==0,"unqualified field review")
    require(run["marker"]==c["marker"] and run["marker"]["snapshot"]=="true" and run["marker"]["radius"]=="24","marker mismatch")
    require(type(expected_ticks) is int and expected_ticks in (6000,24000),"unsupported census window")
    require(end-start==expected_ticks and m["world_end_expected"]-m["world_start"]==expected_ticks and run["server_start"]==start and
            run["world_start"]==m["world_start"] and run["baseline_line"]==lo and run["perf_boundaries"].get(end)==hi,"wrong declared window")
    samples=expected_ticks//100+1
    require(run["timing_mode"]=="sprint" and c["state_samples"]==samples and c["perf_samples"]==samples,"wrong diagnostic samples")
    require(c["death_free"],"population not death-free")
    homes={}; events=Counter(); prefix_events=Counter(); examples=defaultdict(list); snapshots=set(); source=None; food_decisions=[]
    lastreg=0; marker_line=0; censusline=0
    for n,line in enumerate(run["lines"],1):
        if n>hi and "SKYLYN_STATE " not in line:continue
        if "SKYLYN_FIELD_START " in line:marker_line=n
        if "SKYLYN_FOOD_STARTUP_ERROR " in line:raise ValueError(f"host startup trace failed: line {n}")
        if PREFIX in line:
            require(source is None and marker_line<lastreg<n<lo,"duplicate/late/early startup census")
            source=json.loads(line.split(PREFIX,1)[1]);censusline=n
        if "SKYLYN_STATE " in line:
            s=parse_state(line);t=s["server_tick"]
            if start<=t<=end:
                require(t not in snapshots and {a["id"] for a in s["actors"]}==run["ids"] and len(s["actors"])==16
                        and all(a["alive"] and a["lease_live"] and a["world_tick"]==m["world_start"]+t-start for a in s["actors"]), "snapshot roster/clock")
                snapshots.add(t)
        if n>hi:continue
        h=EVENT.search(line)
        if not h or h.group(2) not in run["ids"]:continue
        t,actor,task,mission,event,detail=h.groups();f=fields(detail)
        if event=="REGISTER" and n<lo:
            pos=re.match(r"(-?\d+),\s*(-?\d+),\s*(-?\d+)\s+",detail)
            require(pos and actor not in homes and f["group"]==run["group"] and "zone=24x(+12/-96)" in detail,"registration identity")
            require(int(t)==int(run["marker"]["world_tick"]),"registration outside spawn tick")
            homes[actor]=list(map(int,pos.groups()));lastreg=n
        if event=="DECISION" and marker_line and n<lo:food_decisions.append(n)
        if source is None or not source["world_tick"]<=int(t)<=m["world_end_expected"]:continue
        key=None
        if event in ("DECISION","TASK_BLOCKED","EFFECT_OBSERVED"):key=event+":"+f.get("kind","unparsed")
        elif event=="SURVEY_RESOURCE_DISCOVERY":key=event+":"+f.get("topic","unparsed")
        elif event in ("SURVEY_RESULT","TRAVEL_PURPOSE"):key=event+":"+f.get("focus","unparsed")
        elif event=="EXPEDITION_RESOURCE_RECHECK":key=event+":"+f.get("kind","unparsed")+":"+f.get("result","unparsed")
        elif event=="OPPORTUNITY_OBSERVED":key=event+":"+f.get("role","unparsed")
        elif event in ("SHARED_RESOURCE_ADMITTED","RESOURCE_SOURCE_ADOPTED"):key=event+":"+f.get("item","unparsed")
        elif event.startswith("FARM_") or event=="SEED_YIELD":key=event
        if key:
            target=events if lo<n<=hi else prefix_events
            target[key]+=1
            if len(examples[key])<5:examples[key].append({"line":n,"world_tick":int(t),"actor":actor,"task":task,"detail":detail,
                "phase":"MEASURED" if lo<n<=hi else "PREBASELINE"})
    require(source is not None and set(homes)==run["ids"],"startup census/registration missing")
    require(lastreg<censusline and not any(n<censusline for n in food_decisions),"startup capture after actor decision")
    require(snapshots==set(range(start,end+1,100)),"missing sample boundary")
    coverage=validate_source(source,homes,run["group"],run["marker"])
    return {"schema":1,"mode":"INTERNAL_STARTUP_DIAGNOSTIC_NOT_ACCEPTANCE","status":"MEASURED",
            "source_sha256":run["sha256"],"coverage_error_count":0,"coverage_errors":[],
            "window":[start,end],"snapshot_line":censusline,"startup_coverage":coverage,"startup":source,
            "event_counts":dict(events),"prebaseline_event_counts":dict(prefix_events),"examples":dict(examples),
            "native_effect_class_counts":c["native_effect_class_counts"],
            "confirmed_eat_hunger_gain":c["survival"]["confirmed_eat_hunger_gain"],
            "final_vitals":c["survival"]["last_by_actor"],"zero_hunger_samples":c["survival"]["zero_hunger_samples"],
            "autonomy_pass":None,"gate2_pass":None,"s01_acceptance":None,
            "limitations":["Geometric lease-box census, not visibility, valid land, reach, legal offers or actual loot.",
                "No claim of exact entity counts, shared food, or food outside the scope.",
                "Contained wet soil geometry does not prove usable plots or mature crops.",
                "Animals are husbandry observations, not edible inventory or proof of hunting capability.",
                "Food decisions are not all generated offers; absent decisions cannot prove no offer.",
                "This census window cannot validate long-run food sufficiency; maturity requires separate native evidence."]}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--log",type=Path,required=True)
    p.add_argument("--field-review",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--ticks",type=int,choices=(6000,24000),default=6000)
    a=p.parse_args()
    try:
        from s01_field_review import load
        result=audit(load(a.log),json.loads(a.field_review.read_text(encoding="utf-8"))["candidate"],expected_ticks=a.ticks)
    except (OSError,ValueError,KeyError,TypeError,OverflowError,ImportError) as exc:
        result={"status":"COVERAGE_ERROR","coverage_error_count":1,"coverage_errors":[str(exc)]}
    try:
        with a.output.open("x",encoding="utf-8") as f:json.dump(result,f,indent=2,ensure_ascii=False);f.write("\n")
    except OSError as exc:
        print(exc);return 2
    print(json.dumps({k:result[k] for k in ("status","coverage_error_count","coverage_errors")}|(
        {"startup_coverage":result["startup_coverage"],"mature_berry_observed":result["startup"]["mature_berry_observed"],
         "mature_berry_exact":result["startup"]["mature_berry_exact"],"native_effect_class_counts":result["native_effect_class_counts"],
         "confirmed_eat_hunger_gain":result["confirmed_eat_hunger_gain"]} if result["status"]=="MEASURED" else {}),ensure_ascii=False))
    return 0 if result["status"]=="MEASURED" else 2


if __name__=="__main__":
    raise SystemExit(main())
