#!/usr/bin/env python3
"""AR2-08a minimal real-host experiments. Never launches an existing save."""
import argparse, json, pathlib, queue, subprocess, sys, threading, time, uuid, shutil, re
from build_gate import ROOT, HOST, verify_jar
from playability_suite import preflight, create_fixture
from server_research import VERSION, digest
from facility_task_evidence import analyze as task_evidence
from dependency_evidence import analyze as dependency_evidence
from intent_evidence import analyze as intent_evidence
EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-f-]+) task=\S+ mission=\S+ event=(\S+) ")
TARGET="4 64 0"
STORE="2 64 1"
SCENARIOS={"cx0":(1,1200),"cx4":(2,1200),"cx5":(1,2400)}
def setup_commands(scenario):
    if scenario not in SCENARIOS:raise ValueError("scenario")
    # Controlled terrain only; not an autonomy algorithm or a natural-world benchmark.
    commands=["gamerule doMobSpawning false","gamerule doDaylightCycle false","time set day",
      "fill -8 60 -8 8 62 8 minecraft:stone",
      "fill -8 63 -8 8 63 8 minecraft:grass_block",
      "fill -8 64 -8 8 69 8 minecraft:air"]
    if scenario=="cx4":commands.append("setblock "+STORE+" minecraft:chest[facing=south,type=single]")
    if scenario=="cx5":
        commands.extend(["fill -4 64 2 -4 66 2 minecraft:oak_log",
          "fill -5 67 1 -3 67 3 minecraft:oak_leaves[persistent=false,distance=1]"])
    return commands
def summarize(scenario,lines,token,reason,exit_code):
    prefix=scenario.upper()+"_"
    starts=[];ends=[];stopped=[]
    for line in lines:
        m=EVENT.search(line)
        if m:
            tick,actor,event=m.groups()
            if event==prefix+"INITIALIZED":starts.append((actor,int(tick)))
            elif event==prefix+"FINAL_OBSERVATION":ends.append((actor,int(tick),line))
            elif event in (prefix+"TIMEOUT",prefix+"ABORTED"):stopped.append((actor,event))
    marker=lambda name: any(re.search(r"\[Server\]\s+"+re.escape(token+" "+name)+r"\s*$",l.rstrip()) for l in lines)
    # No acceptance on a trace alone; an independently queried native block must match.
    task=task_evidence(lines);dep=dependency_evidence(lines) if scenario=="cx4" else None;intent=intent_evidence(lines)
    port=task["placement"]
    init=starts[0] if len(starts)==1 else None
    matching=[e for e in ends if init and e[0]==init[0]]
    end_ok=len(matching)==1 and 0<=matching[0][1]-init[1]<=SCENARIOS[scenario][1] and all(dict(re.findall(r"\b([a-z_]+)=([^\s]+)",matching[0][2])).get(k)==value for k,value in {"block":"minecraft:crafting_table","held":"0","registered":"true"}.items())
    errors=task["errors"]+port["diagnostic_errors"]+intent["errors"]+(dep["errors"] if dep else [])
    cooperation=None
    if dep is not None:
        cooperation=any(d["confirmed_cross_member_transfer"] and d["received"]==4 and d["facility_accepted"] for d in dep["dependencies"].values())
    checks={"setup":marker("SETUP_OK"),"one_initialization":bool(init),"requester_final_matches":end_ok,
       "native_table_present":marker("TABLE_PRESENT"),"native_table_absent":marker("TABLE_ABSENT"),
       "one_accepted_effect":len(task["accepted_effects"])==1 and port["registrations"]==1 and not port["missing_receipts"] and not port["confirmed_unregistered"],
       "trace_consistency":not errors,"cross_member_transfer":cooperation,"clean_exit":exit_code==0}
    if not checks["setup"] or not init:status="BLOCKED"
    elif stopped or (matching and checks["native_table_absent"]):status="FAIL"
    elif all(checks[k] for k in ("requester_final_matches","native_table_present","one_accepted_effect","trace_consistency","clean_exit")) and cooperation is not False:
        status="OBSERVED_MATCH_REVIEW_REQUIRED"
    else:status="INCOMPLETE"
    return {"scenario":scenario,"status":status,"reason":reason,"checks":checks,"stopped":stopped,"errors":errors,
      "task_evidence":task,"dependency_evidence":dep,"intent_evidence":intent,"c2":"UNTESTED",
      "note":"Review raw native inventory reads and fixture setup, especially CX5 acquisition/crafting deltas. No automatic full C2 certification."}
