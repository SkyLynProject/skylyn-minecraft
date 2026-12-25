#!/usr/bin/env python3
"""Package a disposable S01 suite after execution, including interrupted runs.

No recursive copy of game instances, world saves, libraries or nested archives.
A matching recorded build hash is evidence of identity, not an autonomy pass.
"""
import argparse, hashlib, json, pathlib, tempfile, zipfile
from s01_field_review import load, review

def digest(data):
    return hashlib.sha256(data).hexdigest()

def json_bytes(value):
    return (json.dumps(value,ensure_ascii=False,indent=2)+"\n").encode("utf-8")

def read_json(path):
    if not path.is_file() or path.is_symlink():return {}
    try:
        value=json.loads(path.read_text(encoding="utf-8"))
        return value if isinstance(value,dict) else {}
    except (OSError,ValueError,UnicodeError):
        # The raw malformed file is still archived; identity stays unverified.
        return {}

def run_identity(receipt,manifest):
    hashes=[m.get("sha256") for m in manifest.get("mods",[]) if m.get("skylyn") is True]
    expected=receipt.get("jar_sha256")
    observed=hashes[0] if len(hashes)==1 else None
    if not expected or not observed:
        status="UNVERIFIED"
    elif expected!=observed or receipt.get("version")!=manifest.get("version"):
        status="MISMATCH"
    else:
        status="MATCHED_RECORDED_HASH"
    return {"status":status,"build_jar_sha256":expected,"run_jar_sha256":observed,
            "build_version":receipt.get("version"),"run_version":manifest.get("version"),
            "rebuilt":receipt.get("rebuilt"),"source_inputs":receipt.get("inputs_before"),
            "source_inputs_unchanged":bool(receipt.get("inputs_before")) and receipt.get("inputs_before")==receipt.get("inputs_after")}

