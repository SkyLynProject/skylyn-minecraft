#!/usr/bin/env python3
"""AR2-07 runtime evidence; no performance PASS without a controlled paired run."""
import argparse, json, math, pathlib, re, statistics
PERF=re.compile(r"SKYLYN_PERF tick=(\d+) actors=(\d+) mod_avg_ms=([\d.]+) mod_max_ms=([\d.]+).*?interval_ms=([\d.]+)")
METRIC=re.compile(r"SKYLYN_ADVICE_METRICS tick=(\d+) (\{.*\})")
QUERY=re.compile(r"event=L0_QUERY_RESULT .*?nodes=(\d+) candidates=(\d+) complete=(true|false) elapsed_us=(\d+)")
FIELDS=("submitted","completed","expired","cancelled","failed","rejected","explored","queueNanos","runNanos","cpuNanos","cpuSamples")
def analyze(lines):
    perf=[];metrics=[];queries=[];accepted=set();errors=[]
    for line in lines:
        m=PERF.search(line)
        if m:perf.append(tuple(map(float,m.groups())))
        m=METRIC.search(line)
        if m:
            try:
                d=json.loads(m[2])
                if any(type(d.get(k)) is not int or d[k]<0 for k in FIELDS):raise ValueError("invalid counters")
                metrics.append((int(m[1]),d))
            except (ValueError,TypeError) as e:errors.append(str(e))
        m=QUERY.search(line)
        if m:queries.append((int(m[1]),int(m[2]),m[3]=="true",int(m[4])))
        if "event=ORG_TASK_ACCEPTED " in line:
            m=re.search(r"org_task=(\S+)",line)
            if m:accepted.add(m[1])
    delta=None
    if len(metrics)>=2:
        delta={k:metrics[-1][1][k]-metrics[0][1][k] for k in FIELDS}
        if any(v<0 for v in delta.values()) or metrics[-1][0]<=metrics[0][0]:
            errors.append("counter reset or unordered windows; analyze each server run separately");delta=None
    if any(q[0]>9600 or q[3]>250000 for q in queries):errors.append("published query exceeds declared budget")
    return {"status":"OBSERVED" if perf or metrics or queries else "NOT_OBSERVED",
      "perf_windows":len(perf),"actor_counts":sorted({int(x[1]) for x in perf}),
      "tick_span":int(perf[-1][0]-perf[0][0]) if len(perf)>1 else None,
      "mean_window_mod_ms":statistics.mean(x[2] for x in perf) if perf else None,
      "max_observed_window_peak_ms":max((x[3] for x in perf),default=None),
      "mean_window_tick_interval_ms":statistics.mean(x[4] for x in perf) if perf else None,
      "advice_counter_delta":delta,"published_queries":len(queries),
      "query_max_elapsed_us":max((x[3] for x in queries),default=None),
      "partial_or_incomplete_queries":sum(not x[2] for x in queries),
      "logged_org_acceptances":len(accepted),"errors":errors,"e1_status":"UNTESTED"}
def compare(before,after,manifest):
    # Explicit same-condition declaration is necessary, never sufficient for E1.
    required=("world_sha256","seed","actor_count","policy","radius","ticks","host_version","hardware","scenario")
    if not isinstance(manifest,dict) or any(k not in manifest or manifest[k] is None for k in required):
        raise ValueError("missing controlled comparison conditions")
    if not before["perf_windows"] or not after["perf_windows"]:raise ValueError("missing performance windows")
    if before["actor_counts"]!=[manifest["actor_count"]] or after["actor_counts"]!=[manifest["actor_count"]]:
        raise ValueError("actor count differs from declared fixture")
    if before["tick_span"]!=after["tick_span"] or not before["tick_span"]:raise ValueError("unequal observed window span")
    return {"conditions_declared":manifest,
      "mod_ms_delta":after["mean_window_mod_ms"]-before["mean_window_mod_ms"],
      "logged_acceptance_delta":after["logged_org_acceptances"]-before["logged_org_acceptances"],
      "e1_status":"UNTESTED","reason":"requires independent actual effects, resource/risk comparison, repeated controlled trials and host identity"}
def load(path):return analyze(path.read_text(encoding="utf-8",errors="replace").splitlines())
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path);p.add_argument("--baseline",type=pathlib.Path);p.add_argument("--conditions",type=pathlib.Path);a=p.parse_args()
    r=load(a.log)
    if a.baseline:
        if not a.conditions:p.error("--baseline requires --conditions")
        r={"baseline":load(a.baseline),"candidate":r,"comparison":compare(load(a.baseline),r,json.loads(a.conditions.read_text(encoding="utf-8")))}
    print(json.dumps(r,indent=2))
