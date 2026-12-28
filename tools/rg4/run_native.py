#!/usr/bin/env python3
"""One fresh server; only spawn, chunk setup and stop are controlled. No actor action commands."""
import argparse, hashlib, json, os, pathlib, queue, re, shutil, subprocess, sys, threading, time, zipfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
import build_gate as bg
import playability_suite as ps
from server_research import digest
try:
    from .verify_technology import PREFIX, IRON, analyze, read_records
except ImportError:
    from verify_technology import PREFIX, IRON, analyze, read_records

SEED=19970823; FOOD=32; RADIUS=64; TICKS=48000
def require(ok,msg):
    if not ok:raise ValueError(msg)
def save(p,data):
    p.write_text(json.dumps(data,sort_keys=True,indent=2,ensure_ascii=False)+"\n",encoding="utf-8")
def launch_plan(a):
    # Must be the clean worktree which produced the receipt/JAR.
    identity=bg.source_identity();inputs=bg.source_fingerprint()
    bg.require_clean(identity)
    receipt=json.loads(a.receipt.read_text(encoding="utf-8"))
    require(all(receipt.get(k)=="PASS" for k in ("core","python","host_build","jar")) and receipt.get("rebuilt") is True,"full fresh build gate required")
    require(receipt.get("source_before")==receipt.get("source_after")==identity and receipt.get("inputs_before")==receipt.get("inputs_after")==inputs,"source/input drift")
    jar=bg.verify_jar(bg.HOST/"build/libs").resolve()
    require(jar==a.jar.resolve() and digest(jar)==receipt.get("jar_sha256")==a.jar_sha256,"JAR identity mismatch")
    with zipfile.ZipFile(jar) as z:
        require(all(x in z.namelist() for x in ("skylyn/minecraft/core/TechnologyProgress.class","skylyn/minecraft/host/TechChainTrace.class")),"not RG4 assembled candidate")
    require(not a.output.exists() and not a.output.is_symlink(),"output must not exist")
    require(not a.output.resolve().is_relative_to(bg.ROOT) and not a.output.resolve().is_relative_to(a.template.resolve()),"output must be independent of source and template")
    require(not any(os.environ.get(k) for k in ("JAVA_TOOL_OPTIONS","_JAVA_OPTIONS","JDK_JAVA_OPTIONS")),"clean Java options required")
    java=shutil.which(a.java)
    require(java is not None,"Java not available")
    plan=ps.preflight(a.template,a.output,SEED,TICKS,4,a.port,1,actor_counts="1",world_spawn=True)
    plan.update({"work_radius":RADIUS,"profile":"technology","initial_food":FOOD,"screen":"RG4_A_TARGETED",
                 "source":identity,"inputs":inputs,"receipt_sha256":digest(a.receipt),"jar_sha256":digest(jar),
                 "jar":str(jar),"java":str(pathlib.Path(java).resolve()),"java_sha256":digest(pathlib.Path(java).resolve()),
                 "java_version":subprocess.run([java,"-version"],capture_output=True,text=True,check=True).stderr,
                 "tools":{p.name:digest(p) for p in pathlib.Path(__file__).parent.glob("*.py")},
                 "startup_timeout_s":300,"wall_timeout_s":3600,"retry":False})
    return plan,jar

