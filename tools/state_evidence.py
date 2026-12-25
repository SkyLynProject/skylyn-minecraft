"""M70b physical-state sample checks. Samples are host observations, not independent proof."""
import collections, json, math
PREFIX="SKYLYN_STATE "
def integer(x):
    return type(x) is int and x>=0
def number(x):
    return type(x) in (int,float) and math.isfinite(x)
def stock(x):
    return isinstance(x,dict) and all(isinstance(k,str) and k and integer(v) for k,v in x.items())
def position(x):
    return isinstance(x,list) and len(x)==3 and all(number(v) for v in x)
def unique(rows,key):
    return len({r[key] for r in rows})==len(rows)
def parse(line):
    if PREFIX not in line:return None
    row=json.loads(line.split(PREFIX,1)[1])
    if not isinstance(row,dict) or row.get("schema")!=1 or not integer(row.get("server_tick")):raise ValueError("schema")
    actors=row["actors"];groups=row["groups"]
    if not isinstance(actors,list) or not isinstance(groups,list) or len(actors)>16 or len(groups)>16:raise ValueError("bounds")
    for a in actors:
        if not all(isinstance(a[k],str) and a[k] for k in ("id","group","profile","dimension","phase","task","mission")):raise ValueError("actor id")
        if not all(type(a[k]) is bool for k in ("alive","lease_live")):raise ValueError("actor status")
        if not integer(a["world_tick"]) or not integer(a["hunger"]) or a["hunger"]>20 or not integer(a["nutrition"]):raise ValueError("actor nutrition")
        if not number(a["health"]) or not number(a["max_health"]) or not 0<=a["health"]<=a["max_health"] or a["max_health"]<=0:raise ValueError("health")
        if not stock(a["plain_stock"]) or not position(a["pos"]) or not isinstance(a["equipment"],dict) or not all(isinstance(k,str) and isinstance(v,str) for k,v in a["equipment"].items()):raise ValueError("actor contents")
        for key in ("mission_goal","mission_lane","task_kind"):
            if key in a and (not isinstance(a[key],str) or not a[key]):raise ValueError(key)
        for key in ("melee_ready","shield_ready","chest_armor_ready","ranged_ready"):
            if key in a and type(a[key]) is not bool:raise ValueError(key)
        if "work_time" in a and not stock(a["work_time"]):raise ValueError("work time counters")
        if "worker_generation" in a and (not isinstance(a["worker_generation"],str) or not a["worker_generation"]):raise ValueError("worker generation")
        if "mission_lane" in a and (a["mission"]=="none")!=(a["mission_lane"]=="none"):raise ValueError("mission lane identity")
        if "task_kind" in a and (a["task"]=="none")!=(a["task_kind"]=="none"):raise ValueError("task kind identity")
    if not unique(actors,"id") or not unique(groups,"id") or {a["group"] for a in actors}!={g["id"] for g in groups}:raise ValueError("group membership")
    for g in groups:
        if not isinstance(g["id"],str) or not g["id"]:raise ValueError("group id")
        if "workload" in g and not stock(g["workload"]):raise ValueError("workload")
        if "shelter_project_present" in g:
            if type(g["shelter_project_present"]) is not bool or g["shelter_project_present"]!=("shelter" in g):raise ValueError("shelter presence")
        if "shelter" in g:
            e=g["shelter"]
            if not isinstance(e,dict) or not isinstance(e.get("id"),str) or not e["id"]:raise ValueError("shelter id")
            if not all(integer(e.get(k)) for k in ("total","placed","intact","changed","unknown")) or not 1<=e["total"]<=32 or e["placed"]>e["total"] or e["intact"]+e["changed"]+e["unknown"]!=e["placed"]:raise ValueError("shelter counts")
            if type(e.get("construction_observed")) is not bool or e["construction_observed"]!=(e["placed"]==e["total"]) or type(e.get("access_observed")) is not bool:raise ValueError("shelter status")
            if "shelter_access_known" in g and type(g["shelter_access_known"]) is not bool:raise ValueError("shelter access evidence")
        if "irrigation_sources" in g:
            sources=g["irrigation_sources"]
            if not isinstance(sources,list) or len(sources)>8:raise ValueError("irrigation sources")
            sites=set()
            for row in sources:
                if not isinstance(row,dict) or not position(row.get("pos")) or any(type(x) is not int for x in row["pos"]):raise ValueError("irrigation position")
                key=tuple(row["pos"])
                if key in sites:raise ValueError("duplicate irrigation source")
                sites.add(key)
                # Older 08h snapshots did not record loading. False is ambiguous in those snapshots.
                if "loaded" in row:
                    if type(row["loaded"]) is not bool or row["loaded"]!=("source" in row):raise ValueError("irrigation observation coverage")
                if "source" in row and type(row["source"]) is not bool:raise ValueError("irrigation observation")
        if "engineering" in g:
            e=g["engineering"]
            if not isinstance(e,dict) or not isinstance(e.get("id"),str) or not e["id"] or not stock(e.get("materials")) or type(e.get("accepted")) is not bool:raise ValueError("engineering")
            keys=("total","placed","pending","invalidated","unconfirmed")
            if not all(integer(e.get(k)) for k in keys) or not 1<=e["total"]<=32 or sum(e[k] for k in keys[1:])!=e["total"] or e["accepted"]!=(e["placed"]==e["total"]) or sum(e["materials"].values())!=e["pending"]:raise ValueError("engineering totals")
        for key,flag,fields in (("facilities","loaded",("block",)),("plots","loaded",("soil","crop")),("warehouses","observed",())):
            entries=g[key]
            if not isinstance(entries,list) or len(entries)>256:raise ValueError("site bounds")
            sites=set()
            for e in entries:
                if not position(e["pos"]) or type(e[flag]) is not bool:raise ValueError("site status")
                site=tuple(e["pos"])
                if site in sites:raise ValueError("duplicate site")
                sites.add(site)
                if e[flag] and not all(isinstance(e[k],str) and e[k] for k in fields):raise ValueError("block")
                if key=="warehouses":
                    if not isinstance(e["id"],str) or not isinstance(e["role"],str):raise ValueError("store id")
                    if e[flag] and not stock(e["plain_stock"]):raise ValueError("store stock")
                    if not e[flag] and "plain_stock" in e:raise ValueError("unknown store reported as stock")
            if key=="warehouses" and not unique(entries,"id"):raise ValueError("duplicate warehouse")
    return row

