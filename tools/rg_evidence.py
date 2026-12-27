"""RG1 read-only measurement adapter. Reuses native field/food/stone readers.

No runtime authority. Captures measured observations, never invents missing yield.
"""
from __future__ import annotations

import collections
import hashlib
import json
import math
from pathlib import Path
import re

import rg_policy as policy
from rg_policy import require

HEX = re.compile(r"[0-9a-f]{64}\Z")

def sha(path):
    h = hashlib.sha256()
    with Path(path).open("rb") as f:
        for block in iter(lambda:f.read(1<<20), b""):
            h.update(block)
    return h.hexdigest()

def digest_obj(value):
    return hashlib.sha256(json.dumps(value,sort_keys=True,ensure_ascii=False,
                                     separators=(",",":"),allow_nan=False).encode()).hexdigest()

def read(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"),
                      parse_constant=lambda s: (_ for _ in ()).throw(ValueError("nonfinite JSON: "+s)))

def write_new(path, value):
    path=Path(path)
    data=json.dumps(value,ensure_ascii=False,indent=2,sort_keys=True,allow_nan=False)+"\n"
    with path.open("x",encoding="utf-8",newline="\n") as f:
        f.write(data)

def is_sha(x):
    return isinstance(x,str) and bool(HEX.fullmatch(x))

def seal(value):
    require("seal_sha256" not in value,"already sealed")
    return {**value, "seal_sha256":digest_obj(value)}

def check_seal(value):
    payload={k:v for k,v in value.items() if k!="seal_sha256"}
    require(value.get("seal_sha256")==digest_obj(payload),"record seal mismatch")
    return value

def files_manifest(paths):
    result={}
    for name,path in paths.items():
        p=Path(path).resolve()
        require(p.is_file(),f"missing artifact: {name}: {p}")
        result[name]={"path":str(p),"sha256":sha(p),"bytes":p.stat().st_size}
    return result

def verify_artifacts(record):
    for name,x in record.items():
        p=Path(x["path"])
        require(p.is_file() and p.stat().st_size==x["bytes"] and sha(p)==x["sha256"],
                "artifact absent/changed: "+name)

def run_folder(suite,row):
    # Portable re-analysis: don't trust the absolute path left by another host.
    name=str(row["run_dir"]).replace("\\","/").rstrip("/").rsplit("/",1)[-1]
    require(bool(re.fullmatch(r"[\w.-]+",name)) and name not in (".",".."), "unsafe run id")
    folder=Path(suite)/"runs"/"n16-r1"/name
    require(folder.is_dir() and folder.resolve().is_relative_to(Path(suite).resolve()),
            "missing/escaped original run directory")
    return folder

