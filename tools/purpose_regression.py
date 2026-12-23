#!/usr/bin/env python3
"""Compare qualified playability reports; historical raw logs stay diagnostic.
Never infer productivity from movement, aggregate unlike effects, or certify autonomy.
"""
import argparse, collections, hashlib, json, math, pathlib, re, statistics, sys
from server_research import EVENT, PERF
from playability_evidence import KINDS

MATCH_FIELDS=("actors","profile","planned_ticks","origin","sample_interval_ticks",
              "native_args_sha256","jvm_args_sha256","server_properties_sha256",
              "world_settings","platform","machine","cpu_count","java")
INTEGRITY=("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records")

def historical(lines):
    decisions=collections.Counter();missions=collections.Counter()
    directed=collections.Counter();ticks=[];seen=set();duplicates=0
    for line in lines:
        e=EVENT.search(line)
        if not e:continue
        tick,actor,task,mission,event,detail=e.groups()
        ticks.append(int(tick))
        if event=="DECISION":
            key=(actor,task)
            if key in seen:duplicates+=1;continue
            seen.add(key)
            kind=re.search(r"\bkind=(\S+)",detail)
            if kind:
                decisions[kind[1]]+=1
                if kind[1]=="SCOUT":
                    target=re.search(r"\btarget=(\S+)",detail)
                    value=target[1] if target else ""
                    group="resource" if value.startswith("resource-trip:") else "district" if value.startswith("district-trip:") else "base" if value.startswith("base-return:") else "other"
                    directed[group]+=1
        elif event=="MISSION_ACCEPTED":
            goal=re.search(r"\bgoal=(\S+)",detail)
            if goal:missions[goal[1]]+=1
    n=sum(decisions.values())
    return {"scope":"historical_log_only","qualified_for_pair":False,
        "tick_span":[min(ticks),max(ticks)] if ticks else None,
        "decisions":dict(decisions),"decision_count":n,
        "scout_fraction":decisions["SCOUT"]/n if n else None,
        "scout_classes":dict(directed),"mission_acceptance_labels":dict(missions),
        "duplicate_decisions":duplicates,"autonomy_pass":None,
        "note":"Reported labels only, not effect-qualified evidence or controlled comparison."}

def checked(row):
    m=row["manifest"];long=row["longitudinal"];e=row["evidence"]
    if long.get("manifest")!=m or row.get("version")!=m.get("version") or row.get("actors")!=m.get("actors"):
        raise ValueError("report identity mismatch")
    if not long.get("qualified_for_comparison") or not e.get("runtime_qualified") or any(e.get(k)!=0 for k in INTEGRITY):
        raise ValueError("runtime/effect coverage incomplete")
    if not all(k in m and m[k] is not None for k in MATCH_FIELDS):
        raise ValueError("paired setup metadata missing")
    if type(m["actors"]) is not int or m["actors"] not in (1,4,16):raise ValueError("actor count")
    ticks=long.get("observed_ticks")
    if type(ticks) is not int or ticks<=0:raise ValueError("observed duration")
    mods=m["mods"]
    if not isinstance(mods,list) or len(mods)!=1 or mods[0].get("skylyn") is not True or mods[0].get("correct_version") is not True:
        raise ValueError("expected isolated SkyLyn-only fixture")
    sha=mods[0].get("sha256","")
    if not re.fullmatch(r"[0-9a-f]{64}",sha):raise ValueError("missing JAR hash")
    return m,long,e,ticks,sha

def compare(baseline,candidate):
    b,bl,be,bt,bh=checked(baseline);c,cl,ce,ct,ch=checked(candidate)
    differences=[k for k in MATCH_FIELDS if b[k]!=c[k]]
    if bt!=ct:differences.append("observed_ticks")
    if differences:raise ValueError("nonmatching setup: "+", ".join(differences))
    if bh==ch or b["version"]==c["version"]:raise ValueError("need distinct versioned JARs")
    exposure=b["actors"]*bt
    def effect(e,k):
        state=e["abilities"].get(k)
        if state not in ("OBSERVED","NOT_OBSERVED"):return None
        n=e["counts"].get(k,0)
        if type(n) is not int or n<0 or (state=="OBSERVED")!=(n>0):raise ValueError("inconsistent ability count: "+k)
        return n*1000/exposure
    def pair(x,y):
        return {"baseline":x,"candidate":y,"delta":y-x if x is not None and y is not None else None}
    def cost(long,k):
        value=(long.get("cost",{}).get(k) or {}).get("mean")
        if value is None:return None
        if isinstance(value,bool) or not isinstance(value,(int,float)) or not math.isfinite(value) or value<0:raise ValueError("invalid cost")
        return value
    def idle(long):
        seq=long.get("sample_metrics",{}).get("members",{})
        values=[a.get("both_endpoints_idle_fraction") for a in seq.values()]
        if len(values)!=b["actors"] or any(v is None for v in values):return None
        if any(isinstance(v,bool) or not isinstance(v,(int,float)) or not math.isfinite(v) or not 0<=v<=1 for v in values):raise ValueError("invalid idle fraction")
        return statistics.fmean(values)
    effects={k:pair(effect(be,k),effect(ce,k)) for k in KINDS}
    return {"scope":"metadata_matched_pair_screen","baseline_version":b["version"],"candidate_version":c["version"],
        "baseline_jar":bh,"candidate_jar":ch,"actors":b["actors"],"observed_ticks":bt,
        "effects_per_1000_actor_ticks":effects,
        "sampled_idle_fraction":pair(idle(bl),idle(cl)),
        "cost_mean_ms":{k:pair(cost(bl,k),cost(cl,k)) for k in ("mod_avg_ms","decision_avg_ms","observation_avg_ms","post_tick_interval_ms")},
        "decreased_observed_effect_rates":[k for k,v in effects.items() if k!="movement" and v["delta"] is not None and v["delta"]<0],
        "autonomy_pass":None,"e1_certified":False,
        "note":"Matching reported setup and qualified observations only. No total score, causation, or opportunity equivalence; inspect per-capability changes and repeat across seeds."}

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--historical-log",type=pathlib.Path)
    ap.add_argument("--baseline",type=pathlib.Path)
    ap.add_argument("--candidate",type=pathlib.Path)
    a=ap.parse_args()
    try:
        if a.historical_log and not a.baseline and not a.candidate:
            data=a.historical_log.read_bytes()
            r=historical(data.decode("utf-8",errors="replace").splitlines())
            r["sha256"]=hashlib.sha256(data).hexdigest()
        elif a.baseline and a.candidate and not a.historical_log:
            r=compare(json.loads(a.baseline.read_text(encoding="utf-8")),json.loads(a.candidate.read_text(encoding="utf-8")))
        else:raise ValueError("choose historical-log or both baseline and candidate")
        print(json.dumps(r,indent=2,ensure_ascii=False));return 0
    except (ValueError,KeyError,TypeError,OSError) as ex:
        print("COMPARISON BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