def run(a,plan,jar):
    out=a.output.resolve();out.mkdir(parents=True,exist_ok=False);save(out/"plan.json",plan)
    shutil.copyfile(a.receipt,out/"build-receipt.json")
    folder=out/"server"
    settings=ps.create_fixture(plan,folder,jar);save(out/"fixture-fingerprint.json",settings)
    # Flags only enable observations + explicitly authorized food kit (no tools/blocks/ore).
    cmd=[plan["java"],"-Dskylyn.research.snapshot=true","-Dskylyn.research.techchain=true",
         f"-Dskylyn.research.techchain.initial_food={FOOD}","@user_jvm_args.txt","@"+plan["native"],"nogui"]
    save(out/"launch.json",{"argv":cmd,"cwd":str(folder),"jar_sha256":digest(jar)})
    proc=subprocess.Popen(cmd,cwd=folder,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,
                          encoding="utf-8",errors="replace",bufsize=1)
    q=queue.Queue()
    def pump():
        try:
            for line in proc.stdout:q.put(line)
        finally:q.put(None)
    reader=threading.Thread(target=pump);reader.start()
    writes=[];stop_attempts=[];spawn_count=0;start_tick=None;equipped=False;last_world=None;anchor=None;forced=None
    reason="STARTUP_TIMEOUT";start_deadline=time.monotonic()+300;deadline=start_deadline;started=False;done=False
    def console(command):
        require(proc.poll() is None,"server stopped before command")
        proc.stdin.write(command+"\n");proc.stdin.flush()
        writes.append(command)
        with (out/"console-commands.jsonl").open("a",encoding="utf-8") as f:f.write(json.dumps({"command":command,"written":True})+"\n")
    def stop():
        if proc.poll() is not None:return
        if forced:
            try:console("execute in minecraft:overworld run forceload remove "+forced)
            except (OSError,ValueError):pass
        try:console("stop");stop_attempts.append("stop_sent")
        except (OSError,ValueError):stop_attempts.append("stop_failed")
    try:
        with (out/"server.log").open("w",encoding="utf-8") as log, (out/"measurement.log").open("w",encoding="utf-8") as measured:
            spawn_deadline=None;spawn_at=None;origin_deadline=None
            while time.monotonic()<deadline:
                if spawn_at is not None and time.monotonic()>=spawn_at:
                    x,y,z=anchor
                    console(f"execute in minecraft:overworld positioned {x+.5} 0 {z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival 1 technology {RADIUS}")
                    spawn_at=None;spawn_count+=1;spawn_deadline=time.monotonic()+120
                if origin_deadline is not None and anchor is None and time.monotonic()>origin_deadline:reason="ORIGIN_TIMEOUT";break
                if spawn_deadline is not None and start_tick is None and time.monotonic()>spawn_deadline:reason="SPAWN_TIMEOUT";break
                try:line=q.get(timeout=.25)
                except queue.Empty:continue
                if line is None:reason="SERVER_EXITED";break
                log.write(line);measured.write(line)
                if not started and "Done (" in line:
                    started=True;reason="WALL_TIMEOUT";deadline=time.monotonic()+3600
                    console("skylyn version");console("execute in minecraft:overworld run skylyn field_origin");origin_deadline=time.monotonic()+60
                if anchor is None:
                    m=re.search(r"SKYLYN_FIELD_ORIGIN x=(-?\d+) y=(-?\d+) z=(-?\d+)",line)
                    if m:
                        anchor=tuple(map(int,m.groups()));x,y,z=anchor
                        forced=f"{x-80} {z-80} {x+80} {z+80}"
                        console("execute in minecraft:overworld run forceload add "+forced)
                        spawn_at=time.monotonic()+5
                if PREFIX in line:
                    e=json.loads(line.split(PREFIX,1)[1]);kind=e["event"];last_world=e["world_tick"]
                    if kind=="START":
                        require(start_tick is None and spawn_count==1,"multiple or unexpected start")
                        start_tick=last_world
                    if kind=="DEATH":reason="DEATH";break
                    if kind=="EQUIP_IRON":equipped=True
                    if kind=="SAMPLE" and equipped and (e.get("after") or {}).get("equipment",{}).get("MAINHAND",{}).get("item")==IRON:
                        reason="FIRST_PHYSICAL_IRON_EQUIPPED_SAMPLE";break
                    if start_tick is not None and last_world-start_tick>=TICKS:
                        reason="BUDGET_REACHED";break
                if "SKYLYN_RG4_TRACE_ERROR" in line:reason="TRACE_ERROR";break
            measured.flush();log.flush()
    except (KeyboardInterrupt,ValueError,KeyError,TypeError,OSError) as ex:reason="RUN_ERROR:"+str(ex)
    finally:
        stop()
        try:proc.wait(timeout=60)
        except subprocess.TimeoutExpired:
            proc.terminate();stop_attempts.append("terminate_owned")
            try:proc.wait(timeout=15)
            except subprocess.TimeoutExpired:proc.kill();stop_attempts.append("kill_owned");proc.wait()
        reader.join(timeout=20)
        with (out/"server.log").open("a",encoding="utf-8") as log:
            while True:
                try:line=q.get_nowait()
                except queue.Empty:break
                if line is not None:log.write(line)
        meta={"reason":reason,"pid":proc.pid,"process_exited":proc.poll() is not None,"reader_joined":not reader.is_alive(),
              "exit_code":proc.returncode,"start_world_tick":start_tick,"end_world_tick":last_world,"spawn_count":spawn_count,
              "world_spawn":anchor,"stop_attempts":stop_attempts,"commands":writes,"server_log_sha256":digest(out/"server.log"),
              "measurement_log_sha256":digest(out/"measurement.log"),"console_sha256":digest(out/"console-commands.jsonl") if (out/"console-commands.jsonl").exists() else None}
        save(out/"meta.json",meta)
    report=replay_result(out)
    save(out/"result.json",report);print(report["status"],report["missing"],report["issues"])
    return 0 if report["status"]=="RG4_PHYSICAL_CHAIN_OBSERVED" else 2

