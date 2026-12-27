"""One source-locked JFR diagnostic, not canonical suite. No production changes."""
from __future__ import annotations
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from build_gate import ROOT,source_fingerprint,source_identity
from food_p0_fixture import checked_build
from playability_suite import preflight,create_fixture
from research_matrix import fingerprint
from regression_guard import context
from rg_evidence import check_seal,read,require,seal,sha,write_new
from server_research import VERSION
from playability_evidence import analyze_folder
from ar4_integration_audit import analyze as integrate
from s01_field_review import load as load_field,review as review_field
from history import ANCHOR_SEAL,B1,LOCK
from jfr_audit import analyze as analyze_jfr

TICKS=18000
FILES={"tools/rg2p/history.py","tools/rg2p/jfr_audit.py","tools/rg2p/profile.py","tools/rg2p/test_rg2p.py"}
B1_INPUTS={"files":550,"scheme":"skylyn-build-input-v1","sha256":"b5774856555ac8c6ac8b89b2e476c9fa21eac17d1b2aac3b4c5d0567b2402325"}
FLAGS=("-XX:FlightRecorderOptions=stackdepth=128",
       "-XX:StartFlightRecording=name=rg2p,settings=profile,filename=profile.jfr,dumponexit=true,disk=true,maxsize=256m")

def read_history(path):
    r=check_seal(read(path))
    require(r["schema"]=="rg2p-history-v1" and r["anchor_seal"]==ANCHOR_SEAL and
            r["status"]=="HISTORY_MEASURED" and r["next_profile_focus"]=="DECISION_PHASE_PROFILE" and
            r["release"]=="HOLD","missing historical decision phase lead")
    require([x["label"] for x in r["cases"]]==list(LOCK),"history cohort mismatch")
    for x in r["cases"]:
        commit,rs=LOCK[x["label"]]
        require(x["report_seal"]==rs and x["source"]["commit"]==commit,"history source mismatch")
    require(r["cases"][-1]["source"]["inputs"]==B1_INPUTS,"B1 inputs differ")
    return r

def source_lock():
    source=source_identity()
    require(source.get("clean") is True,"clean committed worktree required")
    subprocess.run(["git","-C",str(ROOT),"merge-base","--is-ancestor",B1,"HEAD"],check=True,capture_output=True)
    result=subprocess.run(["git","-C",str(ROOT),"diff","--name-status","-z","--no-renames",B1,"HEAD"],
                          stdout=subprocess.PIPE,check=True).stdout.decode("utf-8").split("\0")
    require(result[-1]=="" and len(result)==len(FILES)*2+1,"expected exactly four new RG2P tools")
    require({result[i+1] for i in range(0,len(result)-1,2)}==FILES and
            all(result[i]=="A" for i in range(0,len(result)-1,2)),"non-tool sources changed")
    require(source_fingerprint()==B1_INPUTS,"B1 build inputs changed")
    return source

def plan_args(a):
    hist=read_history(a.history)
    # The original guard verifies actual Java executable, libraries, JVM
    # startup environment, port, host and exact server template.
    ctx,env=context(a.template,a.java,a.port)
    require(ctx==hist["anchor_context"],"execution context differs from RG1 anchor")
    source=source_lock()
    plan=preflight(a.template,a.output,19970823,TICKS,4,a.port,1,actor_counts="16",world_spawn=True,tick_mode="sprint")
    require(plan["field_contract"]=="diagnostic","must not be canonical")
    java=Path(ctx["java"]);jfr=java.with_name("jfr.exe" if os.name=="nt" else "jfr")
    require(jfr.is_file(),"JFR CLI absent next to selected JDK; no server launch")
    return hist,env,plan,java,jfr,source

def command_to_file(cmd,path,env,cwd,timeout=None,stderr_path=None):
    with path.open("x",encoding="utf-8",newline="\n") as out:
        if stderr_path is not None:
            with stderr_path.open("x",encoding="utf-8",newline="\n") as err:
                return subprocess.run([str(x) for x in cmd],cwd=cwd,env=env,stdout=out,stderr=err,timeout=timeout).returncode
        return subprocess.run([str(x) for x in cmd],cwd=cwd,env=env,stdout=out,stderr=subprocess.STDOUT,timeout=timeout).returncode

def bundle(out,run=None,recording=None):
    """No world files or JAR copied into evidence; original stopped worlds retained."""
    items={p.name:p for p in out.iterdir() if p.is_file() and p.name!="evidence.zip"}
    if run is not None and run.is_dir():
        for name in ("manifest.json","summary.json","state.jsonl","measurement.log","server.log","console-commands.jsonl"):
            p=run/name
            if p.is_file():items["run/"+name]=p
    if recording is not None and recording.is_file():items["profile.jfr"]=recording
    with zipfile.ZipFile(out/"evidence.zip","x",zipfile.ZIP_DEFLATED) as z:
        for name,path in sorted(items.items()):z.write(path,name)