def export_suite(suite,output,replace=False):
    suite=pathlib.Path(suite).resolve();output=pathlib.Path(output).resolve()
    if not (suite/"suite-plan.json").is_file() and not (suite/"build-receipt.json").is_file():
        raise ValueError("Not a recognized suite directory")
    if output.exists() and not replace:raise FileExistsError(output)
    files={};runs=[]
    def add(name,data):
        if name in files:raise ValueError("duplicate archive entry: "+name)
        files[name]=data
    for name in ("suite-plan.json","suite-results.json","build.log","build-receipt.json","acceptance-review.json"):
        p=suite/name
        if p.is_file() and not p.is_symlink():add(name,p.read_bytes())
    receipt=read_json(suite/"build-receipt.json")
    plan=read_json(suite/"suite-plan.json")
    for folder in sorted((suite/"runs").glob("*/*")):
        if not folder.is_dir() or folder.is_symlink() or not folder.resolve().is_relative_to(suite):continue
        prefix=folder.relative_to(suite).as_posix()+"/"
        row={"path":prefix,"identity":run_identity(receipt,read_json(folder/"manifest.json"))}
        for name in ("manifest.json","summary.json","playability.json","console-commands.jsonl","fixture-settings.json"):
            p=folder/name
            if p.is_file() and not p.is_symlink():add(prefix+name,p.read_bytes())
        raw=folder/"server.log"
        if raw.is_file() and not raw.is_symlink():
            data=raw.read_bytes();add(prefix+"server.log",data)
            # Preserve exact source lines in server.log, including malformed
            # diagnostics. Derive one JSONL per record type without copies of logs.
            lines=data.decode("utf-8",errors="replace").splitlines()
            for marker,name in (("SKYLYN_STATE ","state.jsonl"),("SKYLYN_EFFECT ","effects.jsonl")):
                extracted=[l.split(marker,1)[1] for l in lines if marker in l]
                add(prefix+name,("\n".join(extracted)+("\n" if extracted else "")).encode("utf-8"))
            try:
                run=load(raw,data=data);ticks=min(run["elapsed"],int(plan.get("ticks",24000)))
                triage=review(run,ticks)
                add(prefix+"field-review.json",json_bytes(triage))
                row.update({"status":"OBSERVED_NOT_ACCEPTANCE","elapsed":ticks,
                            "work_time":triage["work_time"],"native_effect_records":triage["native_effect_records"],
                            "survival":triage["survival"],"logistics":triage["logistics"],"mining":triage["mining"],"organization":triage["organization"],"measurement":triage["measurement"],
                            "expected_actor_ticks":triage["expected_actor_ticks"],"unknown_actor_ticks":triage["unknown_actor_ticks"],
                            "acquisition_lower_bound":triage["observed_acquisition_gain_lower_bound"],"evidence_errors":triage["evidence_error_count"]})
            except (OSError,ValueError,KeyError,TypeError) as exc:
                row.update({"status":"INCOMPLETE","reason":str(exc)})
        else:
            row.update({"status":"INCOMPLETE","reason":"Missing server.log"})
        runs.append(row)
    manifest={"schema":1,"mode":"S01_FIELD_EXPORT_NOT_ACCEPTANCE","runs":runs,
              "suite_version":plan.get("version"),"planned_ticks":plan.get("ticks"),"tick_mode":plan.get("tick_mode","unknown"),
              "note":"Raw log and derived JSONL only. Missing/partial evidence remains missing. Build hash identity and behavior are independent."}
    add("FIELD_MANIFEST.json",json_bytes(manifest))
    report=["# S01 实机证据自动交付","", "自动整理原始证据，不宣称自治通过。"]
    if not runs:report.append("\n未取得实机运行目录，仅保留构建及现有记录。")
    for row in runs:
        report.extend(["", "## "+row["path"],"构建身份："+row["identity"]["status"],
                       "证据状态："+row["status"]])
        if "elapsed" in row:
            total=sum(row["work_time"].values())
            active=row["work_time"].get("ACTIVE_TASK",0)
            report.append(f"观察时间：{row['elapsed']} ticks；活动任务占已记录计数 {100*active/total:.2f}%（不等于有效工作率）。" if total else "工作时间缺测。")
            m=row["measurement"]
            report.append(f"实测窗口：server {m['server_start']}→{m['server_end']}，时钟来源 {m['clock_source']}，世界时钟差异 {m['world_clock_mismatch_count']}；加速模式见 manifest 与 console-commands。")
            report.append(f"未被累计工作差值覆盖的 Actor-ticks：{row['unknown_actor_ticks']}/{row['expected_actor_ticks']}；不能将未知量视为有效工作。")
            report.append(f"独立采集库存下界：{row['acquisition_lower_bound']}；不以任务数量替代物资产出。真实进食增量见 field-review.json 的 survival。")
            logistics=row["logistics"]
            report.append(f"匹配实际库存变化的普通仓储转移：{logistics['matched_normal_transfers']}；120 ticks内反向转移线索：{logistics['reversal_leads_within_120_ticks']}（不是自动判定浪费）。")
            mining=row["mining"]
            report.append(f"绑定实际任务的矿物方块破坏：{mining['bound_mineral_cuts']}；土层破坏：{mining['bound_soil_cuts']}；确认矿物任务库存增量：{mining['confirmed_mineral_task_inventory_gain']}（几何、掉落与库存分开）。")
            org=row["organization"]
            report.append(f"组织：{org['blocked_releases']} 次阻塞释放、{org['paired_next_assignments']} 对后续分派、{org['short_return_cycle_leads_600_ticks']} 个短回切线索（须人工核对）；替代复核状态 {org['replacement_recheck_status']}。")
        else:report.append(row.get("reason","未知原因"))
    add("REPORT.zh.md",("\n".join(report)+"\n").encode("utf-8"))
    add("SHA256SUMS.txt",("".join(f"{digest(data)}  {name}\n" for name,data in sorted(files.items()))).encode("utf-8"))
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent,prefix=".s01-field-") as temp:
        tmp=pathlib.Path(temp)/"evidence.zip"
        with zipfile.ZipFile(tmp,"w",zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            for name,data in sorted(files.items()):z.writestr(name,data)
        with zipfile.ZipFile(tmp) as z:
            if z.testzip() is not None:raise ValueError("ZIP integrity failure")
        if output.exists() and not replace:raise FileExistsError(output)
        tmp.replace(output)
    return output

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--suite",type=pathlib.Path,required=True)
    ap.add_argument("--output",type=pathlib.Path)
    a=ap.parse_args()
    output=a.output or a.suite/"s01-field.zip"
    try:print("Evidence ZIP:",export_suite(a.suite,output))
    except (OSError,ValueError,KeyError,TypeError) as exc:ap.error(str(exc))
if __name__=="__main__":main()