def run_case(plan,folder,jar,scenario,java,wall_timeout):
    case=folder/scenario;case.mkdir()
    server=case/"server";fp=create_fixture(plan,server,jar)
    props=server/"server.properties"
    props.write_text(props.read_text().replace("level-type=minecraft:normal","level-type=minecraft:flat"),encoding="ascii")
    token="SKYLYN_FIXTURE_"+uuid.uuid4().hex
    manifest={"version":VERSION,"scenario":scenario,"jar_sha256":digest(jar),"native_sha256":plan["native_sha256"],
      "seed":plan["seed"],"setup_commands":setup_commands(scenario),"token":token,"target":TARGET,"store":STORE if scenario=="cx4" else None,
      "server_properties_sha256":digest(props),"actor_count":SCENARIOS[scenario][0],"fixture_only":True}
    (case/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    cmd=[java,"-Dskylyn.research.snapshot=true","-Dskylyn.research."+scenario+"=true","@user_jvm_args.txt","@"+plan["native"],"nogui"]
    proc=subprocess.Popen(cmd,cwd=server,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,errors="replace",bufsize=1)
    q=queue.Queue()
    def pump():
        for l in proc.stdout:q.put(l)
        q.put(None)
    threading.Thread(target=pump,daemon=True).start()
    def console(command):
        if proc.poll() is not None:raise ValueError("server exited")
        proc.stdin.write(command+"\n");proc.stdin.flush()
    lines=[];actors=set();reason="startup_timeout";stage="STARTUP";deadline=time.monotonic()+240;next_probe=0
    def match(line,name):return re.search(r"\[Server\]\s+"+re.escape(token+" "+name)+r"\s*$",line.rstrip()) is not None
    def observe():
        console("execute in minecraft:overworld if block "+TARGET+" minecraft:crafting_table run say "+token+" TABLE_PRESENT")
        console("execute in minecraft:overworld unless block "+TARGET+" minecraft:crafting_table run say "+token+" TABLE_ABSENT")
        for actor in sorted(actors):console("data get entity "+actor+" SkyLynInventory")
        if scenario=="cx4":console("execute in minecraft:overworld run data get block "+STORE+" Items")
        console("say "+token+" OBSERVATION_DONE")
    with (case/"server.log").open("w",encoding="utf-8") as log:
        try:
            while time.monotonic()<deadline:
                now=time.monotonic()
                if stage=="LOAD" and now>=next_probe:
                    console("execute in minecraft:overworld if loaded -8 64 -8 if loaded -8 64 8 if loaded 8 64 -8 if loaded 8 64 8 run say "+token+" LOADED")
                    next_probe=now+2
                try:line=q.get(timeout=.25)
                except queue.Empty:continue
                if line is None:reason="server_exited";break
                lines.append(line);log.write(line);log.flush()
                if stage=="STARTUP" and "Done (" in line:
                    console("skylyn version")
                    console("execute in minecraft:overworld run forceload add -16 -16 16 16")
                    stage="LOAD";deadline=time.monotonic()+60;reason="chunks_not_loaded"
                elif stage=="LOAD" and match(line,"LOADED"):
                    for command in setup_commands(scenario):console("execute in minecraft:overworld run "+command)
                    condition="execute in minecraft:overworld if block 0 63 0 minecraft:grass_block if block "+TARGET+" minecraft:air"
                    if scenario=="cx4":condition+=" if block "+STORE+" minecraft:chest"
                    if scenario=="cx5":condition+=" if block -4 64 2 minecraft:oak_log if block -4 67 2 minecraft:oak_leaves"
                    console(condition+" run say "+token+" SETUP_OK")
                    stage="SETUP";deadline=time.monotonic()+30;reason="setup_not_confirmed"
                elif stage=="SETUP" and match(line,"SETUP_OK"):
                    console("execute in minecraft:overworld positioned 0 64 0 run skylyn "+scenario+" "+TARGET+(" "+STORE if scenario=="cx4" else ""))
                    stage="RUN";deadline=time.monotonic()+wall_timeout;reason="wall_timeout"
                elif stage=="RUN":
                    m=EVENT.search(line)
                    if m and m[3]=="REGISTER":actors.add(m[2])
                    if m and m[3] in (scenario.upper()+"_FINAL_OBSERVATION",scenario.upper()+"_TIMEOUT",scenario.upper()+"_ABORTED"):
                        # CX4 donor may report first. Wait for requester or both members' terminal events.
                        if m[3].endswith("FINAL_OBSERVATION") and scenario=="cx4":
                            starts=[EVENT.search(l) for l in lines if "event=CX4_INITIALIZED " in l]
                            if starts and m[2]!=starts[0][2]:continue
                        reason=m[3];observe();stage="OBSERVE";deadline=time.monotonic()+20
                elif stage=="OBSERVE" and match(line,"OBSERVATION_DONE"):break
            if stage=="RUN" and proc.poll() is None:
                observe()
                end=time.monotonic()+10
                while time.monotonic()<end:
                    try:l=q.get(timeout=.25)
                    except queue.Empty:continue
                    if l is None:break
                    lines.append(l);log.write(l)
                    if match(l,"OBSERVATION_DONE"):break
        finally:
            if proc.poll() is None:
                try:console("stop");proc.wait(timeout=60)
                except (OSError,ValueError,subprocess.TimeoutExpired):proc.terminate()
            try:proc.wait(timeout=15)
            except subprocess.TimeoutExpired:proc.kill();proc.wait()
            # drain the remaining pipe after termination
            while True:
                try:l=q.get(timeout=.2)
                except queue.Empty:break
                if l is None:break
                lines.append(l);log.write(l)
    result=summarize(scenario,lines,token,reason,proc.returncode)
    (case/"result.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
    return result
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--template",required=True,type=pathlib.Path);p.add_argument("--output",required=True,type=pathlib.Path)
    p.add_argument("--scenario",choices=(*SCENARIOS,"all"),default="all")
    p.add_argument("--execute-disposable-worlds",action="store_true")
    p.add_argument("--java",default="java");p.add_argument("--wall-timeout",type=int,default=300)
    p.add_argument("--heap-gb",type=int,default=4);p.add_argument("--port",type=int,default=25575)
    a=p.parse_args()
    try:
        plan=preflight(a.template,a.output,7142026,2400,a.heap_gb,a.port,1)
        cases=list(SCENARIOS) if a.scenario=="all" else [a.scenario]
        if not a.execute_disposable_worlds:
            print(json.dumps({"plan":plan,"cases":cases,"setup":{x:setup_commands(x) for x in cases}},indent=2));return 0
        if a.wall_timeout<30:raise ValueError("wall timeout")
        java=shutil.which(a.java)
        if not java:raise ValueError("Java unavailable")
        jar=verify_jar(HOST/"build/libs");out=pathlib.Path(plan["output"]);out.mkdir()
        results=[]
        for case in cases:
            print("Running",case,flush=True)
            results.append(run_case(plan,out,jar,case,java,a.wall_timeout))
            (out/"results.json").write_text(json.dumps(results,indent=2),encoding="utf-8")
            if results[-1]["status"]!="OBSERVED_MATCH_REVIEW_REQUIRED":break
        # Keep large disposable worlds out of evidence archives.
        import zipfile
        with zipfile.ZipFile(out/"evidence.zip","w",zipfile.ZIP_DEFLATED) as z:
            for f in [out/"results.json",*(x for c in cases for x in (out/c/"manifest.json",out/c/"result.json",out/c/"server.log"))]:
                if f.is_file():z.write(f,f.relative_to(out).as_posix())
        print(out/"evidence.zip")
        return 0 if len(results)==len(cases) and all(r["status"]=="OBSERVED_MATCH_REVIEW_REQUIRED" for r in results) else 2
    except (OSError,ValueError,subprocess.SubprocessError) as ex:print("MINIMAL SUITE BLOCKED:",ex,file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