def verify_runtime(run,plan,receipt,hist,fp):
    m=read(run/"manifest.json");summary=read(run/"summary.json")
    ag=hist["cases"][-1]["source"]["environment"]
    for k in ("actors","profile","native_args_sha256","server_properties_sha256","world_spawn","snapshot_enabled","tick_mode","work_radius","world_settings"):
        require(m[k]==ag[k],"profile runtime environment mismatch: "+k)
    require(m["planned_ticks"]==TICKS and m["origin_mode"]=="world_spawn" and m["version"]==VERSION and
            m["jvm_args_sha256"]==fp["jvm_args_sha256"] and m["mods"]==fp["mods"] and
            m["mods"][0]["sha256"]==receipt["jar_sha256"],"profile launch identity")
    g=summary["gate"]
    require(g["runtime_window_pass"] and g["death_free"] and len(g["registered"])==16 and
            g["end_server_tick"]-g["start_server_tick"]==TICKS and g["performance_samples"]==TICKS//100+1 and
            summary["native_state"]["state_coverage_pass"] and summary["native_state"]["world_clock_mismatch_count"]==0 and
            summary["field_marker"]["valid"] and summary["tick_control"]["acknowledged"] and not summary["tick_control"]["error"],"runtime hard gate")
    analysis=analyze_folder(run);strict=analysis["evidence"]
    require(analysis["longitudinal"]["qualified_for_comparison"] and strict["runtime_qualified"] and
            not any(strict[k] for k in ("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records")),
            "native effect boundary gate")
    org=analysis["longitudinal"]["sample_metrics"]["organization"]
    require(org["status"]=="OBSERVED" and org["group_workload_matching_samples"]>0
            and org["group_workload_mismatching_samples"]==org["group_workload_missing_samples"]==0,"organization gate")
    require(analysis["settlement_evidence"]["diagnostic_error_count"]==0,"settlement evidence gate")
    integ=integrate((run/"server.log").read_text(encoding="utf-8",errors="replace").splitlines())
    require(integ["status"]=="OBSERVED","integration evidence gate")
    # Independent field evidence. Uses measurement.log, not a profiler estimate.
    field=review_field(load_field(run/"measurement.log"),TICKS)
    require(field["requested_prefix_ticks"]==TICKS and field["death_free"] and field["state_matches_performance"] and
            field["unknown_actor_ticks"]==field["evidence_error_count"]==field["measurement"]["world_clock_mismatch_count"]==0,"independent field gate")
    return analysis,integ,field

