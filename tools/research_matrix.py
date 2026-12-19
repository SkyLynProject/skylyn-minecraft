#!/usr/bin/env python3
"""Sequential, fresh-world experiments. No server installation or world deletion."""
import argparse, json, pathlib, os, re, subprocess, sys, statistics, shutil
from server_research import VERSION, digest, read_mods
from longitudinal import analyze_run, describe
PROFILES=("full","production","food","logistics","exploration","guard")
SIZES=(1,4,16)
def properties(path):
    data={}
    for raw in path.read_text(encoding="iso-8859-1").splitlines():
        if not raw.strip() or raw.lstrip().startswith(("#","!")):continue
        key,sep,value=raw.partition("=")
        if not sep or not re.fullmatch(r"[A-Za-z0-9_.-]+",key) or key in data or (len(value)-len(value.rstrip("\\")))%2:raise ValueError("Use unambiguous key=value server.properties: "+str(path))
        data[key]=value
    return data
def fingerprint(folder):
    if not folder.is_dir():raise ValueError("Missing server: "+str(folder))
    props=folder/"server.properties";settings=properties(props)
    seed=settings.get("level-seed","")
    if not re.fullmatch(r"-?[0-9]+",seed) or not -(2**63)<=int(seed)<2**63 or int(seed)==0:raise ValueError("Explicit numeric level-seed required")
    level=settings.get("level-name","world")
    if not re.fullmatch(r"[A-Za-z0-9_-]+",level):raise ValueError("Simple level-name required")
    world=folder/level
    if world.exists() or world.is_symlink():raise ValueError("Refusing existing world: "+str(world))
    if settings.get("level-type","minecraft:normal").replace("\\:",":") not in ("minecraft:normal","normal","minecraft:flat","flat"):raise ValueError("Unsupported level-type for this controlled fixture")
    if not re.search(r"(?m)^\s*eula\s*=\s*true\s*$",(folder/"eula.txt").read_text()):raise ValueError("EULA must already be accepted")
    mods=read_mods(folder);sky=[m for m in mods if m["skylyn"]]
    if len(sky)!=1 or not sky[0]["correct_version"]:raise ValueError("Expected unique current SkyLyn JAR")
    args=list((folder/"libraries/net/neoforged/neoforge").glob("*/"+("win_args.txt" if os.name=="nt" else "unix_args.txt")))
    if len(args)!=1:raise ValueError("Expected unique NeoForge native args")
    jvm=folder/"user_jvm_args.txt"
    config=folder/"config"
    configs={f.relative_to(config).as_posix():digest(f) for f in sorted(config.rglob("*")) if f.is_file()}
    defaults=folder/"defaultconfigs"
    defaultconfigs={f.relative_to(defaults).as_posix():digest(f) for f in sorted(defaults.rglob("*")) if f.is_file()}
    return {"seed":seed,"properties_sha256":digest(props),"mods":mods,"native_args_sha256":digest(args[0]),
      "native_version":args[0].parent.name,"jvm_args_sha256":digest(jvm) if jvm.is_file() else None,"config_hashes":configs,"default_config_hashes":defaultconfigs}
def preflight(plan,base,probe=fingerprint):
    if not isinstance(plan,dict):raise ValueError("Expected plan object")
    ticks=plan.get("ticks",72000);origin=plan.get("origin",[0,0]);profile=plan.get("profile","full")
    repeats=plan.get("repeats",2)
    if type(ticks) is not int or ticks<24000 or ticks>144000 or ticks%100:raise ValueError("ticks: 24000..144000, multiple of 100")
    if not isinstance(origin,list) or len(origin)!=2 or any(type(x) is not int or abs(x)>1000000 for x in origin):raise ValueError("origin")
    if profile not in PROFILES or type(repeats) is not int or not 2<=repeats<=10:raise ValueError("profile or repeats")
    cases=plan["cases"];expected={(n,r) for n in SIZES for r in range(1,repeats+1)}
    if not isinstance(cases,list) or len(cases)!=len(expected):raise ValueError("Exactly one fresh server per size/repeat")
    used=set();seen=set();rows=[];baseline=None
    for c in cases:
        key=(c["actors"],c["repeat"])
        if any(type(x) is not int for x in key) or key not in expected or key in seen:raise ValueError("Duplicate or invalid case")
        seen.add(key);folder=(base/c["server_dir"]).resolve()
        if any(folder==f or folder.is_relative_to(f) or f.is_relative_to(folder) for f in used):raise ValueError("Server directories must be distinct and non-nested")
        used.add(folder)
        fp=probe(folder)
        if baseline is None:baseline=fp
        if fp!=baseline:raise ValueError("Configuration or artifact mismatch: "+str(folder))
        rows.append({"actors":key[0],"repeat":key[1],"server_dir":str(folder)})
    # Round-robin size order rotated by repetition, reducing a fixed order bias.
    rows.sort(key=lambda x:(x["repeat"],(SIZES.index(x["actors"])-(x["repeat"]-1))%len(SIZES)))
    return {"version":VERSION,"ticks":ticks,"origin":origin,"profile":profile,"repeats":repeats,"fingerprint":baseline,"cases":rows}
