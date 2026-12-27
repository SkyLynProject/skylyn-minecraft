"""RG2-P1 historical cost comparison. Read-only; not an RG1 acceptance oracle."""
from __future__ import annotations
import argparse
from collections import Counter
import hashlib
import json
import math
from pathlib import Path
import statistics
import sys
import zipfile

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from rg_evidence import check_seal, read, require, seal, sha, write_new
from server_research import EVENT, PERF
from longitudinal import COST, describe

ANCHOR_SEAL="21f5b7c779783af35b746a1ed9c35e18bb42519d33ff1fe063f32ef82c629c93"
AA="ca588c89b3cc698b322b693b1b7b9318519129c6"
B1="47dc7af8e1b0278caa85a4bd84d19238c5797744"
LOCK={
 "AA1":(AA,"acf4950849ea1aaea004a180270daccc55d1174b637e0f1b4f20929aaaa6e68d"),
 "AA2":(AA,"b2b0d79e2f06a2f3aa21ea106b591b89c01be01fb3f82bd71d93f1ae257ab09c"),
 "AA3":(AA,"71afe5438f2893742186128565c29ca0907274298e91158b9a565a03a7fa83e9"),
 "A":("568c94a30e87b967baa7fca2ff0efd637c6f4d35","9dcacd66833d7aa965b48213043df8eefd025801483495a5793385595e33792a"),
 "H":("b8e06a907a3779823b2820dcc57bbf9ff9f86e1d","c00e5173408029b237b6ca6f957b1903bdc8df7ad22377ee1d2fd6865839e3b9"),
 "B1":(B1,"5f6f0075e71e6c979bd5ee0e767129cdecafab6cae8574380c570b8712efb671"),
}
PERF_KEYS=("mod_avg_ms","mod_max_ms","move_avg_ms","production_avg_ms","settlement_avg_ms","queue_depth","interval_ms")
COST_KEYS=("progress_avg_ms","observation_avg_ms","decision_avg_ms","snapshot_ms")
METRICS=PERF_KEYS+COST_KEYS+("other_mod_ms","other_settlement_ms")
EVENT_KEYS=("FARM_C2_HINT_PROBE","FARM_C2_HINT_OFFERED","FARM_BLOCKED","DECISION",
            "IDLE_GOAL_FUNNEL","L0_QUERY_RESULT","L0_DEPENDENCY","FACILITY_CONDITION_BLOCKED",
            "RG2B_SITE_DENIAL","RG2B_SITE_RELOCATED","EFFECT_OBSERVED","TASK_BLOCKED","STOCK_DELTA")

def checked_bytes(z,name,art):
    require(z.namelist().count(name)==1,"missing/duplicate ZIP member: "+name)
    data=z.read(name)
    require(len(data)==art["bytes"] and hashlib.sha256(data).hexdigest()==art["sha256"],"archive identity: "+name)
    return data

def numeric(x):
    a=float(x);require(math.isfinite(a) and a>=0,"invalid cost number");return a

def rank(x):
    pairs=sorted(enumerate(x),key=lambda p:p[1]);r=[0.0]*len(x);i=0
    while i<len(x):
        j=i+1
        while j<len(x) and pairs[j][1]==pairs[i][1]:j+=1
        for k in range(i,j):r[pairs[k][0]]=(i+j-1)/2+1
        i=j
    return r

def rho(a,b):
    require(len(a)==len(b),"mismatched ranks")
    if len(a)<3 or len(set(a))<2 or len(set(b))<2:return None
    x,y=rank(a),rank(b);mx,my=statistics.fmean(x),statistics.fmean(y)
    dx=[v-mx for v in x];dy=[v-my for v in y]
    return sum(u*v for u,v in zip(dx,dy))/math.sqrt(sum(u*u for u in dx)*sum(v*v for v in dy))