def execute(a,hist,env,plan,java,jfr,source):
    jar,receipt=checked_build(a.build_receipt)
    require(receipt["source_after"]==source and receipt["inputs_after"]==B1_INPUTS,"source-locked B1 build required")
    out=Path(plan["output"]);out.mkdir(parents=True,exist_ok=False)
    run=None;recording=None;result={"schema":"rg2p-profile-v1","mode":"PROFILE_DIAGNOSTIC_NOT_ACCEPTANCE",
        "status":"BLOCKED","release":"HOLD","source":source,"history_seal":hist["seal_sha256"],"jar_sha256":receipt["jar_sha256"],
        "planned_ticks":TICKS,"hard_ready":False,"runtime_hard_ready":False,"autonomy_pass":None,"gate2_pass":None,"non_regression_pass":None}
    write_new(out/"profile-plan.json",seal({"fixture_only":True,"diagnostic_only":True,
        "plan":plan,"source":source,"history_seal":hist["seal_sha256"],"jfr_flags":list(FLAGS),
        "jfr_cli":str(jfr),"jfr_cli_sha256":sha(jfr),"build_receipt_sha256":sha(a.build_receipt)}))
    write_new(out/"build-receipt.json",receipt)
    try:
        # JDK capability smoke (not a Minecraft run); no edit to template,
        # no JFR added to Gradle/test JVMs or global JAVA_TOOL_OPTIONS.
        smoke=out/"probe.jfr";smoke_flags=[f.replace("filename=profile.jfr","filename=probe.jfr") for f in FLAGS]
        require(command_to_file([java,*smoke_flags,"-version"],out/"jfr-preflight.log",env,out,timeout=90)==0 and
                smoke.is_file() and smoke.stat().st_size>0,"JFR startup probe failed")
        require(command_to_file([jfr,"summary",smoke],out/"jfr-preflight-summary.txt",env,out,timeout=90)==0,"JFR CLI smoke failed")
        server=out/"server";fp0=create_fixture(plan,server,jar)
        original=hist["cases"][-1]["source"]["environment"]
        require(fp0["native_args_sha256"]==original["native_args_sha256"] and fp0["properties_sha256"]==original["server_properties_sha256"]
                and fp0["jvm_args_sha256"]==original["jvm_args_sha256"],"underlying fresh fixture changed")
        # Sole intentional intervention: append profiling flags to the NEW
        # disposable JVM args file. No production configuration or world mutation.
        jvm=server/"user_jvm_args.txt"
        with jvm.open("a",encoding="ascii",newline="\n") as f:f.write("\n".join(FLAGS)+"\n")
        fp=fingerprint(server)
        require({k:v for k,v in fp.items() if k!="jvm_args_sha256"}==
                {k:v for k,v in fp0.items() if k!="jvm_args_sha256"},"unplanned fixture change")
        write_new(out/"fixture-identity.json",{"before_jfr":fp0,"after_jfr":fp,"jvm_flags":list(FLAGS)})
        cmd=[sys.executable,str(ROOT/"tools/server_research.py"),"--server-dir",str(server),"--disposable-test-world",
             "--actors","16","--profile","full","--ticks",str(TICKS),"--tick-mode","sprint","--java",str(java),
             "--world-spawn","--wall-timeout","2400","--output",str(out/"runs")]
        write_new(out/"server-invocation.json",{"argv":cmd,"environment_sha256":hist["anchor_context"]["java_options_sha256"]})
        rc=command_to_file(cmd,out/"run-console.log",env,ROOT)
        folders=list((out/"runs").iterdir()) if (out/"runs").is_dir() else []
        require(len(folders)==1 and folders[0].is_dir(),"missing/ambiguous run directory")
        run=folders[0];recording=server/"profile.jfr";result["server_research_exit"]=rc
        require(rc==0,"server research hard gate failed")
        analysis,integ,field=verify_runtime(run,plan,receipt,hist,fp)
        write_new(out/"playability.json",analysis);write_new(out/"integration-audit.json",integ);write_new(out/"field-review.json",field)
        result["runtime_hard_ready"]=True
        result["measurement_sha256"]=sha(run/"measurement.log");result["server_sha256"]=sha(run/"server.log")
        result["field_summary"]={"measurement":field["measurement"],"evidence_error_count":field["evidence_error_count"],
                                  "unknown_actor_ticks":field["unknown_actor_ticks"],"death_free":field["death_free"],
                                  "native_effect_class_counts":field["native_effect_class_counts"],"mean_mod_ms_diagnostic_only":field["mean_mod_ms"]}
        require(recording.is_file() and 0<recording.stat().st_size<.95*256*1024*1024,"missing/oversized/truncated JFR recording")
        require(command_to_file([jfr,"summary",recording],out/"jfr-summary.txt",env,out,timeout=180)==0,"JFR summary failed")
        js=out/"jfr-samples.json"
        require(command_to_file([jfr,"print","--json","--events","jdk.ExecutionSample,jdk.NativeMethodSample","--stack-depth","128",recording],
                                 js,env,out,timeout=300,stderr_path=out/"jfr-print-stderr.txt")==0,"JFR print failed")
        audit=seal({**analyze_jfr(read(js)),"raw_jfr_sha256":sha(recording),"jfr_json_sha256":sha(js)})
        write_new(out/"jfr-audit.json",audit)
        result.update(status=audit["status"],jfr_audit_seal=audit["seal_sha256"],raw_jfr_sha256=sha(recording),
                      jfr_json_sha256=sha(js),profile_decision=audit["decision"],original_release_gate="HOLD; profile not comparable")
        jar2,rec2=checked_build(a.build_receipt)
        require(jar2==jar and rec2==receipt and source_lock()==source and sha(jar)==receipt["jar_sha256"],"source/JAR changed during run")
        result["source_identity_after"]=source
        result["hard_ready"]=True
        rc=0 if result["status"]=="PROFILE_LEAD_READY" else 3
    except (ValueError,KeyError,TypeError,OSError,subprocess.SubprocessError) as ex:
        result.update(status="PROFILE_BLOCKED",hard_ready=False,error=str(ex));rc=2
    write_new(out/"profile-result.json",seal(result))
    bundle(out,run,recording)
    print(result["status"],out/"profile-result.json",out/"evidence.zip")
    return rc

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--history",type=Path,required=True)
    p.add_argument("--template",type=Path,required=True);p.add_argument("--output",type=Path,required=True)
    p.add_argument("--java",default="java");p.add_argument("--port",type=int,default=25576)
    p.add_argument("--build-receipt",type=Path);p.add_argument("--execute-profile-diagnostic",action="store_true")
    a=p.parse_args()
    try:
        hist,env,plan,java,jfr,source=plan_args(a)
        if not a.execute_profile_diagnostic:
            print(json.dumps({"mode":"PREFLIGHT_ONLY","plan":plan,"b1_inputs":B1_INPUTS,"source":source,
                              "jfr_cli":str(jfr),"flags":FLAGS,"history_seal":hist["seal_sha256"]},indent=2))
            return 0
        require(a.build_receipt is not None,"full clean build receipt required")
        return execute(a,hist,env,plan,java,jfr,source)
    except (ValueError,KeyError,TypeError,OSError,subprocess.SubprocessError) as ex:
        print("RG2P PROFILE BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
