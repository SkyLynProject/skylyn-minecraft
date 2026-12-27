"""Classify bounded JVM sampling evidence, not exact timer or a release verdict."""
from __future__ import annotations
import argparse
from collections import Counter
import datetime as dt
import json
from pathlib import Path
import sys

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from rg_evidence import require, seal, sha, write_new

SETTLEMENT="skylyn.minecraft.host.SettlementSession"
MOD="skylyn.minecraft.host.SkyLynMod"
# Outer named stage inside choose(), not a claimed disjoint L0-L4 CPU cost.
FAMILIES={
 "PORTFOLIO_AND_GROUP_PLANNING":("planGroup","planFacilitySlots","planMineSite","planAccessProject","planShelter","planLighting","chooseBase"),
 "LAYOUT_AND_GEOMETRY_CANDIDATES":("updateLayout","probeCommissioning","facilitySites","facilityScore","plannedFacilityCandidate","placeable","sight","walkSight","reach","known","land","stand","walkStand"),
 "PREPARATION_AND_BOTTLENECK":("refreshPreparations","updateBottlenecks","observeAssets","refreshFacilities","reconcileSupport"),
 "FARM_OFFER_GENERATION":("farmOffers","irrigationOffers"),
 "RECIPE_AND_RULE_OFFERS":("ruleOffers","roots","aidRuleOffers"),
 "MISSION_SCOPE_AND_COORDINATION":("commitBest","rankMission","assignMission","allowed","initial","assignmentCandidate","scoped","localOfferGoals"),
 "DISTRICT_AND_EXPEDITION_OFFERS":("districtTripOffers","expeditionOffers"),
 "OTHER_RESOURCE_OFFERS":("forestOffers","animalOffers","mineOffers","terrainOffers","engineeringOffers","shelterOffers","lightingOffers","relayOffers","aidOffers"),
 "DIRECT_REPORTING":("report",),
}
FAMILY={name:label for label,names in FAMILIES.items() for name in names}
MIN_CHOOSE=200
MIN_HALF=50

def frame_name(frame):
    m=frame["method"];t=m["type"]["name"].replace("/",".");n=m["name"]
    require(isinstance(n,str) and bool(n),"invalid JFR method")
    return t,n

def named(method):
    # Lambda names are compiler-generated lexical ownership hints only.
    return method.split("$")[1] if method.startswith("lambda$") and method.count("$")>=2 else method

def classify_stack(frames):
    """JFR orders frames from sampled leaf to caller/root."""
    path=[frame_name(f) for f in frames]
    # Require the actual mod tick root and choose below that root; never use
    # same-name core methods or another thread as a substitute.
    mod=next((i for i,p in enumerate(path) if p==(MOD,"tick")),None)
    if mod is None:return {"scope":"OUTSIDE_MOD_TICK"}
    settlement=next((i for i,p in enumerate(path[:mod]) if p==(SETTLEMENT,"tick")),None)
    if settlement is None:return {"scope":"OTHER_MOD_TICK"}
    choose=next((i for i,p in enumerate(path[:settlement]) if p==(SETTLEMENT,"choose")),None)
    if choose is None:
        return {"scope":"SETTLEMENT_OTHER"}
    local=path[:choose]
    outer=next((p for p in reversed(local) if p[0]==SETTLEMENT and named(p[1]) in FAMILY),None)
    family=FAMILY[named(outer[1])] if outer else "UNCLASSIFIED_CHOOSE"
    direct=next((p for p in reversed(local) if p[0].startswith("skylyn.minecraft.")),None)
    incident=next((p for p in local if p[0].startswith("skylyn.minecraft.") and p[0]!=MOD),None)
    reported=any((t==SETTLEMENT and n=="report") or t.startswith(("org.apache.logging.","org.slf4j."))
                 for t,n in local)
    return {"scope":"CHOOSE","family":family,"outer_method":None if outer is None else outer[1],
            "direct_method":None if direct is None else ".".join(direct),
            "innermost_skylyn_method":None if incident is None else ".".join(incident),
            "leaf":".".join(path[0]),"reporting_stack":reported}

def sample_time(v):
    t=dt.datetime.fromisoformat(v.replace("Z","+00:00"))
    require(t.tzinfo is not None,"timezone missing from JFR timestamp")
    return t.timestamp()

def rank_lead(rows):
    counts=Counter(r["family"] for r in rows);top=counts.most_common()
    if len(rows)<MIN_CHOOSE:return {"status":"INSUFFICIENT_CHOOSE_SAMPLES","choose_samples":len(rows)}
    first,last=min(r["time"] for r in rows),max(r["time"] for r in rows)
    mid=(first+last)/2;halves=[[r for r in rows if r["time"]<=mid],[r for r in rows if r["time"]>mid]]
    sizes=[len(h) for h in halves]
    if min(sizes)<MIN_HALF or last<=first:return {"status":"INSUFFICIENT_TEMPORAL_COVERAGE","choose_samples":len(rows),"half_sizes":sizes}
    lead,n=top[0];runner=top[1][1] if len(top)>1 else 0
    half_shares=[sum(r["family"]==lead for r in h)/len(h) for h in halves]
    ready=(lead!="UNCLASSIFIED_CHOOSE" and n/len(rows)>=.25 and n>=1.5*runner and
           min(half_shares)>=.15 and all(sum(r["family"]==lead for r in h)>max((n for k,n in Counter(r["family"] for r in h).items() if k!=lead),default=0) for h in halves))
    return {"status":"PROFILE_LEAD_READY" if ready else "MIXED_PROFILE_NO_SINGLE_LEAD",
            "choose_samples":len(rows),"lead":lead,"lead_count":n,"runner_up_count":runner,
            "lead_fraction":n/len(rows),"half_sizes":sizes,"lead_half_fractions":half_shares,
            "classified_time_span_s":last-first,"next_optimization_target":lead if ready else None,
            "requirements":{"min_choose":MIN_CHOOSE,"min_each_time_half":MIN_HALF,"min_lead_fraction":.25,
                            "min_lead_over_runner_up":1.5,"min_lead_each_half_fraction":.15,
                            "must_lead_both_halves":True}}

