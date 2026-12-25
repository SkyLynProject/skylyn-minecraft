#!/usr/bin/env python3
"""One-command M71e local evaluation. Never uses or deletes existing worlds.
Requires an installed NeoForge 1.21.1 dedicated-server library template and accepted EULA.
Default is read-only preflight; --execute-disposable-worlds opts into fresh local worlds.
"""
import argparse,json,os,pathlib,re,shutil,subprocess,sys,zipfile
from build_gate import ROOT,HOST,verify_jar
from server_research import VERSION,digest,read_mods
from playability_evidence import analyze_folder
from ar4_integration_audit import analyze as integration_audit
from research_matrix import fingerprint

def template_info(template):
    t=pathlib.Path(template).resolve()
    lib=t/"libraries"
    if not lib.is_dir() or not (t/"eula.txt").is_file():raise ValueError("Need installed dedicated server libraries and accepted EULA")
    if not re.search(r"(?m)^\s*eula\s*=\s*true\s*$",(t/"eula.txt").read_text(encoding="utf-8")):raise ValueError("EULA not accepted")
    name="win_args.txt" if os.name=="nt" else "unix_args.txt"
    candidates=list((lib/"net/neoforged/neoforge").glob("21.1.*/"+name))
    if len(candidates)!=1:raise ValueError("Expected exactly one NeoForge 21.1.x native args file")
    # No links out of template, no implicit copying of saves or third-party mods.
    if lib.is_symlink() or any(p.is_symlink() for p in lib.rglob("*")):raise ValueError("Library symlinks not supported in isolated copy")
    return {"template":str(t),"native":candidates[0].relative_to(t).as_posix(),"neoForge":candidates[0].parent.name,"native_sha256":digest(candidates[0])}

def preflight(template,output,seed,ticks,heap,port,repeats,x=0,z=0,actor_counts="16",world_spawn=False,tick_mode="realtime"):
    info=template_info(template);t=pathlib.Path(info["template"]);out=pathlib.Path(output).resolve()
    if out.exists() or out.is_symlink() or out==t or out.is_relative_to(t) or t.is_relative_to(out):raise ValueError("Output must be new, separate and non-nested with template")
    if type(seed) is not int or not -(2**63)<=seed<2**63 or seed==0:raise ValueError("Nonzero numeric seed required")
    if not 100<=ticks<=144000 or ticks%100:raise ValueError("Ticks must be 100..144000, multiple of 100")
    if not 2<=heap<=32 or not 1024<=port<=65535 or not 1<=repeats<=3:raise ValueError("Invalid heap, port or repeats")
    if type(x) is not int or type(z) is not int or max(abs(x),abs(z))>1000000:raise ValueError("Origin out of range")
    if tick_mode not in ("realtime","sprint"):raise ValueError("Invalid tick mode")
    if actor_counts not in ("all","1","4,16","4","16"):raise ValueError("Invalid actor counts")
    selected={1,4,16} if actor_counts=="all" else {int(n) for n in actor_counts.split(",")}
    cases=[{"actors":n,"repeat":r} for r in range(1,repeats+1) for n in ((1,4,16) if r%2 else (4,16,1)) if n in selected]
    return {**info,"output":str(out),"seed":seed,"ticks":ticks,"tick_mode":tick_mode,"work_radius":24,"heap_gb":heap,"port":port,"repeats":repeats,"cases":cases,"origin":[x,z],"origin_mode":"world_spawn" if world_spawn else "coordinates","version":VERSION,"standard":"S01-16" if actor_counts=="16" else "legacy-explicit",
      "field_contract":"S01-L" if actor_counts=="16" and seed==19970823 and ticks==24000 and repeats==1 and world_spawn else "diagnostic"}

