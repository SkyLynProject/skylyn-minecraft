#!/usr/bin/env python3
"""Independent Food P0 native fixture. No canonical suite or Java changes.
Uses an isolated flat world, verified mature bushes, ordinary FULL Actors.
"""
import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
import uuid
import zipfile

from build_gate import ROOT, HOST, verify_jar, source_fingerprint, source_identity
from playability_suite import preflight, create_fixture
from research_matrix import fingerprint
from server_research import (VERSION, EVENT, PERF, TickSprint, digest, experiment_gate,
                             field_marker_check)
from state_evidence import summarize
from playability_evidence import PREFIX, classify, parse_effect, screen

Y = 64
TICKS = 6000
BERRY = "minecraft:sweet_berries"
BUSH = "minecraft:sweet_berry_bush[age=3]"
SPAWN_SITES = [(0,Y,0),(-2,Y,-2),(0,Y,-2),(2,Y,-2)]
SITES = sorted(
    {(x,Y,z) for x in (-3,-1,1,3) for z in (-3,-1,1,3) if max(abs(x),abs(z)) == 3}
    | {(x,Y,z) for x in (-5,5) for z in (-2,0,2)}
    | {(x,Y,z) for z in (-5,5) for x in (-2,0,2)}
)
FLAT = {"biome": "minecraft:plains",
        "layers": [{"block":"minecraft:bedrock","height":1},
                   {"block":"minecraft:stone","height":123},
                   {"block":"minecraft:dirt","height":3},
                   {"block":"minecraft:grass_block","height":1}],
        "structure_overrides": []}
LOAD = "execute in minecraft:overworld run forceload add -32 -32 32 32"
UNLOAD = "execute in minecraft:overworld run forceload remove -32 -32 32 32"

def write_json(path, obj):
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")

def xyz(p):
    return " ".join(map(str, p))

def ground_check(p, block="minecraft:air"):
    x,y,z=p
    return (f"if block {x} {y-1} {z} minecraft:grass_block "
            f"if block {xyz(p)} {block} if block {x} {y+1} {z} minecraft:air")

def adjacent_stand(p):
    x,y,z=p
    if abs(x)>=abs(z):
        return (x-(1 if x>0 else -1),y,z)
    return (x,y,z-(1 if z>0 else -1))

def say_check(condition, token, name):
    return f"execute in minecraft:overworld {condition} run say {token} {name}"

def marker(line, token, name):
    return bool(re.search(r"\[Server\]\s+"+re.escape(token+" "+name)+r"\s*$",line.rstrip()))

def spawn_command(n):
    if n not in (1,4):
        raise ValueError("fixture supports 1 or 4 actors")
    return f"execute in minecraft:overworld positioned 0.5 {Y} 0.5 rotated 0 0 run skylyn spawn_survival {n} full 24"

def setup_plan(n, token):
    checks = [(f"PRE_{i}",p) for i,p in enumerate(SITES)] + [
              (f"SPAWN_{i}",p) for i,p in enumerate(SPAWN_SITES[:n])]
    post = [(f"POST_{i}",p) for i,p in enumerate(SITES)]
    return {
        "load_probe": say_check(" ".join(
            f"if loaded {x} {Y} {z}" for x in (-8,0,8) for z in (-8,0,8)),token,"LOADED"),
        "pre": [say_check(ground_check(p),token,k) for k,p in checks],
        "pre_markers":[k for k,p in checks],
        "place": [f"execute in minecraft:overworld {ground_check(p)} run setblock {xyz(p)} {BUSH}" for p in SITES],
        "post": [say_check(ground_check(p,BUSH)+" "+ground_check(adjacent_stand(p)),token,k) for k,p in post],
        "post_markers":[k for k,p in post],
        "spawn": spawn_command(n),
    }

def setup_properties(server):
    p=server/"server.properties"
    text=p.read_text(encoding="ascii")
    if text.count("level-type=minecraft:normal") != 1:
        raise ValueError("unexpected base fixture level-type")
    text=text.replace("level-type=minecraft:normal","level-type=minecraft:flat")
    text+="generate-structures=false\n"+"generator-settings="+json.dumps(FLAT,separators=(",",":"))+"\n"
    p.write_text(text,encoding="ascii")