def cohort(results,plan):
    summaries={}
    for n in SIZES:
        rows=[r for r in results if r["case"]["actors"]==n]
        good=[r["analysis"] for r in rows if r.get("analysis",{}).get("qualified_for_comparison") and r.get("exit_code")==0 and r["analysis"]["manifest"]["actors"]==n]
        complete=len(rows)==plan["repeats"] and len(good)==plan["repeats"] and {r["case"]["repeat"] for r in rows}==set(range(1,plan["repeats"]+1))
        costs={k:describe([r["cost"][k]["mean"] for r in good if r["cost"].get(k)]) for k in ("mod_avg_ms","progress_avg_ms","observation_avg_ms","decision_avg_ms","snapshot_ms","post_tick_interval_ms","queue_depth")}
        member_groups=[list(r["sample_metrics"]["members"].values()) for r in good]
        observed={
          "min_hunger":describe([min(a["min_hunger"] for a in m) for m in member_groups]),
          "min_health":describe([min(a["min_health"] for a in m) for m in member_groups]),
          "mean_idle_endpoint_fraction":describe([statistics.fmean(a["both_endpoints_idle_fraction"] for a in m) for m in member_groups]),
          "longest_unchanged_endpoint_span_ticks":describe([max(a["longest_unchanged_endpoint_span_ticks"] for a in m) for m in member_groups]),
          "reported_effects_per_1000_ticks":describe([r["reported_event_counts"].get("EFFECT_OBSERVED",0)*1000/r["observed_ticks"] for r in good])
        } if complete else None
        items=sorted({item for r in good for item in r["sample_metrics"]["personal_plain_stock_delta"]})
        personal={item:describe([r["sample_metrics"]["personal_plain_stock_delta"].get(item,0)/n for r in good]) for item in items} if complete else None
        summaries[str(n)]={"planned":plan["repeats"],"attempted":len(rows),"qualified":len(good),"complete":complete,
           "cost_across_run_means":costs if complete else None,
           "observed_across_runs":observed,"personal_item_delta_per_member":personal}
    return {"complete_comparison":all(s["complete"] for s in summaries.values()),"by_members":summaries,"autonomy_pass":None,
        "note":"Only fully qualified cohorts are summarized; failed trials remain in per-case evidence. Costs are not full server MSPT or independent layer timings. No automatic superiority verdict."}
def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--plan",type=pathlib.Path,required=True)
    ap.add_argument("--output",type=pathlib.Path,default=pathlib.Path("matrix-runs"))
    ap.add_argument("--java",default="java")
    ap.add_argument("--execute-disposable-worlds",action="store_true")
    a=ap.parse_args()
    try:
        plan=preflight(json.loads(a.plan.read_text(encoding="utf-8")),a.plan.resolve().parent)
        if not a.execute_disposable_worlds:
            print(json.dumps(plan,indent=2));return 0
        out=a.output.resolve()
        for case in plan["cases"]:
            server=pathlib.Path(case["server_dir"])
            if out==server or out.is_relative_to(server) or server.is_relative_to(out):raise ValueError("Output must be separate from server directories")
        out.mkdir(parents=True,exist_ok=False)
        java=shutil.which(a.java)
        if java is None:raise ValueError("Java unavailable")
        j=subprocess.run([java,"-version"],capture_output=True,text=True,check=True)
        plan["java_version"]=j.stderr+j.stdout;plan["java_path"]=java
        (out/"matrix-plan.json").write_text(json.dumps(plan,indent=2),encoding="utf-8")
        results=[]
        for case in plan["cases"]:
            row={"case":case};results.append(row)
            try:
                if fingerprint(pathlib.Path(case["server_dir"]))!=plan["fingerprint"]:raise ValueError("Preflight conditions changed")
                caseout=out/f'n{case["actors"]}-r{case["repeat"]}'
                cmd=[sys.executable,str(pathlib.Path(__file__).with_name("server_research.py")),"--server-dir",case["server_dir"],"--disposable-test-world","--actors",str(case["actors"]),"--profile",plan["profile"],"--ticks",str(plan["ticks"]),"--x",str(plan["origin"][0]),"--z",str(plan["origin"][1]),"--java",java,"--wall-timeout",str(max(1800,plan["ticks"]//10+600)),"--output",str(caseout)]
                row["exit_code"]=subprocess.run(cmd).returncode
                runs=list(caseout.iterdir()) if caseout.exists() else []
                if len(runs)!=1:raise ValueError("Missing/ambiguous result directory")
                row["run_dir"]=str(runs[0]);analysis=analyze_run(runs[0]);row["analysis"]=analysis
                m=analysis["manifest"];fp=plan["fingerprint"]
                if not (m["version"]==VERSION and m["actors"]==case["actors"] and m["profile"]==plan["profile"] and m["origin"]==plan["origin"] and m["planned_ticks"]==plan["ticks"] and m["mods"]==fp["mods"] and m["native_args_sha256"]==fp["native_args_sha256"] and m["server_properties_sha256"]==fp["properties_sha256"] and m.get("jvm_args_sha256")==fp["jvm_args_sha256"]):
                    analysis["qualified_for_comparison"]=False;row["error"]="Manifest mismatch"
            except (OSError,ValueError,KeyError,TypeError) as ex:row["error"]=str(ex)
            finally:(out/"matrix-results.json").write_text(json.dumps({"cases":results,"cohorts":cohort(results,plan)},indent=2),encoding="utf-8")
        return 0 if cohort(results,plan)["complete_comparison"] else 2
    except (OSError,ValueError,KeyError,TypeError,subprocess.CalledProcessError) as ex:
        print("MATRIX NOT PASSED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