def identity(plan, suite, receipt, acceptance, manifest, scenario, expected_commit=None):
    """Validate one source-bound isolated run; no use of trust-me summary statuses."""
    from ar4_acceptance import assess
    s=policy.SCENARIOS[scenario]
    for k,v in (("seed",s["seed"]),("ticks",s["ticks"]),("work_radius",s["radius"]),
                ("origin_mode",s["origin_mode"]),("tick_mode",s["tick_mode"]),("heap_gb",s["heap_gb"]),
                ("repeats",1),("cases",[{"actors":16,"repeat":1}])):
        require(plan.get(k)==v,"scenario mismatch: "+k)
    require(plan.get("field_contract")==("S01-L" if scenario=="canonical" else "diagnostic"),"wrong field contract")
    require(plan.get("fixed_seed_world_spawn") is True,"not fixed spawn")
    require(len(suite["cases"])==1 and suite["cases"][0]["case"]==plan["cases"][0],"case mismatch")
    row=suite["cases"][0]
    require(suite.get("build_exit")==0 and suite.get("rebuilt") is True and receipt.get("rebuilt") is True,
            "actual rebuild not proven")
    for k in ("core","python","host_build","jar"):
        require(receipt.get(k)=="PASS","build gate not passed: "+k)
    before=receipt["source_before"]
    require(before==receipt["source_after"] and before.get("status")=="OBSERVED" and before.get("clean") is True,
            "source not locked and clean")
    require(bool(re.fullmatch(r"[0-9a-f]{40,64}",before.get("commit",""))) and bool(re.fullmatch(r"[0-9a-f]{40,64}",before.get("tree",""))),
            "invalid Git identity")
    if expected_commit is not None:require(before["commit"]==expected_commit,"unexpected built commit")
    inputs=receipt["inputs_before"]
    require(inputs==receipt["inputs_after"] and inputs.get("scheme")=="skylyn-build-input-v1"
            and is_sha(inputs.get("sha256")) and type(inputs.get("files")) is int and inputs["files"]>0,
            "invalid/changed build input fingerprint")
    jar=receipt["jar_sha256"]
    require(is_sha(jar) and suite.get("jar_sha256")==jar,"JAR identity mismatch")
    for k in ("all_runtime_windows_qualified","all_organization_samples_reconciled","all_integration_receipts_consistent"):
        require(suite.get(k) is True,"suite hard gate: "+k)
    require(row.get("exit_code")==0 and row.get("world_clock_continuous") is True and row.get("field_marker",{}).get("valid") is True,
            "case hard gate")
    control=row.get("tick_control",{})
    require(control.get("mode")=="sprint" and control.get("acknowledged") is True and not control.get("error"),
            "unconfirmed sprint")
    computed=assess(plan,suite,receipt)
    require(computed==acceptance,"acceptance receipt differs from current oracle")
    require(len(computed["cases"])==1 and computed["cases"][0]["status"]=="EVIDENCE_READY"
            and computed["cases"][0]["issues"]==[],"case acceptance evidence incomplete")
    expected_findings=[] if scenario=="canonical" else [
        "explicit diagnostic, not fixed S01-L field contract",
        "standard requires at least 24000 measured ticks"]
    require(computed["findings"]==expected_findings and computed["status"]==("EVIDENCE_READY" if scenario=="canonical" else "REVIEW_REQUIRED"),
            "unexpected acceptance findings")
    for k,v in (("actors",16),("profile","full"),("planned_ticks",s["ticks"]),("work_radius",24),
                ("origin_mode","world_spawn"),("snapshot_enabled",True),("sample_interval_ticks",100),("tick_mode","sprint")):
        require(manifest.get(k)==v,"native manifest mismatch: "+k)
    require(manifest.get("version")==plan.get("version")==receipt.get("version"),"native version mismatch")
    require(manifest.get("native_args_sha256")==plan.get("native_sha256"),"native args mismatch")
    mods=manifest.get("mods")
    require(isinstance(mods,list) and len(mods)==1 and mods[0].get("sha256")==jar
            and mods[0].get("skylyn") is True and mods[0].get("correct_version") is True,"native mod mismatch")
    spawn=manifest["world_spawn"]
    require(isinstance(spawn,list) and len(spawn)==3 and all(type(x) is int for x in spawn)
            and manifest["origin"]==[spawn[0],spawn[2]],"world spawn mismatch")
    settings=dict(x.split("=",1) for x in manifest["world_settings"])
    require(settings.get("level-seed")==str(s["seed"]) and settings.get("level-type")=="minecraft:normal"
            and settings.get("gamemode")=="survival" and settings.get("difficulty")=="normal","native settings mismatch")
    env={k:manifest.get(k) for k in ("native_args_sha256","jvm_args_sha256","server_properties_sha256",
                                    "platform","machine","cpu_count","world_spawn","world_settings",
                                    "profile","actors","planned_ticks","tick_mode","work_radius","snapshot_enabled")}
    env.update(java_version=plan.get("java_version"),neoForge=plan.get("neoForge"),seed=plan["seed"],heap_gb=plan["heap_gb"])
    require(all(v is not None and v!="" for v in env.values()),"comparison context incomplete")
    for k in ("native_args_sha256","jvm_args_sha256","server_properties_sha256"):
        require(is_sha(env[k]),"invalid environment hash "+k)
    return {"commit":before["commit"],"tree":before["tree"],"inputs":inputs,"jar_sha256":jar,
            "environment":env,"acceptance_status":computed["status"]}

def read_states(run, field, state_file):
    from state_evidence import parse
    m=field["measurement"]; lo,hi=m["server_start"],m["server_end"]
    raw={}
    for line in run["lines"]:
        if "SKYLYN_STATE " not in line:continue
        state=parse(line)
        t=state["server_tick"]
        if lo<=t<=hi:
            require(t not in raw,"duplicate raw state")
            raw[t]=state
    expected=list(range(lo,hi+1,100))
    require(sorted(raw)==expected,"raw snapshot cadence invalid")
    states=[json.loads(x) for x in Path(state_file).read_text(encoding="utf-8-sig").splitlines() if x.strip()]
    require(states==[raw[t] for t in expected],"state export differs from native snapshots")
    for v in states:
        require(len(v["actors"])==16 and {a["id"] for a in v["actors"]}==run["ids"]
                and len(v["groups"])==1 and v["groups"][0]["id"]==run["group"],"snapshot roster mismatch")
        require(all(a["alive"] is True and a["lease_live"] is True and a["world_tick"]==m["world_start"]+v["server_tick"]-lo
                    for a in v["actors"]),"snapshot life/lease/time mismatch")
    return states