def checked_build(receipt_path):
    r=json.loads(receipt_path.read_text(encoding="utf-8"))
    jar=verify_jar(HOST/"build/libs")
    if (r.get("version")!=VERSION or r.get("rebuilt") is not True
            or any(r.get(k)!="PASS" for k in ("core","python","host_build","jar"))
            or r.get("jar_sha256")!=digest(jar)
            or r.get("inputs_before")!=r.get("inputs_after")
            or r.get("inputs_after")!=source_fingerprint()
            or r.get("source_before")!=r.get("source_after")
            or r.get("source_after")!=source_identity()
            or r.get("source_after",{}).get("clean") is not True):
        raise ValueError("Need clean source-locked full build receipt for current sources and JAR")
    return jar,r

def fields(s):
    return dict(re.findall(r"\b(\w+)=(\S+)",s))

def task_evidence(lines, manifest, gate, token, world_offset=None):
    """Separate mechanism witness (spawn..end) from measured PERF window.
    Require matching decision, terminal, task-boundary observation, and seeded site.
    """
    n=manifest["actors"]
    sp=setup_plan(n,token)
    starts=[i for i,l in enumerate(lines) if "SKYLYN_FIELD_START " in l]
    ends=[i for i,l in enumerate(lines) if (m:=PERF.search(l))
          and int(m.group(1))==gate.get("end_server_tick")]
    expected=["LOADED"]+sp["pre_markers"]+sp["post_markers"]
    earlier=lines[:starts[0]] if starts else lines
    setup_ok=all(any(marker(l,token,k) for l in earlier) for k in expected)
    if len(starts)!=1 or len(ends)!=1 or starts[0]>=ends[0]:
        return {"errors":["missing or ambiguous spawn/end boundary"],"setup_confirmed":setup_ok,
                "acquires":[],"eats":[],"chain_actors":[],"events":{}}
    begin,end=starts[0],ends[0]
    mark=fields(lines[begin].split("SKYLYN_FIELD_START ",1)[1])
    origin=re.search(r"\borigin=(-?\d+),\s*(-?\d+),\s*(-?\d+)",lines[begin])
    errors=[]
    if not origin or tuple(map(int,origin.groups()))!=(0,Y,0):
        errors.append("spawn origin differs from fixture")
    begin_server=int(mark["server_tick"]);begin_world=int(mark["world_tick"])
    start_server=gate["start_server_tick"];end_server=gate["end_server_tick"]
    if not begin_server<=start_server<=end_server:
        errors.append("spawn/measurement clock ordering")
    # The actual state/perf clocks provide the measured offset. The command marker
    # can occur in another tick phase; compare the two effect-boundary offsets.
    roster=set(gate["registered"]); groups=defaultdict(set)
    decisions=defaultdict(list);terminals=defaultdict(list);receipts={}
    counts=Counter();foods=[];blocked=[]
    for idx in range(begin,end+1):
        line=lines[idx]
        if "SKYLYN_EFFECT_ERROR" in line:
            errors.append(f"effect capture error at {idx+1}")
        m=EVENT.search(line)
        if m and m.group(2) in roster:
            wt,actor,task,_,event,detail=m.groups();f=fields(detail)
            if event=="REGISTER":groups[actor].add(f.get("group"))
            key=(actor,task)
            if event=="DECISION" and f.get("kind") in ("ACQUIRE_FOOD","EAT"):
                decisions[key].append((idx+1,f["kind"],int(wt)))
                counts["DECISION:"+f["kind"]]+=1
            if event in ("EFFECT_OBSERVED","TASK_BLOCKED") and f.get("kind") in ("ACQUIRE_FOOD","EAT"):
                terminals[key].append((idx+1,event,detail,int(wt)))
                counts[event+":"+f["kind"]]+=1
                if event=="TASK_BLOCKED":
                    blocked.append({"line":idx+1,"actor":actor,"task":task,"detail":detail})
            if (event=="SURVEY_RESOURCE_DISCOVERY" and f.get("topic")=="FOOD"
                    or event in ("RESOURCE_SOURCE_ADOPTED","SHARED_RESOURCE_ADMITTED") and f.get("item")==BERRY
                    or event=="EXPEDITION_RESOURCE_RECHECK" and f.get("kind")=="food"
                    or event=="OPPORTUNITY_OBSERVED" and f.get("role")=="food"):
                foods.append({"line":idx+1,"actor":actor,"event":event,"detail":detail})
        if PREFIX in line:
            try:
                r=parse_effect(line)
                if r["kind"] not in ("ACQUIRE_FOOD","EAT"):
                    continue
                key=(r["actor"],r["task"])
                if key in receipts:raise ValueError("duplicate food effect")
                receipts[key]=(idx+1,r)
            except (ValueError,KeyError,TypeError,OverflowError) as ex:
                errors.append(f"bad effect row {idx+1}: {ex}")
    acquires=[];eats=[];matches=[]
    for key,(ln,r) in receipts.items():
        try:
            b,a=r["before"],r["after"]
            if r["actor"] not in roster or groups[r["actor"]]!= {r["group"]}:
                raise ValueError("effect identity mismatch")
            if not begin_server<=b["server_tick"]<=a["server_tick"]<=end_server:
                raise ValueError("effect outside spawn/end")
            offset=b["world_tick"]-b["server_tick"]
            if offset!=a["world_tick"]-a["server_tick"] or (world_offset is not None and offset!=world_offset):
                raise ValueError("effect clock offset changed/mismatch")
            ds=decisions[key]; ts=terminals[key]
            if len(ds)!=1 or ds[0][1]!=r["kind"] or ds[0][2]!=b["world_tick"] or ds[0][0]>=ln:
                raise ValueError("decision mismatch")
            if len(ts)!=1 or r["outcome"]+" kind="+r["kind"] not in ts[0][2] or ts[0][3]!=a["world_tick"] or ts[0][0]<=ds[0][0]:
                raise ValueError("terminal mismatch")
            if ts[0][1]!=("EFFECT_OBSERVED" if r["reported_ok"] else "TASK_BLOCKED"):
                raise ValueError("terminal status mismatch")
            matches.append(key)
            hits=classify(r)
            row={"actor":r["actor"],"task":r["task"],"line":ln,
                 "decision_line":ds[0][0],"terminal_line":ts[0][0],
                 "before_tick":b["server_tick"],"after_tick":a["server_tick"],
                 "phase":"PRE_BASELINE_OR_CROSSING" if b["server_tick"]<=start_server else "MEASURED",
                 "before_world_tick":b["world_tick"],"after_world_tick":a["world_tick"],
                 "before_berries":b["stock"].get(BERRY,0),"after_berries":a["stock"].get(BERRY,0)}
            if ("food_acquire" in hits and r.get("item")==BERRY
                    and tuple(b["site"]) in set(SITES)):
                acquires.append({**row,"site":b["site"],"before_age":b["berry_age"],
                                 "after_age":a["berry_age"],
                                 "berry_gain":a["stock"].get(BERRY,0)-b["stock"].get(BERRY,0)})
            if "nutrition" in hits and r.get("item")==BERRY:
                eats.append({**row,"hunger_before":b["hunger"],"hunger_after":a["hunger"],
                             "hunger_gain":a["hunger"]-b["hunger"]})
        except (ValueError,KeyError,TypeError,OverflowError) as ex:
            errors.append(f"food effect line {ln}: {ex}")
    for key in terminals.keys()-set(matches):
        errors.append(f"missing matched boundary for food terminal {key}")
    pairs=[]
    for eat in eats:
        prior=[a for a in acquires if a["actor"]==eat["actor"] and
               (a["after_tick"],a["line"]) < (eat["before_tick"],eat["decision_line"])]
        if prior:
            acq=max(prior,key=lambda a:(a["after_tick"],a["line"]))
            pairs.append({"actor":eat["actor"],"acquire_task":acq["task"],
                          "eat_task":eat["task"],"acquire_line":acq["line"],"eat_line":eat["line"]})
    return {"setup_confirmed":setup_ok,"errors":errors,"events":dict(counts),
            "food_source_witnesses":foods,"blocked":blocked,
            "acquires":acquires,"eats":eats,"ordered_actor_pairs":pairs,
            "chain_actors":sorted({p["actor"] for p in pairs}),
            "eat_actors":sorted({e["actor"] for e in eats}),
            "right_censored_food_decisions":len(set(decisions)-set(terminals)),
            "spawn_server_tick":begin_server,"spawn_world_tick":begin_world,
            "note":"Same actor ordered task effects, not proof of exact berry unit provenance across intervening transfers. Pre-baseline witnesses are marked and not counted as measured-window acceptance."}

