"""Summarize one measured experiment without conflating observations and causation."""
import collections, json, math, statistics, re, pathlib
from server_research import VERSION, EVENT, PERF, experiment_gate
from state_evidence import summarize, delta
COST=re.compile(r"SKYLYN_COST tick=(\d+) progress_avg_ms=(\S+) observation_avg_ms=(\S+) decision_avg_ms=(\S+) snapshot_ms=(\S+)")
def describe(values):
    if not values:return None
    s=sorted(values)
    return {"n":len(s),"mean":statistics.fmean(s),"median":statistics.median(s),"p95_window":s[math.ceil(len(s)*.95)-1],"max":s[-1]}
def aggregate(rows):
    result=collections.Counter()
    for row in rows:result.update(row)
    return dict(result)
def organization_metrics(window):
    """Sampled occupancy, never continuous work time or productivity."""
    if not window or any(any("mission_lane" not in a or "task_kind" not in a for a in s["actors"]) for s in window):
        return {"status":"NOT_OBSERVED"}
    lanes=collections.Counter();tasks=collections.Counter();peaks=collections.Counter()
    members=0;reconciled=0;unreconciled=0;missing=0;unassigned=0
    for s in window:
        by_group=collections.defaultdict(collections.Counter)
        sample=collections.Counter()
        for a in s["actors"]:
            members+=1;lane=a["mission_lane"];kind=a["task_kind"]
            lanes[lane]+=1;tasks[kind]+=1;sample[lane]+=1
            if lane=="none":unassigned+=1
            else:by_group[a["group"]][lane]+=1
        for k,n in sample.items():peaks[k]=max(peaks[k],n)
        for g in s["groups"]:
            if "workload" in g:
                if dict(by_group[g["id"]])==g["workload"]:reconciled+=1
                else:unreconciled+=1
            else:missing+=1
    return {"status":"OBSERVED","actor_samples":members,"mission_lane_samples":dict(lanes),"task_kind_samples":dict(tasks),
      "peak_sampled_members_by_lane":dict(peaks),"unassigned_fraction":unassigned/members if members else None,
      "group_workload_matching_samples":reconciled,"group_workload_mismatching_samples":unreconciled,"group_workload_missing_samples":missing,
      "note":"Equal-cadence occupancy samples; assignment does not imply action or useful output. No continuous-duration claim."}

def sample_metrics(window):
    if not window:return {}
    members=collections.defaultdict(list)
    for s in window:
        for a in s["actors"]:members[a["id"]].append((s["server_tick"],a))
    details={}
    for ident,seq in members.items():
        duration=0;longest=0;current=0;dist=0;idle=0;low=0;changes=0
        for (ta,a),(tb,b) in zip(seq,seq[1:]):
            dt=tb-ta;duration+=dt
            same_dimension=a["dimension"]==b["dimension"]
            d=math.dist(a["pos"],b["pos"]) if same_dimension else None
            if d is not None:dist+=d
            unchanged=same_dimension and d<0.25 and a["task"]==b["task"] and a["plain_stock"]==b["plain_stock"] and a["equipment"]==b["equipment"]
            current=current+dt if unchanged else 0;longest=max(longest,current)
            idle+=dt if a["phase"]=="IDLE" and b["phase"]=="IDLE" else 0
            low+=dt if a["hunger"]<=7 and b["hunger"]<=7 else 0
            changes+=a["task"]!=b["task"]
        details[ident]={"sampled_path_lower_bound_blocks":dist,"longest_unchanged_endpoint_span_ticks":longest,
          "both_endpoints_idle_fraction":idle/duration if duration else None,
          "both_endpoints_low_hunger_fraction":low/duration if duration else None,"sampled_task_changes":changes,
          "min_hunger":min(a["hunger"] for _,a in seq),"min_health":min(a["health"] for _,a in seq)}
    # Personal inventory only; no conversion between item types and no equipment/furnace accounting.
    first=aggregate(a["plain_stock"] for a in window[0]["actors"]);last=aggregate(a["plain_stock"] for a in window[-1]["actors"])
    def stores(s):
        return {(g["id"],w["id"]):w for g in s["groups"] for w in g["warehouses"]}
    initial=stores(window[0]);final=stores(window[-1])
    stable=set(initial)
    for s in window:
        current=stores(s)
        stable={k for k in stable if k in current and current[k]["observed"] and current[k]["pos"]==initial[k]["pos"]}
    return {"organization":organization_metrics(window),"members":details,"personal_plain_stock_first":first,"personal_plain_stock_last":last,
      "personal_plain_stock_delta":delta(first,last),
      "stable_warehouse_count":len(stable),"stable_warehouse_plain_stock_delta":delta(aggregate(initial[k]["plain_stock"] for k in stable),aggregate(final[k]["plain_stock"] for k in stable)),
      "first_observed_warehouse_stock":aggregate(w["plain_stock"] for w in initial.values() if w["observed"]),
      "last_observed_warehouse_stock":aggregate(w["plain_stock"] for w in final.values() if w["observed"]),
      "newly_registered_warehouses":len(set(final)-set(initial)),"no_longer_registered_warehouses":len(set(initial)-set(final)),
      "note":"Endpoint samples can miss activity. Stable warehouses are a subset; personal and warehouse deltas are not production or total resource value."}