def strict_farm(run, field):
    from playability_evidence import parse_effect, classify
    m=field["measurement"];lo,hi=m["baseline_line"],m["final_perf_line"]
    till=set();plant=set();paired=set();effects=collections.Counter()
    for n,line in enumerate(run["lines"],1):
        if not lo<n<hi or "SKYLYN_EFFECT " not in line:continue
        row=parse_effect(line)
        if row["actor"] not in run["ids"]:continue
        require(row["group"]==run["group"],"effect group mismatch")
        if not m["server_start"] <= row["before"]["server_tick"] <= row["after"]["server_tick"] <= m["server_end"]:continue
        offset=m["world_start"]-m["server_start"]
        require(all(row[k]["world_tick"]-row[k]["server_tick"]==offset for k in ("before","after")),"native effect clock mismatch")
        for kind in classify(row):
            effects[kind]+=1
            if kind not in ("tilling","planting"):continue
            key=tuple(row["after"]["site"])
            if kind=="tilling":till.add(key)
            else:
                plant.add(key)
                if key in till:paired.add(key)
    return {"tilled_sites":[list(x) for x in sorted(till)],
            "planted_sites":[list(x) for x in sorted(plant)],
            "till_plant_sites":[list(x) for x in sorted(paired)],
            "native_effect_counts":dict(effects)}

def stall_leads(states):
    """Observable 600t leads only; no assertion about whether waiting was justified."""
    reasons=("NO_LOCAL_OFFER","SCOPE_MISMATCH","CANDIDATE_COOLDOWN","UNSUPPORTED_STANCE","RECIPE_PENDING","MATERIAL_PENDING","SUPPORT_PENDING")
    windows=[]; unknown=0
    for i in range(len(states)-6):
        a,b=states[i],states[i+6]
        before={x["id"]:x for x in a["actors"]}; after={x["id"]:x for x in b["actors"]}
        blocked=[]
        for ident in before:
            p=before[ident];q=after[ident]
            left=p.get("work_time");right=q.get("work_time")
            if left is None or right is None or p.get("worker_generation")!=q.get("worker_generation"):
                unknown+=1;continue
            d={k:right.get(k,0)-left.get(k,0) for k in left.keys()|right.keys()}
            if any(x<0 for x in d.values()) or sum(d.values())!=600:
                unknown+=1;continue
            if sum(d.get(k,0) for k in reasons)==600:blocked.append(ident)
        if len(blocked)>=8:windows.append({"start":a["server_tick"],"end":b["server_tick"],"actors":blocked})
    return {"windows":windows,"count":len(windows),"unknown_actor_windows":unknown,
            "unjustified_gate2_windows":None,
            "note":"Overlapping aligned 600t windows; sampled counter reasons, not a causal justification classifier."}