def parse_log(stream,lo,hi,roster,group,offset,archived_states):
    """Read raw bytes once. Cohort report uses inclusive endpoint samples; event windows use (lo,hi]."""
    target=set(range(lo,hi+1,100));pf={};cost={};states={};events={t:Counter() for t in target if t>lo}
    traffic=Counter();work_bytes=Counter();h=hashlib.sha256();size=0;ended=False
    for raw in stream:
        h.update(raw);size+=len(raw)
        # Only measured state/perf/cost and actor event rows matter; do not decode other text.
        if not any(p in raw for p in (b"SKYLYN_PERF ",b"SKYLYN_COST ",b"SKYLYN_STATE ",b"SKYLYN_WORK ")):continue
        line=raw.decode("utf-8",errors="strict")
        if "SKYLYN_PERF " in line:
            m=PERF.search(line);require(m is not None,"malformed PERF")
            t=int(m[1])
            if lo<=t<=hi:
                require(t in target and t not in pf and int(m[2])==len(roster),"PERF cadence/population")
                pf[t]=dict(zip(PERF_KEYS,[numeric(m[i]) for i in (3,4,5,6,7,8,10)]))
                # Last PERF closes the interval; shutdown events at same world tick are outside.
                if t==hi:ended=True
        if "SKYLYN_COST " in line:
            m=COST.search(line);require(m is not None,"malformed COST")
            t=int(m[1])
            if lo<=t<=hi:
                require(t in target and t not in cost,"COST cadence")
                cost[t]=dict(zip(COST_KEYS,[numeric(m[i]) for i in range(2,6)]))
        if "SKYLYN_STATE " in line:
            s=json.loads(line.split("SKYLYN_STATE ",1)[1]);t=s["server_tick"]
            if lo<=t<=hi:
                require(s["schema"]==1 and t in target and t not in states,"native state cadence")
                require(len(s["actors"])==len(roster) and {a["id"] for a in s["actors"]}==roster
                        and len(s["groups"])==1 and s["groups"][0]["id"]==group
                        and all(a["world_tick"]==t+offset and a["alive"] is True and a["lease_live"] is True
                                and a["group"]==group and a["profile"].upper()=="FULL" for a in s["actors"]),"state roster/clock/life")
                states[t]=s
        if not ended and "SKYLYN_WORK " in line:
            m=EVENT.search(line);require(m is not None,"malformed work row")
            t=int(m[1])-offset
            if lo<t<=hi:
                require(m[2] in roster,"foreign work event")
                bucket=lo+((t-lo+99)//100)*100;events[bucket][m[5]]+=1
                traffic[bucket]+=1;work_bytes[bucket]+=len(raw)
    require(set(pf)==set(cost)==set(states)==target,"sample coverage missing")
    require(archived_states==[states[t] for t in sorted(target)],"state artifact != native-state rows")
    merged=[]
    for t in sorted(target):
        x={**pf[t],**cost[t]}
        # Both subintervals are nested in the measured mod/settlement block.
        # Rounded PERF values may create a small negative residual; keep it as observed.
        x["other_mod_ms"]=x["mod_avg_ms"]-x["move_avg_ms"]-x["production_avg_ms"]-x["settlement_avg_ms"]
        x["other_settlement_ms"]=x["settlement_avg_ms"]-x["progress_avg_ms"]-x["observation_avg_ms"]-x["decision_avg_ms"]
        require(x["other_mod_ms"]>=-.004 and x["other_settlement_ms"]>=-.004,"inconsistent nested timer")
        s=states[t]
        x.update(server_tick=t,events={k:events.get(t,{}).get(k,0) for k in EVENT_KEYS} if t>lo else None,
                 work_rows=traffic[t] if t>lo else None,work_row_bytes=work_bytes[t] if t>lo else None,
                 active_task_endpoint=sum(a["task"]!="none" for a in s["actors"]),
                 zero_hunger_endpoint=sum(a["hunger"]==0 for a in s["actors"]),
                 observed_warehouses=sum(w["observed"] for w in s["groups"][0]["warehouses"]))
        merged.append(x)
    return merged,{"sha256":h.hexdigest(),"bytes":size}

def aggregate(rows):
    out={k:describe([w[k] for w in rows]) for k in METRICS}
    timed=[w for w in rows if w["events"] is not None]
    if timed:
        out["events"]={k:sum(w["events"][k] for w in timed) for k in EVENT_KEYS}
        out["work_rows"]=sum(w["work_rows"] for w in timed);out["work_row_bytes"]=sum(w["work_row_bytes"] for w in timed)
        out["descriptive_spearman"]={name:rho([w["decision_avg_ms"] for w in timed],v) for name,v in {
            "hint_probes":[w["events"]["FARM_C2_HINT_PROBE"] for w in timed],
            "work_rows":[w["work_rows"] for w in timed],
            "decision_events":[w["events"]["DECISION"] for w in timed],
            "active_task_endpoint":[w["active_task_endpoint"] for w in timed]}.items()}
    return out

def inspect_case(label,slot,anchor):
    report_path=slot/"report.json";r=check_seal(read(report_path))
    commit,rs=LOCK[label]
    require(r["seal_sha256"]==rs and r["identity"]["commit"]==commit and r["scenario"]=="canonical"
            and r["release"]=="HOLD" and r["status"]=="HARD_READY" and r["oracle"]==anchor["oracle"]
            and r["context"]==anchor["context"],"unexpected report identity: "+label)
    if label.startswith("AA"):
        i=int(label[-1])-1
        require(sha(report_path)==anchor["reports"][i]["sha256"] and r["metrics"]==anchor["metrics"][i] and r["slot"]==i+1,"anchor report mismatch")
    art=r["artifacts"];archive=slot/"suite"/"evidence.zip"
    require(archive.stat().st_size==art["evidence.zip"]["bytes"] and sha(archive)==art["evidence.zip"]["sha256"],"suite archive hash: "+label)
    prefix="runs/n16-r1/"+r["run_id"]+"/"
    with zipfile.ZipFile(archive) as z:
        def load(name,path=None):return json.loads(checked_bytes(z,path or prefix+name,art[name]).decode("utf-8-sig"))
        summary=load("summary.json");manifest=load("manifest.json");receipt=load("build-receipt.json","build-receipt.json");accept=load("acceptance-review.json","acceptance-review.json")
        gate=summary["gate"];lo,hi=gate["start_server_tick"],gate["end_server_tick"]
        require([lo,hi]==[200,24200] and gate["runtime_window_pass"] is True and gate["death_free"] is True
                and len(gate["registered"])==16 and summary["native_state"]["state_coverage_pass"] is True
                and summary["native_state"]["world_clock_mismatch_count"]==0,"hard window")
        require(receipt["source_after"]==receipt["source_before"] and receipt["source_after"]["commit"]==commit
                and receipt["source_after"]["tree"]==r["identity"]["tree"] and receipt["source_after"]["clean"] is True
                and receipt["inputs_before"]==receipt["inputs_after"]==r["identity"]["inputs"]
                and receipt["jar_sha256"]==r["identity"]["jar_sha256"] and receipt["rebuilt"] is True
                and all(receipt[k]=="PASS" for k in ("core","python","host_build","jar")) and accept["status"]=="EVIDENCE_READY","build/acceptance identity")
        for k in ("actors","profile","planned_ticks","native_args_sha256","jvm_args_sha256","server_properties_sha256","world_spawn","snapshot_enabled","tick_mode"):
            require(manifest[k]==r["identity"]["environment"][k],"manifest identity "+k)
        require(manifest["mods"][0]["sha256"]==receipt["jar_sha256"],"manifest JAR")
        # The field exporter regenerates state.jsonl from raw server.log, not
        # a byte-for-byte copy of the original run-normalized state artifact.
        # Bind to the exact sealed evidence.zip, then compare semantic rows to raw.
        sn=prefix+"state.jsonl";require(z.namelist().count(sn)==1,"archive state member")
        state_bytes=z.read(sn)
        states=[v for l in state_bytes.decode("utf-8-sig").splitlines()
                if lo<=(v:=json.loads(l))["server_tick"]<=hi]
        require(len(states)==241,"archived state count")
        group=states[0]["groups"][0]["id"];offset=states[0]["actors"][0]["world_tick"]-lo
        require(z.namelist().count(prefix+"server.log")==1,"server.log missing/duplicate")
        with z.open(prefix+"server.log") as f:rows,log=parse_log(f,lo,hi,set(gate["registered"]),group,offset,states)
        require(log=={k:art["server.log"][k] for k in ("sha256","bytes")},"raw server.log hash")
    original=aggregate(rows);post=aggregate(rows[1:])
    require(math.isclose(original["mod_avg_ms"]["mean"],r["metrics"]["mod_mean_ms"],abs_tol=1e-10,rel_tol=0)
            and post["mod_avg_ms"]["p95_window"]==r["metrics"]["mod_p95_window_ms"],"original metric replay disagreement")
    return {"label":label,"run_id":r["run_id"],"report_sha256":sha(report_path),"report_seal":rs,
            "source":r["identity"],"original_screen":r["screen"],"source_server_log":log,
            "exported_state_member_sha256":hashlib.sha256(state_bytes).hexdigest(),"world_offset":offset,"original_241_sample_view":original,"post_baseline_240_windows":post,
            "blocks_6000t":[{"server_window":[lo+i*6000,lo+(i+1)*6000],**aggregate(rows[1+i*60:1+(i+1)*60])} for i in range(4)],
            "windows":rows}


def run(aa,a,h,b):
    anchor=check_seal(read(aa/"anchor.json"))
    require(anchor["seal_sha256"]==ANCHOR_SEAL and anchor["status"]=="OBSERVATION_ANCHOR_NOT_RELEASE" and anchor["source_commit"]==AA,"wrong RG1 anchor")
    require(sha(aa/"plan.json")==anchor["plan_sha256"],"original AA plan changed")
    slots={f"AA{i}":aa/f"slot-{i:02d}" for i in (1,2,3)};slots.update(A=a/"slot-01",H=h/"slot-01",B1=b/"slot-01")
    cases=[inspect_case(k,p,anchor) for k,p in slots.items()]
    require(len({x["run_id"] for x in cases})==6 and len({x["source_server_log"]["sha256"] for x in cases})==6,"duplicate run")
    require(all(x["source"]["environment"]==cases[0]["source"]["environment"] for x in cases),"canonical physical context mismatch")
    # Descriptive B1-vs-unweighted-three-AA mean decomposition; exact additive timer scopes.
    parts=("move_avg_ms","production_avg_ms","progress_avg_ms","observation_avg_ms","decision_avg_ms","other_settlement_ms","other_mod_ms")
    avg=lambda x,k:x["post_baseline_240_windows"][k]["mean"]
    base={k:statistics.fmean(avg(c,k) for c in cases[:3]) for k in (*parts,"mod_avg_ms")}
    cand={k:avg(cases[-1],k) for k in base};diff={k:cand[k]-base[k] for k in base}
    require(abs(sum(diff[k] for k in parts)-diff["mod_avg_ms"])<1e-9,"timer decomposition")
    share=diff["decision_avg_ms"]/diff["mod_avg_ms"] if diff["mod_avg_ms"]>0 else None
    focus="DECISION_PHASE_PROFILE" if share is not None and share>=.5 and diff["decision_avg_ms"]>0 else "NO_PHASE_MAJORITY"
    return seal({"schema":"rg2p-history-v1","status":"HISTORY_MEASURED","release":"HOLD","anchor_seal":ANCHOR_SEAL,
                 "anchor_context":anchor["context"],"anchor_source":AA,"cases":cases,
                 "descriptive_b1_vs_aa_mean":{"base":base,"candidate":cand,"delta":diff,"decision_share_of_net_delta":share},
                 "next_profile_focus":focus,"non_regression_pass":None,"gate2_pass":None,
                 "notes":["RG1 mean uses 241 inclusive endpoint samples; RG1 p95 uses 240 strictly post-baseline windows (nearest rank). Both reproduced; post-baseline view used for additive decomposition.",
                          "Snapshot cost is per snapshot and excluded from mod_avg_ms. Timers are not independent L0-L4 costs.",
                          "Spearman is descriptive; serial dependence, task mix, log volume and asynchronous timing confound attribution.",
                          "No performance threshold, gate, anchor, or original artifact changed."]})

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for key in ("aa-root","a-root","h-root","b1-root","output"):p.add_argument("--"+key,type=Path,required=True)
    a=p.parse_args()
    try:
        require(not a.output.exists(),"output exists")
        r=run(a.aa_root,a.a_root,a.h_root,a.b1_root);write_new(a.output,r)
        print(r["status"],r["next_profile_focus"],r["seal_sha256"])
    except (ValueError,KeyError,TypeError,OSError,zipfile.BadZipFile) as e:print("RG2P HISTORY BLOCKED:",e,file=sys.stderr);return 2
    return 0
if __name__=="__main__":sys.exit(main())