def classify_result(gate,state,field,control,evidence,commands_ok,strict=None):
    strict_ok = (strict is None or (strict["runtime_qualified"] and not any(
        strict[k] for k in ("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records"))))
    valid=(gate["runtime_window_pass"] and gate["death_free"] and state["state_coverage_pass"]
           and state["world_clock_continuous"] and field["valid"] and control["acknowledged"]
           and not control["error"] and commands_ok and strict_ok)
    if not evidence["setup_confirmed"]:
        return "BLOCKED_SETUP"
    if not valid or evidence["errors"]:
        return "INCOMPLETE_EVIDENCE"
    if evidence["chain_actors"]:
        return "FOOD_CHAIN_OBSERVED"
    if evidence["acquires"]:
        return "FOOD_ACQUIRE_ONLY_OR_UNLINKED_EAT"
    if evidence["eats"]:
        return "NUTRITION_OBSERVED_ACQUISITION_UNATTRIBUTED"
    if evidence["events"].get("DECISION:ACQUIRE_FOOD"):
        return "FOOD_ACQUIRE_DECIDED_NO_CONFIRMED_GAIN"
    if evidence.get("food_source_witnesses"):
        return "FOOD_SOURCE_WITNESS_NO_ACQUIRE_DECISION"
    return "NO_LOGGED_FOOD_SOURCE_WITNESS"

