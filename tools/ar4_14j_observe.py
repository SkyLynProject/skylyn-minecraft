#!/usr/bin/env python3
"""Read a manual 16-Actor field log; never modify the world or claim a native pass."""
import argparse,collections,json,pathlib,re,sys
from server_research import EVENT,PERF,VERSION
from state_evidence import parse as parse_state
from playability_evidence import parse_effect,classify
from ar4_integration_audit import analyze as integrate

def observe(lines):
    markers=[];registrations={};duplicate=set();groups=set();invalid=[];perf=[];samples={};effects=[];seen=set()
    for line in lines:
        if "SKYLYN_FIELD_START " in line:
            markers.append(dict(re.findall(r"\b(\w+)=([^\s]+)",line.split("SKYLYN_FIELD_START ",1)[1])))
        m=EVENT.search(line)
        if m and m.group(5)=="REGISTER":
            _,actor,_,_,_,detail=m.groups()
            fields=dict(re.findall(r"\b(\w+)=([^\s]+)",detail))
            if actor in registrations:duplicate.add(actor)
            registrations[actor]=fields.get("profile","")
            groups.add(fields.get("group",""))
        m=PERF.search(line)
        if m:perf.append((int(m.group(1)),int(m.group(2))))
        try:
            if "SKYLYN_STATE_ERROR" in line or "SKYLYN_EFFECT_ERROR" in line:
                invalid.append("explicit host evidence error")
            state=parse_state(line)
            if state is not None:
                tick=state["server_tick"]
                if tick in samples:raise ValueError("duplicate state tick")
                samples[tick]=state
            if "SKYLYN_EFFECT " in line:
                row=parse_effect(line)
                key=(row["actor"],row["task"])
                if key in seen:raise ValueError("duplicate effect task")
                seen.add(key);effects.append(row)
        except (ValueError,KeyError,TypeError,OverflowError) as ex:invalid.append(str(ex))
    expected=set(registrations)
    marker=markers[0] if len(markers)==1 else {}
    config=marker.get("version")==VERSION and marker.get("requested")=="16" and marker.get("profile","").lower()=="full" and marker.get("radius")=="24" and marker.get("snapshot")=="true"
    members=len(expected)==16 and not duplicate and len(groups)==1 and "" not in groups and all(p.lower()=="full" for p in registrations.values())
    start=None;end=None;matching=0;longest=0;previous=None
    for tick,count in perf:
        state=samples.get(tick)
        valid=count==16 and state is not None and {a["id"] for a in state["actors"]}==expected and len(state["groups"])==1 and all(a["alive"] and a["lease_live"] and a["profile"].lower()=="full" for a in state["actors"])
        if not valid or previous is not None and tick-previous!=100:
            start=None
        if valid:
            if start is None:start=tick
            previous=tick;matching+=1
            if tick-start>longest:longest=tick-start;end=tick
        else:previous=None
    deaths=collections.Counter()
    for line in lines:
        match=EVENT.search(line)
        if match and match.group(5)=="ACTOR_DEATH":deaths[match.group(2)]+=1
    counts=collections.Counter()
    for row in effects:
        if row["actor"] in expected:counts.update(classify(row))
    audit=integrate(lines)
    review=[]
    if not config:review.append("one matching current-version start marker with research snapshot enabled required")
    if not members:review.append("expected exactly 16 distinct FULL members in one group")
    if longest<24000:review.append("continuous matched 24000-tick state/performance window not observed")
    if invalid:review.append("invalid/duplicate native evidence")
    if audit["status"]!="OBSERVED":review.append("integration receipt audit needs review")
    return {"version":VERSION,"mode":"MANUAL_OBSERVATION_ONLY","start_markers":markers,
      "registered":len(expected),"matching_samples":matching,"longest_matched_ticks":longest,"matched_end_tick":end,
      "death_events":dict(deaths),"death_free":not deaths,
      "effect_records":len(effects),"classified_observations":dict(counts),"evidence_errors":invalid,
      "integration_audit":audit,"review":review,"status":"REVIEW_REQUIRED" if review else "OBSERVATION_READY",
      "autonomy_pass":None,"non_regression_pass":None,
      "note":"Manual log is not a source-locked automated suite. Classified effects cover the supplied whole log, not just the matched window; counts are observations, not quantities or proof of causality."}
def main():
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument("log",type=pathlib.Path);ap.add_argument("--output",type=pathlib.Path);a=ap.parse_args()
    r=observe(a.log.read_text(encoding="utf-8",errors="replace").splitlines())
    data=json.dumps(r,ensure_ascii=False,indent=2)+"\n"
    if a.output:
        if a.output.exists():ap.error("output must not already exist")
        a.output.write_text(data,encoding="utf-8")
    else:print(data)
    return 0 if r["status"]=="OBSERVATION_READY" else 2
if __name__=="__main__":sys.exit(main())