def metric_summary(field, row, states, farm, c2, c3, stone):
    last=states[-1];groups=last["groups"];actors=last["actors"]
    observed=[p for g in groups for p in g["plots"]]
    valid=[p["pos"] for p in observed if p["loaded"] and p.get("soil")=="minecraft:farmland" and p.get("crop")=="minecraft:wheat"]
    unknown=sum(not p["loaded"] for p in observed)
    unknown_warehouses=sum(not w["observed"] for g in groups for w in g["warehouses"])
    harvest=field["native_effect_class_counts"] or {}
    w=field["work_time"];den=field["expected_actor_ticks"]
    strict_sites={tuple(x) for x in farm["till_plant_sites"]}
    c2_sites={tuple(x) for x in c2["witness_sites"]}
    c3_sites={tuple(x) for x in c3["witness_sites"]}
    # Reconcile old log-effect witnesses against native block/inventory snapshots.
    confirmed_c2=sorted(strict_sites&c2_sites)
    confirmed_c3=sorted(strict_sites&c3_sites)
    values={
        "log_gain_lower":field["observed_acquisition_gain_lower_bound"]["log_gain"],
        "stone_gain_lower":field["observed_acquisition_gain_lower_bound"]["stone_gain"],
        "matched_transfers":field["logistics"]["matched_normal_transfers"],
        "confirmed_mined_removals":None if stone is None else stone["confirmed_removed_stone_lower_bound"],
        "confirmed_planted_sites":len(strict_sites),
        "final_wheat_plots_lower":len(valid),
        "final_observed_warehouses":sum(w["observed"] for g in groups for w in g["warehouses"]),
        "food_c2_native_witness_sites":len(confirmed_c2),
        "food_c3_native_witness_sites":len(confirmed_c3),
        "native_craft_effects":harvest.get("crafting",0),
        "final_health_mean":sum(a["health"] for a in actors)/len(actors),
        "final_hunger_mean":sum(a["hunger"] for a in actors)/len(actors),
        "zero_hunger_sample_fraction":sum(a["hunger"]==0 for s in states for a in s["actors"])/(16*len(states)),
        "no_offer_scope_fraction":(w.get("NO_LOCAL_OFFER",0)+w.get("SCOPE_MISMATCH",0))/den,
        "active_task_fraction":w.get("ACTIVE_TASK",0)/den,
        "mod_mean_ms":field.get("mean_mod_ms"),
        "mod_p95_window_ms":(row["cost"].get("mod_avg_ms") or {}).get("p95_window"),
        "native_road_effects":harvest.get("road_placement",0),
        "native_crop_harvest":harvest.get("crop_harvest",0),
        "native_food_acquire":harvest.get("food_acquire",0),
        "native_nutrition":harvest.get("nutrition",0),
        "effective_work_plus_reasonable_wait_fraction":None,
        "discovery_utilized":None,
    }
    for k,v in values.items():policy.number(v,k)
    # Physical snapshot can confirm a lower bound, never change an unknown into exact absent.
    target={
        "food_establishment": "MET" if len(strict_sites)>=2 and valid else "NOT_MET" if len(strict_sites)<2 or not unknown else "UNKNOWN",
        "food_c2_mechanism": "OBSERVED" if confirmed_c2 else "NOT_OBSERVED",
        "food_c3_mechanism": "OBSERVED" if confirmed_c3 else "NOT_OBSERVED",
        "gate2_stone_floor": "MET" if values["stone_gain_lower"]>=32 else "NOT_MET",
        "gate2_log_floor": "MET" if values["log_gain_lower"]>=32 else "NOT_MET",
        "gate2_effective_work": "UNKNOWN",
        "gate2_discovery_utilization": "UNKNOWN",
        "gate2_unjustified_blocked_windows": "UNKNOWN",
        "gate2_public_warehouse_contract": "UNKNOWN",
        "sustainable_food": "UNKNOWN",
    }
    detail={"verified_c2_witness_sites":[list(x) for x in confirmed_c2],
            "verified_c3_witness_sites":[list(x) for x in confirmed_c3],
            "final_wheat_plot_sites":valid,"final_unloaded_plot_count":unknown,
            "final_unobserved_warehouse_count":unknown_warehouses,
            "stall_leads":stall_leads(states),
            "end_vitals":[{"id":a["id"],"hunger":a["hunger"],"health":a["health"],"nutrition":a["nutrition"]} for a in actors],
            "progress_prefixes":[{"server_tick":s["server_tick"],"hunger_zero":sum(a["hunger"]==0 for a in s["actors"]),
                                  "wheat_plots_lower":sum(p["loaded"] and p.get("soil")=="minecraft:farmland" and p.get("crop")=="minecraft:wheat" for g in s["groups"] for p in g["plots"])}
                                 for i,s in enumerate(states) if i%60==0 or i==len(states)-1]}
    return values,target,detail