def analyze_run(folder):
    folder=pathlib.Path(folder)
    manifest=json.loads((folder/"manifest.json").read_text(encoding="utf-8"))
    if manifest.get("version")!=VERSION or manifest.get("sample_interval_ticks")!=100:raise ValueError("Unexpected version or sample cadence")
    summary=json.loads((folder/"summary.json").read_text(encoding="utf-8"))
    lines=(folder/"measurement.log").read_text(encoding="utf-8").splitlines()
    gate=experiment_gate(lines,manifest["actors"],manifest["profile"],manifest["planned_ticks"],summary["reason"],summary["exit_code"],summary["startup_observed"])
    perf=[m for l in lines if (m:=PERF.search(l))]
    state,window=summarize(lines,gate,manifest["profile"],[int(m.group(1)) for m in perf])
    start,end=gate["start_server_tick"],gate["end_server_tick"]
    in_window=lambda t:start is not None and end is not None and start<=t<=end
    selected=[m for m in perf if in_window(int(m.group(1)))]
    ticks=[int(m.group(1)) for m in selected]
    # First sample includes pre-measurement work; exclude from cost summary.
    contiguous=len(ticks)>=2 and all(b-a==manifest["sample_interval_ticks"] for a,b in zip(ticks,ticks[1:]))
    costs={};bad_cost=False
    for l in lines:
        m=COST.search(l)
        if not m:continue
        t=int(m.group(1))
        if not in_window(t):continue
        try:
            values=[float(v) for v in m.groups()[1:]]
            if t in costs or not all(math.isfinite(v) and v>=0 for v in values):raise ValueError()
            costs[t]=values
        except ValueError:bad_cost=True
    cost_ok=not bad_cost and set(costs)==set(ticks) and contiguous
    measures={}
    for i,key in [(3,"mod_avg_ms"),(4,"mod_max_ms"),(5,"move_avg_ms"),(6,"production_avg_ms"),(7,"settlement_avg_ms"),(8,"queue_depth"),(10,"post_tick_interval_ms")]:
        measures[key]=describe([float(m.group(i)) for m in selected[1:]])
    for i,key in enumerate(("progress_avg_ms","observation_avg_ms","decision_avg_ms","snapshot_ms")):
        measures[key]=describe([costs[t][i] for t in ticks[1:] if t in costs])
    events=collections.Counter();active=False;registered=set(gate["registered"])
    for l in lines:
        m=PERF.search(l)
        if m and int(m.group(1))==start:active=True;continue
        if m and int(m.group(1))==end:break
        if active and (e:=EVENT.search(l)) and e.group(2) in registered:events[e.group(5)]+=1
    registered_groups={m.group(2):g.group(1) for l in lines if (m:=EVENT.search(l)) and m.group(5)=="REGISTER" and (g:=re.search(r"\bgroup=(\S+)",m.group(6)))}
    group_ok=bool(window) and all(registered_groups.get(a["id"])==a["group"] for s in window for a in s["actors"])
    perf_ok=all(math.isfinite(float(m.group(i))) and float(m.group(i))>=0 for m in selected for i in (3,4,5,6,7,8,10))
    qualified=bool(gate["runtime_window_pass"] and state["state_coverage_pass"] and cost_ok and group_ok and perf_ok)
    return {"manifest":manifest,"qualified_for_comparison":qualified,"window_pass":gate["runtime_window_pass"],"state_coverage_pass":state["state_coverage_pass"],
      "tick_mode":manifest.get("tick_mode","unknown"),"world_clock_continuous":state.get("world_clock_continuous"),"cost_coverage_pass":cost_ok,"registration_group_match":group_ok,"performance_values_valid":perf_ok,"observed_ticks":end-start if start is not None and end is not None else None,
      "cost":measures,"reported_event_counts":dict(events),"sample_metrics":sample_metrics(window),"autonomy_pass":None,
      "note":"p95_window is across 100-tick window statistics, not per-tick p95; snapshot is per sample, not average per tick. Event counts are reported actions, not verified productivity. Sprint changes elapsed wall-clock cognition time; compare performance only within the same timing mode and fixture."}

if __name__=="__main__":
    import argparse,sys
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("run_dir",type=pathlib.Path)
    a=p.parse_args()
    try:
        result=analyze_run(a.run_dir);print(json.dumps(result,indent=2))
        sys.exit(0 if result["qualified_for_comparison"] else 2)
    except (OSError,ValueError,KeyError,TypeError) as ex:
        print("ANALYSIS NOT PASSED:",ex,file=sys.stderr);sys.exit(2)