def delta(a,b):
    return {k:b.get(k,0)-a.get(k,0) for k in sorted(a.keys()|b.keys()) if b.get(k,0)!=a.get(k,0)}

def development_observations(window):
    groups=[g for sample in window for g in sample["groups"]]
    shelter_samples=[g for g in groups if "shelter_project_present" in g]
    water_samples=[g for g in groups if "irrigation_sources" in g]
    sources=[row for g in water_samples for row in g["irrigation_sources"]]
    full_shelters=[g for g in shelter_samples if g["shelter_project_present"] and g["shelter"]["construction_observed"]
        and g["shelter"]["intact"]==g["shelter"]["total"] and g.get("shelter_access_known") is True and g["shelter"]["access_observed"]]
    return {"group_samples":len(groups),
        "shelter_presence_samples":len(shelter_samples),"shelter_missing_samples":len(groups)-len(shelter_samples),
        "registered_shelter_samples":sum(g["shelter_project_present"] for g in shelter_samples) if shelter_samples else None,
        "complete_intact_access_samples":len(full_shelters) if shelter_samples else None,
        "irrigation_reported_samples":len(water_samples),"irrigation_missing_samples":len(groups)-len(water_samples),
        "registered_source_samples":len(sources) if water_samples else None,
        "source_present":sum(row.get("loaded") is True and row.get("source") is True for row in sources) if water_samples else None,
        "source_absent":sum(row.get("loaded") is True and row.get("source") is False for row in sources) if water_samples else None,
        "source_unknown":sum(row.get("loaded") is not True for row in sources) if water_samples else None,
        "note":"Repeated samples, not distinct opportunities or completed services; missing fields are null, not measured zero."}