def run_case(out,server,plan,java,wall_timeout):
    token="SKYLYN_FOOD_FIXTURE_"+uuid.uuid4().hex
    n=plan["cases"][0]["actors"];sp=setup_plan(n,token)
    mods=fingerprint(server)
    manifest={"version":VERSION,"scenario":"FOOD_P0_MATURE_BERRY","fixture_only":True,
              "actors":n,"profile":"full","planned_ticks":TICKS,"work_radius":24,"origin":[0,0],
              "origin_xyz":[0,Y,0],"origin_mode":"coordinates","snapshot_enabled":True,
              "sample_interval_ticks":100,"tick_mode":"sprint","token":token,
              "berry_sites":[list(p) for p in SITES],"generator_settings":FLAT,
              "server":str(server),"java":java,"native_args":plan["native"],"mods":mods["mods"],
              "seed":plan["seed"],"native_args_sha256":mods["native_args_sha256"],
              "server_properties_sha256":mods["properties_sha256"],"jvm_args_sha256":mods["jvm_args_sha256"],
              "setup_commands":sp}
    write_json(out/"manifest.json",manifest)
    cmd=[java,"-Dskylyn.research.snapshot=true","@user_jvm_args.txt","@"+plan["native"],"nogui"]
    proc=subprocess.Popen(cmd,cwd=server,stdin=subprocess.PIPE,stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT,text=True,errors="replace",bufsize=1)
    q=queue.Queue()
    def pump():
        for line in proc.stdout:q.put(line)
        q.put(None)
    pump_thread=threading.Thread(target=pump,daemon=True);pump_thread.start()
    entries=[];lines=[];measured=[];registered=set();acked=set();stage="STARTUP"
    control=TickSprint("sprint",TICKS)
    started=False;forced=False;spawn_sent=False;shutdown_sent=False
    reason="startup_timeout";deadline=time.monotonic()+240;next_probe=0;first=None;last=None
    def console(s):
        row={"command":s,"stage":stage,"monotonic_s":time.monotonic(),"written":False}
        try:
            if proc.poll() is not None:raise OSError("server exited")
            proc.stdin.write(s+"\n");proc.stdin.flush();row["written"]=True
        except OSError as ex:row["error"]=str(ex)
        entries.append(row)
        with (out/"console-commands.jsonl").open("a",encoding="utf-8") as f:f.write(json.dumps(row)+"\n")
        if not row["written"]:raise OSError("console write failed: "+s)
    def shutdown():
        nonlocal shutdown_sent
        if shutdown_sent or proc.poll() is not None:return
        shutdown_sent=True
        for s in control.cleanup():console(s)
        if forced:console(UNLOAD)
        console("stop")
    with (out/"server.log").open("w",encoding="utf-8") as log:
        try:
            while time.monotonic()<deadline:
                now=time.monotonic()
                if control.error or control.expired(now):
                    reason=control.error or "sprint_ack_timeout";break
                if stage=="LOAD" and now>=next_probe:
                    console(sp["load_probe"]);next_probe=now+2
                try:line=q.get(timeout=.25)
                except queue.Empty:continue
                if line is None:reason="server_exited";break
                lines.append(line);measured.append(line);log.write(line);log.flush();control.observe(line)
                if stage=="STARTUP" and "Done (" in line:
                    started=True;console("skylyn version");console(LOAD);forced=True
                    stage="LOAD";deadline=time.monotonic()+90;reason="chunks_not_loaded"
                elif stage=="LOAD" and marker(line,token,"LOADED"):
                    console("execute in minecraft:overworld run gamerule doMobSpawning false")
                    console("execute in minecraft:overworld run gamerule mobGriefing true")
                    for s in sp["pre"]:console(s)
                    stage="PRE";deadline=time.monotonic()+45;reason="fixture_floor_not_confirmed"
                elif stage=="PRE":
                    acked.update(k for k in sp["pre_markers"] if marker(line,token,k))
                    if set(sp["pre_markers"])<=acked:
                        for s in sp["place"]:console(s)
                        for s in sp["post"]:console(s)
                        stage="POST";deadline=time.monotonic()+45;reason="mature_bush_not_confirmed"
                elif stage=="POST":
                    acked.update(k for k in sp["post_markers"] if marker(line,token,k))
                    if set(sp["post_markers"])<=acked:
                        stage="RUN";console(sp["spawn"]);spawn_sent=True
                        deadline=time.monotonic()+120;reason="registration_or_baseline_timeout"
                elif stage=="RUN":
                    spawned=re.search(r"SkyLyn S01-L spawned (\d+)/(\d+) working actors",line)
                    if spawned and (int(spawned.group(1)),int(spawned.group(2)))!=(n,n):
                        reason="partial_spawn";break
                    m=EVENT.search(line)
                    if m and m.group(5)=="REGISTER":registered.add(m.group(2))
                    pf=PERF.search(line)
                    if pf and len(registered)==n:
                        last=int(pf.group(1))
                        if first is None:
                            first=last;deadline=time.monotonic()+wall_timeout;reason="wall_timeout"
                            for s in control.start(first,time.monotonic(),int(pf.group(2))==n):console(s)
                        if last-first>=TICKS:
                            reason=control.finish_reason();break
        except KeyboardInterrupt:reason="interrupted"
        except OSError as ex:reason="console_error: "+str(ex)
        finally:
            stage="TEARDOWN"
            if proc.poll() is None:
                try:shutdown();proc.wait(timeout=60)
                except (OSError,subprocess.TimeoutExpired):proc.terminate()
            try:proc.wait(timeout=15)
            except subprocess.TimeoutExpired:proc.kill();proc.wait()
            while True:
                try:line=q.get(timeout=.25)
                except queue.Empty:break
                if line is None:break
                lines.append(line);log.write(line);control.observe(line)
            pump_thread.join(timeout=2)
            if proc.stdin:proc.stdin.close()
            if proc.stdout:proc.stdout.close()
    (out/"measurement.log").write_text("".join(measured),encoding="utf-8")
    gate=experiment_gate(measured,n,"full",TICKS,reason,proc.returncode,started)
    state,samples=summarize(measured,gate,"full",[int(m.group(1)) for l in measured if (m:=PERF.search(l))])
    field=field_marker_check(measured,manifest);receipt=control.receipt()
    (out/"state.jsonl").write_text("".join(json.dumps(s,sort_keys=True)+"\n" for s in samples),encoding="utf-8")
    summary={"reason":reason,"exit_code":proc.returncode,"startup_observed":started,
             "first_server_tick":first,"last_server_tick":last,"gate":gate,"native_state":state,
             "field_marker":field,"tick_control":receipt,"origin_resolved":True}
    write_json(out/"summary.json",summary)
    offset=None
    if samples and samples[0]["actors"]:
        offset=samples[0]["actors"][0]["world_tick"]-samples[0]["server_tick"]
    try:ev=task_evidence(measured,manifest,gate,token,offset)
    except (ValueError,KeyError,TypeError,OverflowError) as ex:
        ev={"setup_confirmed":False,"errors":[str(ex)],"acquires":[],"eats":[],"chain_actors":[],"events":{}}
    qualified=bool(gate["runtime_window_pass"] and state["state_coverage_pass"] and field["valid"])
    strict=screen(measured,gate,"full",qualified)
    # Only the fixed spawn and sprint/teardown commands are allowed after setup.
    after=[e["command"] for e in entries if e["stage"] in ("RUN","TEARDOWN")]
    allowed={sp["spawn"],f"tick sprint {TICKS+200}t","tick query","tick sprint stop",UNLOAD,"stop"}
    before=[e["command"] for e in entries if e["stage"] not in ("RUN","TEARDOWN")]
    expected_setup=["skylyn version", LOAD]
    # LOADED probes may repeat while chunks initialize; all other setup writes
    # must match the fixed list exactly once, in sequencing order.
    expected_setup+=["execute in minecraft:overworld run gamerule doMobSpawning false",
                     "execute in minecraft:overworld run gamerule mobGriefing true"]
    expected_setup+=sp["pre"]+sp["place"]+sp["post"]
    commands_ok=(spawn_sent and before.count(sp["load_probe"])>=1
                 and [c for c in before if c!=sp["load_probe"]]==expected_setup
                 and after.count(sp["spawn"])==1 and set(after)<=allowed
                 and all(e["written"] for e in entries))
    status=classify_result(gate,state,field,receipt,ev,commands_ok,strict)
    if status=="FOOD_CHAIN_OBSERVED" and n==4 and len(ev["eat_actors"])!=4:
        status="FOOD_CHAIN_OBSERVED_PARTIAL_GROUP"
    result={"mode":"INTERNAL_FIXTURE_NOT_ACCEPTANCE","status":status,"actors":n,"reason":reason,
            "commands_ok":commands_ok,"setup_acknowledged":sorted(acked),"measurement_sha256":digest(out/"measurement.log"),
            "gate":gate,"state_coverage_pass":state["state_coverage_pass"],"field_marker":field,"tick_control":receipt,
            "task_evidence":ev,"measured_window_screen":strict,
            "autonomy_pass":None,"gate2_pass":None,"s01_acceptance":None}
    write_json(out/"result.json",result)
    return result

