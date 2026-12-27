#!/usr/bin/env python3
"""RG1: predeclare, execute, seal, and compare Minecraft regression evidence.

No production code, config modification, world deletion, auto-retry or auto-promotion.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import zipfile

from build_gate import ROOT, source_identity, source_fingerprint
from playability_suite import preflight, template_info
import rg_policy as P
from rg_evidence import (capture, check_seal, digest_obj, files_manifest, read,
                         require, seal, sha, verify_artifacts, write_new)

HERE = Path(__file__).resolve().parent
STARTUP = "-Dskylyn.research.food_startup=true"

def locked():
    source = source_identity()
    require(source.get("status") == "OBSERVED" and source.get("clean") is True,
            "clean committed worktree required")
    return {"source": source, "inputs": source_fingerprint()}

def oracle():
    return digest_obj({p.name: sha(p) for p in sorted(HERE.glob("*.py"))
                       if not p.name.startswith("test_")})

def env_for_run():
    env = os.environ.copy()
    key = "skylyn.research.food_startup"
    for name in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS"):
        require(key not in env.get(name, ""), "remove pre-existing startup property from this invocation")
    env["JAVA_TOOL_OPTIONS"] = (env.get("JAVA_TOOL_OPTIONS", "") + " " + STARTUP).strip()
    identity = {n: hashlib.sha256(env.get(n, "").encode()).hexdigest()
                for n in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS")}
    return env, identity

def context(template, java, port):
    executable = shutil.which(java)
    require(executable is not None, "Java unavailable")
    env, options = env_for_run()
    version = subprocess.run([executable, "-version"], env=env, capture_output=True,
                             text=True, check=True).stderr
    info = template_info(template)
    # A native args file alone does not bind the underlying server libraries.
    libs = Path(info["template"]) / "libraries"
    library_hash = digest_obj({p.relative_to(libs).as_posix():sha(p)
                               for p in sorted(libs.rglob("*")) if p.is_file()})
    return {"template":info["template"], "native_sha256":info["native_sha256"],
            "neoForge":info["neoForge"],"libraries_sha256":library_hash,
            "java":str(Path(executable).resolve()),"java_sha256":sha(executable),
            "java_version":version,"java_options_sha256":options,
            "host":platform.node(),"platform":platform.platform(),"cpu_count":os.cpu_count(),
            "port":port}, env

def changes(base):
    require(bool(re.fullmatch(r"[0-9a-f]{40,64}", base)), "exact base commit required")
    subprocess.run(["git","-C",str(ROOT),"merge-base","--is-ancestor",base,"HEAD"],
                   check=True, capture_output=True)
    output = subprocess.run(["git","-C",str(ROOT),"diff","--name-only","-z","--no-renames",base,"HEAD"],
                            check=True,capture_output=True).stdout
    return P.impact([x.decode("utf-8") for x in output.split(b"\0") if x])

def compare_context(c):
    # Path and executable identity are deliberately strict. Moving host/dir warrants a new anchor.
    return c

def verified_report(path):
    r = check_seal(read(path))
    require(r.get("status")=="HARD_READY","slot did not complete all hard gates")
    for k in ("artifacts","replay_artifacts","runner_artifacts"):
        verify_artifacts(r[k])
    for f in r["fixtures"]:
        verify_artifacts(f["artifacts"])
    return r

def check_cohort(reports, plan, plan_hash):
    require(len(reports)==P.BASELINE_MIN,"cohort is not complete")
    require([r["slot"] for r in reports]==[1,2,3],"wrong cohort slot order")
    require(len({r["run_id"] for r in reports})==P.BASELINE_MIN,"duplicate run identity")
    require(len({r["artifacts"]["measurement.log"]["sha256"] for r in reports})==P.BASELINE_MIN,"duplicate raw run")
    for r in reports:
        require(r["status"]=="HARD_READY" and r["plan_sha256"]==plan_hash
                and r["oracle"]==plan["oracle"] and r["identity"]["commit"]==plan["lock"]["source"]["commit"]
                and r["identity"]["tree"]==plan["lock"]["source"]["tree"]
                and r["identity"]["inputs"]==plan["lock"]["inputs"]
                and r["context"]==plan["context"] and r["scenario"]=="canonical",
                "cohort source/plan/context mismatch")
    first=reports[0]
    require(all(r["identity"]["environment"]==first["identity"]["environment"] and
                r["jar_payload_sha256"]==first["jar_payload_sha256"] for r in reports),
            "cohort physical environment or JAR payload changed")
    require([f["actors"] for f in first["fixtures"]]==[1,4]
            and all(f["status"]=="FOOD_CHAIN_OBSERVED" for f in first["fixtures"])
            and all(not r["fixtures"] for r in reports[1:]),"golden matrix not complete")
    return first

def read_anchor(path):
    a=check_seal(read(path))
    require(a["status"]=="OBSERVATION_ANCHOR_NOT_RELEASE" and a["policy"]==P.VERSION,
            "not a compatible observation anchor")
    require(sha(a["plan_path"])==a["plan_sha256"],"anchor plan changed")
    plan=check_seal(read(a["plan_path"]))
    reports=[]
    for ref in a["reports"]:
        require(sha(ref["path"])==ref["sha256"],"anchor report changed")
        reports.append(verified_report(ref["path"]))
    check_cohort(reports,plan,a["plan_sha256"])
    require(a["oracle"]==plan["oracle"] and a["context"]==plan["context"],"anchor header mismatch")
    return a,reports

def plan_new(args):
    output=Path(args.output).resolve()
    require(not output.exists(),"new campaign directory required")
    lock=locked(); impact=changes(args.base)
    if args.mode=="calibration":
        require(args.anchor is None,"calibration cannot consume an anchor")
        require(not impact["runtime_or_build_change"] and not impact["unknown_change"],
                "calibration requires behavior-unchanged predecessor; runtime changes require screen")
    else:
        require(args.anchor is not None,"screen requires frozen anchor")
    ctx,_=context(args.template,args.java,args.port)
    preflight(ctx["template"],output,19970823,24000,4,args.port,1,
              world_spawn=True,tick_mode="sprint")
    record={"kind":"RG_CAMPAIGN_PLAN","policy":P.VERSION,"mode":args.mode,
            "scenario":"canonical","slots":3 if args.mode=="calibration" else 1,
            "base":args.base,"lock":lock,"oracle":oracle(),"context":ctx,
            "impact":impact,"fixtures":{"1":[1,4]},"goldens":P.GOLDENS,
            "rules":P.RULES,"anchor":None,"output":str(output)}
    if args.anchor:
        a,_=read_anchor(args.anchor)
        require(a["oracle"]==record["oracle"],"oracle differs: explicit new calibration required")
        require(compare_context(a["context"])==compare_context(ctx),"anchor host/template/options differ")
        require(args.base==a["source_commit"],"screen base must be exact anchor source commit")
        record["anchor"]={"path":str(Path(args.anchor).resolve()),"sha256":sha(args.anchor)}
    output.mkdir(parents=True,exist_ok=False)
    file=output/"plan.json";write_new(file,seal(record));print(file)
    return 0

def validate_plan(path):
    p=check_seal(read(path))
    require(p["kind"]=="RG_CAMPAIGN_PLAN" and p["policy"]==P.VERSION
            and p["scenario"]=="canonical" and p["slots"]==(3 if p["mode"]=="calibration" else 1),
            "incompatible plan")
    require(Path(path).resolve()==Path(p["output"])/"plan.json","plan moved")
    require(locked()==p["lock"] and oracle()==p["oracle"],"source or oracle changed after plan")
    ctx,env=context(p["context"]["template"],p["context"]["java"],p["context"]["port"])
    require(ctx==p["context"],"host/template/java/options changed")
    return p,env

def command(args, logfile, env):
    with Path(logfile).open("x",encoding="utf-8") as f:
        f.write(json.dumps(args,ensure_ascii=False)+"\n");f.flush()
        return subprocess.run(args,cwd=ROOT,stdout=f,stderr=subprocess.STDOUT,env=env).returncode

def jar_payload(path):
    with zipfile.ZipFile(path) as z:
        names=z.namelist()
        require(len(names)==len(set(names)),"duplicate JAR entries")
        return digest_obj({n:hashlib.sha256(z.read(n)).hexdigest() for n in sorted(names) if not n.endswith("/")})

def fixture_check(out, receipt, n):
    result=read(out/"result.json")
    require(read(out/"build-receipt.json")==receipt,"fixture did not use exact build receipt")
    require(result["status"]=="FOOD_CHAIN_OBSERVED" and result["actors"]==n
            and result["state_coverage_pass"] is True and result["commands_ok"] is True
            and result["gate"]["death_free"] is True and result["gate"]["runtime_window_pass"] is True
            and not result["gate"]["early_revocations"] and result["field_marker"]["valid"] is True
            and result["measurement_sha256"]==sha(out/"measurement.log"),"native food golden failed")
    ev=result["task_evidence"]
    require(ev["setup_confirmed"] is True and not ev["errors"]
            and len(set(ev["chain_actors"]))==n and set(ev["chain_actors"])==set(ev["eat_actors"]),
            "food golden lacks complete individual chains")
    manifest=read(out/"manifest.json")
    require(len(manifest["mods"])==1 and manifest["mods"][0]["sha256"]==receipt["jar_sha256"],
            "fixture JAR mismatch")
    from food_p0_fixture import task_evidence
    from server_research import experiment_gate, PERF, field_marker_check
    from state_evidence import summarize
    from playability_evidence import screen
    summary=read(out/"summary.json")
    lines=(out/"measurement.log").read_text(encoding="utf-8").splitlines()
    gate=experiment_gate(lines,n,"full",6000,summary["reason"],summary["exit_code"],summary["startup_observed"])
    state,samples=summarize(lines,gate,"full",[int(m.group(1)) for line in lines if (m:=PERF.search(line))])
    require(gate==result["gate"] and state==summary["native_state"]
            and field_marker_check(lines,manifest)==result["field_marker"],
            "fixture raw runtime/state/field mismatch")
    require(samples==[json.loads(x) for x in (out/"state.jsonl").read_text(encoding="utf-8").splitlines() if x.strip()],
            "fixture exported state mismatch")
    offset=samples[0]["actors"][0]["world_tick"]-samples[0]["server_tick"]
    require(task_evidence(lines,manifest,gate,manifest["token"],offset)==ev
            and screen(lines,gate,"full",True)==result["measured_window_screen"],
            "fixture raw task evidence differs")
    names=("result.json","measurement.log","server.log","console-commands.jsonl","state.jsonl",
           "summary.json","build-receipt.json","manifest.json","fixture-plan.json","evidence.zip")
    return {"actors":n,"status":result["status"],"artifacts":files_manifest({x:out/x for x in names})}

def get_prior(p, slot, plan_hash):
    prior=[]
    for n in range(1,slot):
        r=verified_report(Path(p["output"])/f"slot-{n:02}"/"report.json")
        require(r["plan_sha256"]==plan_hash and r["slot"]==n,"prior slot mismatch")
        prior.append(r)
    return prior

def run_slot(args):
    path=Path(args.plan).resolve(); p,env=validate_plan(path); plan_hash=sha(path)
    slot=args.slot;require(1<=slot<=p["slots"],"slot not in plan")
    prior=get_prior(p,slot,plan_hash)
    if p["anchor"]:
        require(sha(p["anchor"]["path"])==p["anchor"]["sha256"],"anchor changed")
        a,controls=read_anchor(p["anchor"]["path"])
    else:a,controls=None,[]
    out=Path(p["output"])/f"slot-{slot:02}"
    out.mkdir(exist_ok=False)
    write_new(out/"start.json",seal({"plan_sha256":plan_hash,"slot":slot,"lock":p["lock"]}))
    suite=out/"suite"; ctx=p["context"]
    common=["--template",ctx["template"],"--java",ctx["java"],"--port",str(ctx["port"]),
            "--seed","19970823","--heap-gb","4","--execute-disposable-worlds"]
    try:
        exit_code=command([sys.executable,str(HERE/"playability_suite.py"),*common,
                           "--output",str(suite),"--gradle","wrapper","--offline","--require-clean-source",
                           "--ticks","24000","--actor-counts","16","--repeats","1","--tick-mode","sprint"],
                          out/"suite.log",env)
        require(exit_code==0,f"suite exit {exit_code}")
        r=capture(suite,out/"replay","canonical",p["lock"]["source"]["commit"])
        r.update(plan_sha256=plan_hash,slot=slot,oracle=p["oracle"],context=ctx,fixtures=[])
        require(r["identity"]["inputs"]==p["lock"]["inputs"] and
                r["identity"]["tree"]==p["lock"]["source"]["tree"],"suite input/tree mismatch")
        receipt=read(suite/"build-receipt.json")
        jars=list((suite/"fixtures"/"n16-r1"/"mods").glob("*.jar"))
        require(len(jars)==1 and sha(jars[0])==receipt["jar_sha256"],"missing bound disposable JAR")
        r["jar_payload_sha256"]=jar_payload(jars[0])
        r["artifacts"].update(files_manifest({"bound_disposable_jar":jars[0]}))
        if prior:
            require(r["identity"]["environment"]==prior[0]["identity"]["environment"] and
                    r["jar_payload_sha256"]==prior[0]["jar_payload_sha256"],"A/A environment or code contents changed")
        if controls:
            require(r["identity"]["environment"]==controls[0]["identity"]["environment"],
                    "candidate native environment differs from anchor")
        logs={"start":out/"start.json","suite":out/"suite.log"}
        if slot==1:
            for n in (1,4):
                require(locked()==p["lock"],"source changed before fixture")
                folder=out/f"food-n{n}";log=out/f"food-n{n}.log"
                code=command([sys.executable,str(HERE/"food_p0_fixture.py"),*common,
                              "--output",str(folder),"--actors",str(n),"--build-receipt",
                              str(suite/"build-receipt.json")],log,env)
                require(code==0,f"food n{n} exit {code}")
                r["fixtures"].append(fixture_check(folder,receipt,n));logs[f"food-n{n}"]=log
        require(locked()==p["lock"] and oracle()==p["oracle"],"worktree changed during run")
        require(context(ctx["template"],ctx["java"],ctx["port"])[0]==ctx,"environment changed during run")
        r["runner_artifacts"]=files_manifest(logs)
        r["screen"]=P.compare(r["metrics"],[x["metrics"] for x in controls]) if controls else None
        # Current policy has deliberately unresolved Gate2 and pending fixtures.
        r["release"]="HOLD";r["release_reason"]="S01/Gate2 and full golden coverage are not certified"
        write_new(out/"report.json",seal(r))
        print(json.dumps({"status":r["status"],"screen":None if r["screen"] is None else r["screen"]["status"],
                          "release":r["release"],"report":str(out/"report.json")}))
        return 3 if controls else 0
    except (Exception,KeyboardInterrupt) as e:
        write_new(out/"blocked.json",seal({"status":"HARD_BLOCKED","slot":slot,"plan_sha256":plan_hash,
                                         "error":f"{type(e).__name__}: {e}","release":"HOLD"}))
        print("HARD_BLOCKED:",e,file=sys.stderr);return 2

def freeze(args):
    path=Path(args.plan).resolve();p,_=validate_plan(path);h=sha(path)
    require(p["mode"]=="calibration","only predeclared calibration may freeze")
    refs=[];rows=[]
    for i in range(1,4):
        f=Path(p["output"])/f"slot-{i:02}"/"report.json"
        rows.append(verified_report(f));refs.append({"path":str(f),"sha256":sha(f)})
    first=check_cohort(rows,p,h)
    a={"status":"OBSERVATION_ANCHOR_NOT_RELEASE","policy":P.VERSION,"plan_path":str(path),
       "plan_sha256":h,"source_commit":first["identity"]["commit"],"context":p["context"],
       "oracle":p["oracle"],"reports":refs,"metrics":[r["metrics"] for r in rows],
       "targets":[r["targets"] for r in rows],"goldens":P.GOLDENS,
       "non_regression_pass":None,"gate2_pass":None,"release":"HOLD"}
    write_new(args.output,seal(a));print(args.output);return 0

def replay(args):
    output=Path(args.output).resolve();r=capture(args.suite,output,args.scenario)
    r["status"]="REFERENCE_ONLY";write_new(output/"report.json",seal(r))
    print(output/"report.json");return 0

def main(argv=None):
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest="action",required=True)
    a=sub.add_parser("plan");a.add_argument("--base",required=True);a.add_argument("--template",required=True)
    a.add_argument("--output",required=True);a.add_argument("--java",default="java")
    a.add_argument("--port",type=int,default=25576);a.add_argument("--mode",choices=("calibration","screen"),required=True)
    a.add_argument("--anchor");a.set_defaults(fn=plan_new)
    a=sub.add_parser("run");a.add_argument("--plan",required=True);a.add_argument("--slot",type=int,required=True);a.set_defaults(fn=run_slot)
    a=sub.add_parser("freeze");a.add_argument("--plan",required=True);a.add_argument("--output",required=True);a.set_defaults(fn=freeze)
    a=sub.add_parser("replay");a.add_argument("--suite",required=True);a.add_argument("--scenario",choices=tuple(P.SCENARIOS),required=True);a.add_argument("--output",required=True);a.set_defaults(fn=replay)
    a=sub.add_parser("impact");a.add_argument("--base",required=True);a.set_defaults(fn=lambda x:(print(json.dumps(changes(x.base),indent=2)),0)[1])
    a=parser.parse_args(argv)
    try:return a.fn(a)
    except (OSError,ValueError,KeyError,TypeError,subprocess.SubprocessError) as e:
        print("RG BLOCKED:",e,file=sys.stderr);return 2

if __name__=="__main__":
    raise SystemExit(main())