def summarize(lines,gate,profile,perf_ticks):
    samples={};invalid=0;duplicates=0;last=-1
    for line in lines:
        try:
            s=parse(line)
            if s is None:continue
            tick=s["server_tick"]
            if tick in samples or tick<=last:duplicates+=1;continue
            samples[tick]=s;last=tick
        except (ValueError,KeyError,TypeError,OverflowError):invalid+=1
    start=gate.get("start_server_tick");end=gate.get("end_server_tick")
    window=[s for t,s in samples.items() if start is not None and end is not None and start<=t<=end]
    expected=set(gate.get("registered",[]))
    correct=bool(window) and all({a["id"] for a in s["actors"]}==expected and all(a["profile"].lower()==profile and a["alive"] and a["lease_live"] for a in s["actors"]) and len(s["groups"])==1 for s in window)
    if correct:
        correct=len({s["groups"][0]["id"] for s in window})==1
    ticks={s["server_tick"] for s in window}
    target={t for t in perf_ticks if start is not None and end is not None and start<=t<=end}
    # Native world time must advance exactly alongside the server counter.
    # /tick freeze can leave server-side hooks ticking while the world is held.
    clock_offsets={}
    clock_errors=[]
    for sample in window:
        for a in sample["actors"]:
            key=(a["id"],a["dimension"])
            offset=a["world_tick"]-sample["server_tick"]
            previous=clock_offsets.setdefault(key,offset)
            if previous!=offset:
                clock_errors.append({"actor":a["id"],"server_tick":sample["server_tick"],"world_tick":a["world_tick"],"expected_offset":previous})
    clock_ok=bool(window) and not clock_errors
    complete=bool(gate.get("runtime_window_pass")) and correct and clock_ok and not invalid and not duplicates and bool(target) and ticks==target and {start,end}<=ticks
    members={};stores={};farms={};facilities={}
    for s in window:
        for a in s["actors"]:
            seq=members.setdefault(a["id"],[]);seq.append(a)
        for g in s["groups"]:
            for e in g["warehouses"]:
                stores.setdefault((g["id"],e["id"]),[]).append(e)
            for e in g["plots"]:
                farms.setdefault((g["id"],tuple(e["pos"])),[]).append(e)
            for e in g["facilities"]:
                facilities.setdefault((g["id"],e["role"],tuple(e["pos"])),[]).append(e)
    member_summary={}
    for ident,seq in members.items():
        member_summary[ident]={"samples":len(seq),"min_health":min(a["health"] for a in seq),"min_hunger":min(a["hunger"] for a in seq),"first_nutrition":seq[0]["nutrition"],"last_nutrition":seq[-1]["nutrition"],"sampled_idle":sum(a["phase"]=="IDLE" for a in seq),"plain_stock_delta":delta(seq[0]["plain_stock"],seq[-1]["plain_stock"]) if len(seq)==len(window) else None}
    store_summary={}
    for (group,ident),seq in stores.items():
        known=[e for e in seq if e["observed"]]
        # Only compare when present and physically readable at every window sample.
        comparable=len(known)==len(window) and len({tuple(e["pos"]) for e in known})==1
        store_summary[group+":"+ident]={"observed_samples":len(known),"unknown_or_absent_samples":len(window)-len(known),"plain_stock_delta":delta(known[0]["plain_stock"],known[-1]["plain_stock"]) if comparable and known else None,"first_observed_stock":known[0]["plain_stock"] if known else None,"last_observed_stock":known[-1]["plain_stock"] if known else None}
    return {"state_coverage_pass":complete,"world_clock_continuous":clock_ok,"world_clock_mismatch_count":len(clock_errors),"world_clock_mismatches":clock_errors[:20],"development_observations":development_observations(window),"samples":len(window),"missing_ticks":sorted(target-ticks),"extra_ticks":sorted(ticks-target),"invalid_samples":invalid,"duplicate_or_reordered_samples":duplicates,"members":member_summary,"warehouses":store_summary,"plots_observed":sum(any(e["loaded"] for e in seq) for seq in farms.values()),"plots_with_observed_wheat_and_farmland":sum(any(e.get("soil")=="minecraft:farmland" and e.get("crop")=="minecraft:wheat" for e in seq) for seq in farms.values()),"facility_block_observations":{str(k):sorted({e["block"] for e in seq if e["loaded"]}) for k,seq in facilities.items()},"autonomy_pass":None,"note":"Sampled native state only; item deltas are not causal production, and incomplete or missing sites are not zero inventory."},window
