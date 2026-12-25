#!/usr/bin/env python3
"""Read existing playability-suite receipts; do not launch or mutate worlds."""
import argparse,json,pathlib,sys,math

def assess(plan,results,build):
    rows=results.get("cases",[])
    expected={(r["actors"],r["repeat"]) for r in plan["cases"]}
    seen=set();findings=[];cases=[]
    if not expected:findings.append("empty experiment plan")
    if build.get("host_build")!="PASS" or build.get("jar")!="PASS" or results.get("build_exit")!=0:
        findings.append("native build/JAR gate not passed")
    before=build.get("source_before",{});after=build.get("source_after",{})
    modern=plan.get("standard") in {"AR4-14J-16","S01-16"}
    l_contract=plan.get("field_contract")=="S01-L"
    if plan.get("field_contract")=="diagnostic":findings.append("explicit diagnostic, not fixed S01-L field contract")
    if l_contract and (expected!={(16,1)} or plan.get("ticks")!=24000 or plan.get("seed")!=19970823 or plan.get("origin_mode")!="world_spawn" or plan.get("work_radius")!=24 or plan.get("tick_mode") not in ("realtime","sprint")):
        findings.append("S01-L fixed scenario differs")
    if modern:
        inputs=build.get("inputs_before",{})
        if not (inputs==build.get("inputs_after") and inputs.get("scheme")=="skylyn-build-input-v1"
                and isinstance(inputs.get("sha256"),str) and len(inputs["sha256"])==64
                and all(c in "0123456789abcdef" for c in inputs["sha256"])
                and type(inputs.get("files")) is int and inputs["files"]>0 and build.get("rebuilt") is True):
            findings.append("archive build input identity not demonstrated")
        if not expected or any(n!=16 for n,r in expected) or len(expected)!=len(plan["cases"]):
            findings.append("standard requires exactly 16 Actors in every distinct case")
        if plan.get("ticks",0)<24000:findings.append("standard requires at least 24000 measured ticks")
    elif not (before.get("status")=="OBSERVED" and before.get("clean") is True and before==after and build.get("rebuilt") is True):
        findings.append("source-locked rebuild not demonstrated")
    if not build.get("jar_sha256") or build.get("jar_sha256")!=results.get("jar_sha256"):
        findings.append("JAR identity mismatch or missing")
    if not (plan.get("version")==results.get("version")==build.get("version")):
        findings.append("version mismatch")
    for row in rows:
        c=row["case"];key=(c["actors"],c["repeat"]);issues=[]
        if key in seen or key not in expected:issues.append("duplicate/unplanned case")
        seen.add(key)
        e=row.get("evidence",{})
        if row.get("exit_code")!=0 or e.get("runtime_qualified") is not True:issues.append("runtime window incomplete")
        for k in ("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records"):
            if type(e.get(k)) is not int or e[k]!=0:issues.append(k)
        if e.get("uncertain_effects"):issues.append("uncertain native effects need review")
        if row.get("settlement_evidence",{}).get("diagnostic_error_count")!=0:issues.append("integration evidence incomplete")
        org=row.get("sample_metrics",{}).get("organization",{})
        if not (org.get("status")=="OBSERVED" and org.get("group_workload_matching_samples",0)>0
                and org.get("group_workload_mismatching_samples")==0 and org.get("group_workload_missing_samples")==0):
            issues.append("organization samples not reconciled")
        if modern:
            audit=row.get("integration_audit",{})
            if audit.get("status")!="OBSERVED" or audit.get("errors")!=[] or audit.get("reviews")!=[]:
                issues.append("14I integration receipt audit incomplete or requires review")
        if l_contract:
            control=row.get("tick_control") or {}
            if row.get("world_clock_continuous") is not True or (row.get("field_marker") or {}).get("valid") is not True:
                issues.append("native world-clock or field-start identity incomplete")
            if row.get("tick_mode")!=plan.get("tick_mode") or control.get("mode")!=plan.get("tick_mode") or (plan.get("tick_mode")=="sprint" and control.get("acknowledged") is not True):
                issues.append("tick mode not confirmed by same-run console evidence")
        abilities=e.get("abilities",{})
        cases.append({"actors":key[0],"repeat":key[1],"status":"REVIEW" if issues else "EVIDENCE_READY",
                      "issues":issues,"abilities":abilities,"observed_counts":e.get("counts",{}),
                      "repeated_noop_review":e.get("repeated_noop_review"),"cost":row.get("cost")})
    if seen!=expected:findings.append("missing or extra experiment cases")
    if any(c["status"]!="EVIDENCE_READY" for c in cases):findings.append("one or more cases require review")
    return {"status":"REVIEW_REQUIRED" if findings else "EVIDENCE_READY",
            "findings":findings,"cases":cases,"autonomy_pass":None,"non_regression_pass":None,
            "note":"Evidence readiness only. No proof of autonomous survival, causal service benefit, or non-regression. Compare matched environments and opportunities; missing ability observations are not zero output."}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("suite_dir",type=pathlib.Path);a=p.parse_args()
    try:
        def read(name):return json.loads((a.suite_dir/name).read_text(encoding="utf-8"))
        r=assess(read("suite-plan.json"),read("suite-results.json"),read("build-receipt.json"))
        print(json.dumps(r,indent=2));return 0 if r["status"]=="EVIDENCE_READY" else 2
    except (OSError,ValueError,KeyError,TypeError) as ex:
        print("ACCEPTANCE BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