def analyze(obj):
    events=obj["recording"]["events"]
    require(isinstance(events,list),"JFR events missing")
    types=Counter();scopes=Counter();families=Counter();direct=Counter();inner=Counter();leaf=Counter();outer=Counter()
    choose=[];native=Counter();server_ids=set();missing_stack=0;truncated=0;reporting_count=0
    for event in events:
        kind=event["type"]
        if kind not in ("jdk.ExecutionSample","jdk.NativeMethodSample"):continue
        types[kind]+=1;v=event["values"];thread=v.get("sampledThread")
        if not isinstance(thread,dict) or thread.get("javaName")!="Server thread":continue
        # Native method samples are a separate descriptive view; do not mix
        # their sampling period with ExecutionSample family counts.
        if kind=="jdk.NativeMethodSample":
            native["server_thread_samples"]+=1
            trace=v.get("stackTrace")
            if trace and trace.get("frames"):native[classify_stack(trace["frames"])["scope"]]+=1
            continue
        tid=thread.get("javaThreadId");require(type(tid) is int and tid>0,"server thread id missing")
        server_ids.add(tid)
        require(len(server_ids)==1,"multiple Server threads")
        trace=v.get("stackTrace")
        if not isinstance(trace,dict) or not trace.get("frames"):
            missing_stack+=1;continue
        if trace.get("truncated") is True:truncated+=1
        r=classify_stack(trace["frames"]);scopes[r["scope"]]+=1
        if r["scope"]!="CHOOSE":continue
        r["time"]=sample_time(v["startTime"]);choose.append(r);families[r["family"]]+=1;leaf[r["leaf"]]+=1
        for k,c in (("outer_method",outer),("direct_method",direct),("innermost_skylyn_method",inner)):
            if r[k] is not None:c[r[k]]+=1
        reporting_count+=int(r["reporting_stack"])
    decision=rank_lead(choose)
    if not server_ids or (missing_stack+truncated)>max(5,.05*(sum(scopes.values())+missing_stack)):
        decision={"status":"PROFILE_COVERAGE_INCOMPLETE","choose_samples":len(choose),"reason":"missing/truncated stacks or server thread"}
    return {"schema":"rg2p-jfr-v1","status":decision["status"],"decision":decision,
            "event_counts":dict(types),"server_thread_ids":sorted(server_ids),"exclusive_execution_sample_scopes":dict(scopes),
            "exclusive_choose_families":dict(families),"outer_methods":outer.most_common(30),
            "direct_skylyn_methods":direct.most_common(30),"innermost_skylyn_methods":inner.most_common(30),
            "leaf_methods":leaf.most_common(30),"choose_reporting_stack_count":reporting_count,
            "choose_reporting_stack_fraction":reporting_count/len(choose) if choose else None,
            "native_method_samples_separate":dict(native),
            "server_execution_samples_missing_stack":missing_stack,"server_execution_samples_truncated":truncated,
            "release":"HOLD","non_regression_pass":None,"gate2_pass":None,
            "notes":["Only jdk.ExecutionSample, Server thread, exact SkyLynMod.tick -> SettlementSession.tick -> choose stack qualifies for family ranking.",
                     "Sample counts are not elapsed CPU/WALL milliseconds, not exclusive time, not L0-L4 timing, and not an exact measured-tick window.",
                     "Recording begins at JVM launch; startup and shutdown with no choose stack excluded; pre/post baseline choose samples may remain.",
                     "Profiler changes timing; never compare this run against canonical release envelope. Reporting is an overlapping cross-cut.",
                     "Lead is a bounded candidate for a semantics-preserving optimization, not proof of regression causation."]}

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--jfr-json",type=Path,required=True);p.add_argument("--output",type=Path,required=True);p.add_argument("--raw-jfr",type=Path);a=p.parse_args()
    try:
        require(not a.output.exists(),"output exists")
        r={**analyze(json.loads(a.jfr_json.read_text(encoding="utf-8-sig"))),"jfr_json_sha256":sha(a.jfr_json)}
        if a.raw_jfr is not None:r["raw_jfr_sha256"]=sha(a.raw_jfr)
        r=seal(r)
        write_new(a.output,r);print(r["status"],r["seal_sha256"])
        return 0 if r["status"]=="PROFILE_LEAD_READY" else 3
    except (ValueError,KeyError,TypeError,OSError) as ex:print("RG2P JFR BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