def main(argv=None):
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--template",required=True,type=Path);ap.add_argument("--output",required=True,type=Path)
    ap.add_argument("--actors",type=int,choices=(1,4),default=1)
    ap.add_argument("--seed",type=int,default=19970823);ap.add_argument("--heap-gb",type=int,default=4)
    ap.add_argument("--port",type=int,default=25576);ap.add_argument("--java",default="java")
    ap.add_argument("--wall-timeout",type=int,default=1800)
    ap.add_argument("--build-receipt",type=Path)
    ap.add_argument("--execute-disposable-worlds",action="store_true")
    a=ap.parse_args(argv)
    try:
        plan=preflight(a.template,a.output,a.seed,TICKS,a.heap_gb,a.port,1,
                       actor_counts=str(a.actors),world_spawn=False,tick_mode="sprint")
        if not a.execute_disposable_worlds:
            print(json.dumps({"mode":"PREFLIGHT_ONLY","plan":plan,"generator_settings":FLAT,
                              "berry_sites":SITES,"setup":setup_plan(a.actors,"PREFLIGHT")},indent=2))
            return 0
        if a.wall_timeout<60 or a.build_receipt is None:raise ValueError("Need wall-timeout>=60 and full build receipt")
        java=shutil.which(a.java)
        if java is None:raise ValueError("Java unavailable")
        jar,build=checked_build(a.build_receipt)
        out=Path(plan["output"]);out.mkdir(parents=True,exist_ok=False)
        write_json(out/"build-receipt.json",build)
        write_json(out/"fixture-plan.json",{**plan,"fixture_only":True,"generator_settings":FLAT,
                     "berry_sites":SITES,"java_version":subprocess.run([java,"-version"],capture_output=True,text=True,check=True).stderr})
        server=out/"server";create_fixture(plan,server,jar);setup_properties(server)
        if digest(jar)!=build["jar_sha256"] or fingerprint(server)["mods"][0]["sha256"]!=build["jar_sha256"]:
            raise ValueError("JAR changed during fixture preparation")
        result=run_case(out,server,plan,java,a.wall_timeout)
        with zipfile.ZipFile(out/"evidence.zip","w",zipfile.ZIP_DEFLATED) as z:
            for name in ("fixture-plan.json","build-receipt.json","manifest.json","console-commands.jsonl",
                         "measurement.log","server.log","state.jsonl","summary.json","result.json"):
                p=out/name
                if p.is_file():z.write(p,name)
        print(json.dumps({"status":result["status"],"result":str(out/"result.json"),
                          "evidence":str(out/"evidence.zip")},ensure_ascii=False))
        return 0 if result["status"]=="FOOD_CHAIN_OBSERVED" else 2
    except (OSError,ValueError,KeyError,TypeError,subprocess.SubprocessError) as ex:
        print("FOOD FIXTURE BLOCKED:",ex,file=sys.stderr);return 2

if __name__=="__main__":
    sys.exit(main())