def create_fixture(plan,folder,jar):
    folder=pathlib.Path(folder)
    folder.mkdir(parents=True,exist_ok=False)
    template=pathlib.Path(plan["template"])
    shutil.copytree(template/"libraries",folder/"libraries")
    shutil.copyfile(template/"eula.txt",folder/"eula.txt")
    (folder/"mods").mkdir();shutil.copyfile(jar,folder/"mods"/jar.name)
    # Only locally accessible, no player participation. Does not copy template world or config.
    properties={"level-name":"world","level-seed":plan["seed"],"level-type":"minecraft:normal","gamemode":"survival",
      "difficulty":"normal","server-ip":"127.0.0.1","server-port":plan["port"],"online-mode":"true",
      "white-list":"true","enforce-whitelist":"true","enable-rcon":"false","enable-query":"false",
      "spawn-protection":"0","op-permission-level":"3","view-distance":"6","simulation-distance":"6","max-players":"1","enable-command-block":"false"}
    (folder/"server.properties").write_text("".join(f"{k}={v}\n" for k,v in properties.items()),encoding="ascii")
    (folder/"user_jvm_args.txt").write_text(f'-Xms1G\n-Xmx{plan["heap_gb"]}G\n',encoding="ascii")
    fp=fingerprint(folder)
    if fp["native_args_sha256"]!=plan["native_sha256"] or len(fp["mods"])!=1 or fp["mods"][0]["sha256"]!=digest(jar):raise ValueError("Fixture identity mismatch")
    return fp