def replay_result(out):
    """Recompute solely from saved measurement/raw logs and bound run metadata."""
    plan=json.loads((out/"plan.json").read_text(encoding="utf-8"))
    meta=json.loads((out/"meta.json").read_text(encoding="utf-8"))
    receipt=json.loads((out/"build-receipt.json").read_text(encoding="utf-8"))
    records,errors=read_records(out/"measurement.log");report=analyze(records)
    full,full_errors=read_records(out/"server.log")
    issues=report["issues"];issues.extend(errors+full_errors)
    def check(ok,msg):
        if not ok:issues.append(msg)
    check(plan.get("seed")==SEED and plan.get("ticks")==TICKS and plan.get("initial_food")==FOOD and plan.get("work_radius")==RADIUS and plan.get("profile")=="technology","plan constants differ")
    check(plan.get("receipt_sha256")==digest(out/"build-receipt.json") and receipt.get("jar_sha256")==plan.get("jar_sha256")
          and receipt.get("source_before")==receipt.get("source_after")==plan.get("source")
          and receipt.get("inputs_before")==receipt.get("inputs_after")==plan.get("inputs")
          and receipt.get("rebuilt") is True and all(receipt.get(k)=="PASS" for k in ("core","python","host_build","jar")),"receipt binding invalid")
    for name,field in (("server.log","server_log_sha256"),("measurement.log","measurement_log_sha256"),("console-commands.jsonl","console_sha256")):
        check((out/name).is_file() and digest(out/name)==meta.get(field),"raw hash mismatch: "+name)
    # Measurement is the exact raw prefix, not a filtered or synthesized event stream.
    with (out/"measurement.log").open("rb") as m,(out/"server.log").open("rb") as raw:
        while True:
            chunk=m.read(1024*1024)
            if not chunk:break
            if raw.read(len(chunk))!=chunk:issues.append("measurement not raw prefix");break
    if any(e["event"]=="DEATH" for e in full):issues.append("death in raw server lifetime")
    check(meta.get("process_exited") is True and meta.get("reader_joined") is True and meta.get("exit_code")==0
          and meta.get("stop_attempts")==["stop_sent"] and meta.get("spawn_count")==1,"lifecycle not clean")
    raw_text=(out/"server.log").read_text(encoding="utf-8")
    check("Stopping the server" in raw_text and "Stopping server" in raw_text,"missing native stop acknowledgement")
    if records:
        check(meta.get("start_world_tick")==records[0]["world_tick"] and meta.get("end_world_tick")==records[-1]["world_tick"],"measurement boundary mismatch")
    anchor=meta.get("world_spawn")
    commands=[]
    if (out/"console-commands.jsonl").is_file():
        for line in (out/"console-commands.jsonl").read_text(encoding="utf-8").splitlines():
            row=json.loads(line);check(row.get("written") is True,"unconfirmed console write");commands.append(row.get("command"))
    if isinstance(anchor,list) and len(anchor)==3 and all(type(v) is int for v in anchor):
        x,y,z=anchor
        coord=f"{x-80} {z-80} {x+80} {z+80}"
        expected=["skylyn version","execute in minecraft:overworld run skylyn field_origin",
                  "execute in minecraft:overworld run forceload add "+coord,
                  f"execute in minecraft:overworld positioned {x+.5} 0 {z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival 1 technology {RADIUS}",
                  "execute in minecraft:overworld run forceload remove "+coord,"stop"]
        check(commands==expected==meta.get("commands"),"unexpected console command sequence")
        if records:
            p=records[0]["after"]["pos"];check(abs(p[0]-x)<=8 and abs(p[2]-z)<=8,"initial actor differs from native origin")
    else:issues.append("missing origin")
    if meta.get("reason")!="FIRST_PHYSICAL_IRON_EQUIPPED_SAMPLE":report["missing"].append("first_equipped_stop")
    if issues:report["status"]="RG4_EVIDENCE_REFUSED"
    elif report["missing"]:report["status"]="RG4_CHAIN_NOT_OBSERVED"
    report["measurement_sha256"]=meta.get("measurement_log_sha256");report["raw_sha256"]=meta.get("server_log_sha256")
    report["plan_sha256"]=digest(out/"plan.json");report["receipt_sha256"]=plan.get("receipt_sha256")
    report["jar_sha256"]=plan.get("jar_sha256");report["meta_sha256"]=digest(out/"meta.json")
    return report

def main():
    if len(sys.argv)>1 and sys.argv[1]=="replay":
        p=argparse.ArgumentParser(description="Independent RG4 evidence replay")
        p.add_argument("replay");p.add_argument("--run",required=True,type=pathlib.Path);p.add_argument("--out",required=True,type=pathlib.Path)
        a=p.parse_args()
        if a.out.exists():p.error("replay output exists")
        try:
            report=replay_result(a.run);save(a.out,report)
            print(report["status"])
            return 0 if report["status"]=="RG4_PHYSICAL_CHAIN_OBSERVED" else 2
        except (ValueError,OSError,KeyError,TypeError) as ex:
            print("RG4 REPLAY REFUSED:",ex,file=sys.stderr);return 2
    p=argparse.ArgumentParser(description=__doc__)
    for name in ("template","output","receipt","jar"):p.add_argument("--"+name,type=pathlib.Path,required=True)
    p.add_argument("--jar-sha256",required=True);p.add_argument("--java",default="java");p.add_argument("--port",type=int,default=25576)
    p.add_argument("--execute",action="store_true",help="Explicitly authorize one fresh world")
    a=p.parse_args()
    try:
        plan,jar=launch_plan(a)
        if not a.execute:print(json.dumps(plan,indent=2));return 0
        return run(a,plan,jar)
    except (ValueError,OSError,KeyError,subprocess.SubprocessError) as ex:
        print("RG4 STOP:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