def capture(suite_dir, out, scenario, expected_commit=None):
    """Create fresh replay outputs and artifact manifest. Existing files are never overwritten."""
    import s01_field_review as fr
    import food_c1_startup_audit as c1a
    import food_c2_establishment_audit as c2a
    import food_c3_continuation_audit as c3a
    import stone_drop_flow_audit as stonea
    suite_dir=Path(suite_dir).resolve();out=Path(out).resolve()
    out.mkdir(parents=True,exist_ok=False)
    inputs={n:suite_dir/n for n in ("suite-plan.json","suite-results.json","build-receipt.json","acceptance-review.json","build.log","evidence.zip")}
    plan,suite,receipt,acceptance=(read(inputs[n]) for n in ("suite-plan.json","suite-results.json","build-receipt.json","acceptance-review.json"))
    row=suite["cases"][0];run_dir=run_folder(suite_dir,row)
    for n in ("manifest.json","fixture-settings.json","summary.json","measurement.log","state.jsonl","server.log","console-commands.jsonl","playability.json"):
        inputs[n]=run_dir/n
    artifact_inputs=files_manifest(inputs)
    manifest=read(inputs["manifest.json"]);summary=read(inputs["summary.json"])
    ident=identity(plan,suite,receipt,acceptance,manifest,scenario,expected_commit)
    from playability_evidence import analyze_folder
    from ar4_integration_audit import analyze as integration_audit
    observed=analyze_folder(run_dir)
    # JSON normalization preserves the file oracle where Python tuples are exported as lists.
    for key,value in (("evidence",observed["evidence"]),("settlement_evidence",observed["settlement_evidence"]),
                      ("cost",observed["longitudinal"]["cost"]),("sample_metrics",observed["longitudinal"]["sample_metrics"]),
                      ("integration_audit",integration_audit(inputs["server.log"].read_text(encoding="utf-8",errors="replace").splitlines()))):
        require(digest_obj(value)==digest_obj(row[key]),"suite raw replay differs: "+key)
    settings=read(inputs["fixture-settings.json"])
    require(settings["properties_sha256"]==manifest["server_properties_sha256"],"fixture-settings mismatch")
    require(summary.get("reason")=="tick_budget_observed" and summary["native_state"]["state_coverage_pass"] is True
            and summary["gate"]["runtime_window_pass"] is True,"run summary incomplete")
    raw=inputs["measurement.log"].read_bytes();run=fr.load(inputs["measurement.log"],raw)
    ticks=policy.SCENARIOS[scenario]["ticks"];field=fr.review(run,ticks)
    field_doc={"mode":"S01_TRIAGE_NOT_ACCEPTANCE","candidate":field,"comparisons":[]}
    write_new(out/"field-review.json",field_doc)
    require(field["sha256"]==artifact_inputs["measurement.log"]["sha256"],"raw field hash mismatch")
    require(field["requested_prefix_ticks"]==field["elapsed_available_ticks"]==ticks and run["elapsed"]==ticks,
            "not full exact window")
    require(field["expected_actor_ticks"]==field["recorded_work_delta_ticks"]==16*ticks
            and field["unknown_actor_ticks"]==0 and field["work_time_source"]=="aligned_native_state"
            and field["work_time_actor_coverage"]==16 and sum(field["work_time"].values())==16*ticks
            and field["evidence_error_count"]==0 and field["death_free"] is True
            and field["state_matches_performance"] is True and field["continuous_population_samples"] is True
            and field["measurement"]["world_clock_mismatch_count"]==0 and field["state_samples"]==ticks//100+1
            and field["perf_samples"]==ticks//100+1,"raw field hard gate")
    require(field["marker"]["origin_xyz"]==manifest["world_spawn"],"field origin mismatch")
    require(field["measurement"]["timing_mode"]=="sprint","raw sprint not confirmed")
    states=read_states(run,field,inputs["state.jsonl"])
    c1=c1a.audit(run,field,expected_ticks=ticks)
    write_new(out/"food-c1-startup-audit.json",c1)
    require(c1["status"]=="MEASURED" and c1["source_sha256"]==field["sha256"] and c1["coverage_errors"]==[]
            and c1["startup_coverage"]=="COMPLETE_LOADED_SCOPE_STARTUP","startup measurement not complete")
    c2=c2a.audit(raw,field_doc,measurement_only=True)
    c3=c3a.audit(raw,field_doc,measurement_only=True)
    for name,value in (("food-c2-establishment-audit.json",c2),("food-c3-continuation-audit.json",c3)):
        write_new(out/name,value)
        require(value["G0"] is True and value["status"]=="MEASURED" and value["source_sha256"]==field["sha256"]
                and value["coverage_errors"]==[],"invalid measured-only food audit")
    stone=None
    if scenario=="canonical":
        stone=stonea.audit(raw,field)
        write_new(out/"stone-drop-flow-audit.json",stone)
        require(stone["source_sha256"]==field["sha256"] and stone["coverage_error_count"]==0
                and stone["status"] in ("MEASURED","NO_STONE_REMOVAL_SAMPLE"),"stone meter coverage not qualified")
    farm=strict_farm(run,field)
    metrics,targets,detail=metric_summary(field,row,states,farm,c2,c3,stone)
    write_new(out/"strict-farm.json",farm)
    # No mutation during capture: re-check all input hashes.
    verify_artifacts(artifact_inputs)
    outputs=files_manifest({p.name:p for p in out.iterdir() if p.is_file()})
    return {"status":"HARD_READY","run_id":run_dir.name,"identity":ident,"scenario":scenario,
            "metrics":metrics,"targets":targets,"detail":detail,"artifacts":artifact_inputs,
            "replay_artifacts":outputs,"autonomy_pass":None,"gate2_pass":None,"non_regression_pass":None}