def evidence_bundle(out):
    from s01_field_export import export_suite
    return export_suite(out,out/"evidence.zip",replace=True)

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--template",required=True,type=pathlib.Path)
    ap.add_argument("--output",required=True,type=pathlib.Path)
    ap.add_argument("--gradle",default="wrapper")
    ap.add_argument("--offline",action="store_true")
    ap.add_argument("--use-built-jar",action="store_true",help="Explicitly skip rebuild; verify existing version/JAR only")
    ap.add_argument("--java",default="java")
    ap.add_argument("--seed",type=int,default=19970823)
    ap.add_argument("--ticks",type=int,default=24000)
    ap.add_argument("--tick-mode",choices=("realtime","sprint"),default="realtime",help="Opt-in native tick sprint from the dedicated server console after the measurement baseline.")
    ap.add_argument("--x",type=int,default=None);ap.add_argument("--z",type=int,default=None)
    ap.add_argument("--heap-gb",type=int,default=4)
    ap.add_argument("--port",type=int,default=25575)
    ap.add_argument("--repeats",type=int,default=1)
    ap.add_argument("--execute-disposable-worlds",action="store_true")
    ap.add_argument("--actor-counts",choices=("all","1","4,16","4","16"),default="16",help="Standard is fixed 16 Actors; other counts are explicit legacy diagnostics")
    ap.add_argument("--require-clean-source",action="store_true",help="Require source-locked rebuild")
    a=ap.parse_args()
    out=None
    try:
        if a.require_clean_source and a.use_built_jar:raise ValueError("Recovery gate cannot reuse an unbound JAR")
        if (a.x is None)!=(a.z is None):raise ValueError("Specify both x and z, or neither for world spawn")
        plan=preflight(a.template,a.output,a.seed,a.ticks,a.heap_gb,a.port,a.repeats,a.x or 0,a.z or 0,a.actor_counts,world_spawn=a.x is None,tick_mode=a.tick_mode)
        if not a.execute_disposable_worlds:print(json.dumps(plan,indent=2));return 0
        java=shutil.which(a.java)
        if java is None:raise ValueError("Java unavailable")
        plan["fixed_seed_world_spawn"]=plan["seed"]==19970823 and plan["origin_mode"]=="world_spawn"
        plan["java_version"]=subprocess.run([java,"-version"],capture_output=True,text=True,check=True).stderr
        out=pathlib.Path(plan["output"]);out.mkdir(parents=True,exist_ok=False)
        (out/"suite-plan.json").write_text(json.dumps(plan,indent=2),encoding="utf-8")
        cmd=[sys.executable,str(ROOT/"tools/build_gate.py"),"--receipt",str(out/"build-receipt.json")]
        if a.require_clean_source:cmd.append("--require-clean-source")
        if a.use_built_jar:cmd.append("--verify-only")
        else:cmd+=["--gradle",a.gradle]+(["--offline"] if a.offline else [])
        with (out/"build.log").open("w",encoding="utf-8") as log:
            code=subprocess.run(cmd,stdout=log,stderr=subprocess.STDOUT,cwd=ROOT).returncode
        result={"version":VERSION,"build_exit":code,"rebuilt":not a.use_built_jar,"cases":[],"autonomy_pass":None}
        def save():(out/"suite-results.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
        save()
        if code!=0:
            from ar4_acceptance import assess
            try:
                blocked_receipt=json.loads((out/"build-receipt.json").read_text(encoding="utf-8"))
                (out/"acceptance-review.json").write_text(json.dumps(assess(plan,result,blocked_receipt),ensure_ascii=False,indent=2),encoding="utf-8")
            except (OSError,ValueError,KeyError,TypeError):pass # preserve raw build log even without receipt
            evidence_bundle(out)
            print("BUILD BLOCKED: see build.log; no world launched");return 2
        jar=verify_jar(HOST/"build/libs");result["jar_sha256"]=digest(jar);save()
        receipt=json.loads((out/"build-receipt.json").read_text(encoding="utf-8"))
        if receipt.get("jar_sha256")!=result["jar_sha256"] or receipt.get("version")!=VERSION or not receipt.get("inputs_before") or receipt.get("inputs_before")!=receipt.get("inputs_after"):
            result["error"]="Built JAR identity differs from this suite build receipt"
            save();evidence_bundle(out);print("BUILD IDENTITY BLOCKED");return 2
        expected=None
        for case in plan["cases"]:
            label=f'n{case["actors"]}-r{case["repeat"]}';row={"case":case,"label":label};result["cases"].append(row)
            print("Running",label,flush=True)
            try:
                if digest(jar)!=result["jar_sha256"]:raise ValueError("Built artifact changed during suite")
                folder=out/"fixtures"/label
                fp=create_fixture(plan,folder,jar)
                if expected is None:expected=fp
                if fp!=expected:raise ValueError("Fixture configuration changed")
                runout=out/"runs"/label
                cmd=[sys.executable,str(ROOT/"tools/server_research.py"),"--server-dir",str(folder),"--disposable-test-world",
                    "--actors",str(case["actors"]),"--profile","full","--ticks",str(plan["ticks"]),"--tick-mode",plan["tick_mode"],"--java",java,
                    "--x",str(plan["origin"][0]),"--z",str(plan["origin"][1]),
                    "--wall-timeout",str(max(1800,plan["ticks"]//10+600)),"--output",str(runout)]
                if plan["origin_mode"]=="world_spawn":cmd.append("--world-spawn")
                row["exit_code"]=subprocess.run(cmd,cwd=ROOT).returncode
                folders=list(runout.iterdir()) if runout.exists() else []
                if len(folders)!=1:raise ValueError("Missing or ambiguous run output")
                row["run_dir"]=str(folders[0]);analysis=analyze_folder(folders[0])
                m=analysis["manifest"]
                if m["actors"]!=case["actors"] or m["version"]!=VERSION or m["planned_ticks"]!=plan["ticks"] or m.get("tick_mode")!=plan["tick_mode"] or m.get("work_radius")!=plan["work_radius"] or (plan["origin_mode"]=="coordinates" and m["origin"]!=plan["origin"]) or (plan["origin_mode"]=="world_spawn" and (m.get("origin_mode")!="world_spawn" or "world_spawn" not in m or m["origin"]!=[m["world_spawn"][0],m["world_spawn"][2]])) or m["mods"]!=fp["mods"] or m["server_properties_sha256"]!=fp["properties_sha256"] or m["native_args_sha256"]!=fp["native_args_sha256"]:raise ValueError("Run manifest mismatch")
                row["tick_mode"]=m["tick_mode"]
                run_summary=json.loads((folders[0]/"summary.json").read_text(encoding="utf-8"))
                row["tick_control"]=run_summary.get("tick_control")
                row["field_marker"]=run_summary.get("field_marker")
                row["world_clock_continuous"]=run_summary.get("native_state",{}).get("world_clock_continuous")
                row["evidence"]=analysis["evidence"];row["settlement_evidence"]=analysis["settlement_evidence"];row["cost"]=analysis["longitudinal"]["cost"];row["sample_metrics"]=analysis["longitudinal"]["sample_metrics"]
                row["integration_audit"]=integration_audit((folders[0]/"server.log").read_text(encoding="utf-8",errors="replace").splitlines())
                row["evidence_file"]=str(folders[0]/"playability.json")
                (folders[0]/"playability.json").write_text(json.dumps(analysis,indent=2),encoding="utf-8")
            except (OSError,ValueError,KeyError,TypeError,subprocess.CalledProcessError) as ex:row["error"]=str(ex)
            finally:save()
            if row.get("exit_code") in (130,-2):break
            if row.get("run_dir") and json.loads((pathlib.Path(row["run_dir"])/"summary.json").read_text(encoding="utf-8")).get("reason")=="interrupted":break
        result["all_runtime_windows_qualified"]=len(result["cases"])==len(plan["cases"]) and all(row.get("exit_code")==0 and row.get("evidence",{}).get("runtime_qualified") and not row["evidence"]["invalid_records"] and not row["evidence"]["duplicate_records"] and not row["evidence"]["missing_task_boundaries"] and not row["evidence"]["repeated_terminal_records"] for row in result["cases"])
        result["all_organization_samples_reconciled"]=len(result["cases"])==len(plan["cases"]) and all(
            row.get("sample_metrics",{}).get("organization",{}).get("status")=="OBSERVED"
            and row["sample_metrics"]["organization"]["group_workload_matching_samples"]>0
            and row["sample_metrics"]["organization"]["group_workload_mismatching_samples"]==0
            and row["sample_metrics"]["organization"]["group_workload_missing_samples"]==0 for row in result["cases"])
        result["all_integration_receipts_consistent"]=len(result["cases"])==len(plan["cases"]) and all(
            row.get("settlement_evidence",{}).get("diagnostic_error_count")==0 and
            (plan["standard"]!="S01-16" or row.get("integration_audit",{}).get("status")=="OBSERVED")
            for row in result["cases"])
        result["field_contract"]=plan["field_contract"]
        result["note"]="Runtime/evidence coverage only. Missing ability evidence stays NOT_OBSERVED, never an autonomy pass. The standard uses 16 Actors; explicit legacy scale runs are not acceptance evidence."
        save()
        from ar4_acceptance import assess
        acceptance=assess(plan,result,receipt)
        (out/"acceptance-review.json").write_text(json.dumps(acceptance,ensure_ascii=False,indent=2),encoding="utf-8")
        evidence_bundle(out)
        print("Results:",out/"suite-results.json")
        print("Evidence bundle:",out/"evidence.zip")
        return 0 if result["all_runtime_windows_qualified"] and result["all_organization_samples_reconciled"] and result["all_integration_receipts_consistent"] and (plan["field_contract"]!="S01-L" or acceptance["status"]=="EVIDENCE_READY") else 2
    except KeyboardInterrupt:
        if out is not None and out.is_dir():
            try:print("Partial evidence bundle:",evidence_bundle(out))
            except (OSError,ValueError,KeyError,TypeError) as ex:print("Evidence export incomplete:",ex,file=sys.stderr)
        return 130
    except (OSError,ValueError,KeyError,TypeError,subprocess.CalledProcessError) as ex:
        print("SUITE BLOCKED:",ex,file=sys.stderr)
        if out is not None and out.is_dir():
            try:print("Partial evidence bundle:",evidence_bundle(out))
            except (OSError,ValueError,KeyError,TypeError) as err:print("Evidence export incomplete:",err,file=sys.stderr)
        return 2
if __name__=="__main__":sys.exit(main())
