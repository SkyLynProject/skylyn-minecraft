#!/usr/bin/env python3
"""Run a real, dedicated NeoForge fixture using console only for setup and teardown.
Requires an already installed and EULA-accepted *disposable* server, with this built JAR
in mods/. Console never directs actor work. No client or RCON is needed.
"""
import argparse, collections, hashlib, json, os, pathlib, queue, re, subprocess, sys, threading, time, zipfile
VERSION = "0.1.0-alpha.60.2"
EVENT = re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-f-]+) task=(\S+) event=(\S+) pos=([^\n]*)")
MOVE = re.compile(r"SKYLYN_MOVE actor=([0-9a-f-]+) target=.*? result=(\S+) continuous=(\d+) retries=(\d+) peer_waits=(\d+)(?: drive_ticks=(\d+) wait_ticks=(\d+) distance=([0-9.]+))?")
PERF = re.compile(r"SKYLYN_PERF tick=(\d+) actors=(\d+) mod_avg_ms=([0-9.]+) mod_max_ms=([0-9.]+) move_avg_ms=([0-9.]+) production_avg_ms=([0-9.]+) settlement_avg_ms=([0-9.]+) queue=(\d+) catalog=(\S+) interval_ms=([0-9.]+)")
def digest(p):
    h=hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()
def read_mods(root):
    mods = []
    for p in sorted((root/"mods").glob("*.jar")):
        try:
            with zipfile.ZipFile(p) as z:
                try: metadata=z.read("META-INF/neoforge.mods.toml").decode()
                except KeyError: metadata=""
            mods.append({"name":p.name,"sha256":digest(p),"skylyn":'modId="skylyn_minecraft"' in metadata,
                         "correct_version":f'version="{VERSION}"' in metadata})
        except (OSError,zipfile.BadZipFile) as e: raise ValueError(f"invalid mod {p}: {e}")
    return mods
def evaluate(lines):
    actors={}; events=collections.Counter(); outcomes=collections.Counter(); movement={}; performance=[]; facilities={}; station_users={}
    for line in lines:
        perf=PERF.search(line)
        if perf:
            tick,count,mean,peak,move,production,settlement,q,catalog,interval=perf.groups()
            performance.append({"tick":int(tick),"actors":int(count),"mod_avg_ms":float(mean),"mod_max_ms":float(peak),
                                "move_avg_ms":float(move),"production_avg_ms":float(production),"settlement_avg_ms":float(settlement),
                                "queue":int(q),"catalog":catalog,"post_tick_interval_ms":float(interval)})
        mm=MOVE.search(line)
        if mm:
            actor,result,continuous,retries,waits,drive,waiting,distance=mm.groups()
            stats=movement.setdefault(actor,{"results":collections.Counter(),"continuous_transitions":0,"retries":0,"peer_waits":0,"drive_ticks":0,"wait_ticks":0,"distance_blocks":0.0})
            stats["results"][result]+=1;stats["continuous_transitions"]+=int(continuous);stats["retries"]+=int(retries);stats["peer_waits"]+=int(waits)
            if drive is not None:stats["drive_ticks"]+=int(drive);stats["wait_ticks"]+=int(waiting);stats["distance_blocks"]+=float(distance)
        m=EVENT.search(line)
        if not m: continue
        tick,actor,task,event,detail=m.groups()
        v=actors.setdefault(actor,{"events":collections.Counter(),"first_tick":int(tick),"last_tick":int(tick),"kinds_observed":collections.Counter()})
        events[event]+=1;v["events"][event]+=1;v["last_tick"]=int(tick)
        if event=="FACILITY_SHARED":
            group=re.search(r"group=(\S+)",detail);role=re.search(r"role=(\S+)",detail)
            if group and role:facilities.setdefault(group.group(1),collections.Counter())[role.group(1)]+=1
        if event=="DECISION" and "kind=PRODUCE " in detail:
            site=re.search(r"site=(-?\d+)",detail)
            if site:station_users.setdefault(site.group(1),set()).add(actor)
        if event in ("EFFECT_OBSERVED","TASK_BLOCKED","COMBAT_REPORT","BLOCK_OBSERVED"):
            kind=re.search(r"kind=(\w+)",detail);key=f"{event}:{kind.group(1) if kind else 'unspecified'}";outcomes[key]+=1
            if event=="EFFECT_OBSERVED" and kind:v["kinds_observed"][kind.group(1)]+=1
    return {"actors":actors,"events":events,"outcomes":outcomes,"movement":movement,"performance":performance,"confirmed_facility_events":facilities,"production_site_decision_actors":{k:sorted(v) for k,v in station_users.items()},
            "note":"Host telemetry labels are not independent verification of effects or survival. mod_* is measured hook cost, not full server MSPT; post_tick_interval_ms includes pauses."}
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--server-dir",type=pathlib.Path,required=True)
    p.add_argument("--disposable-test-world",action="store_true",required=True)
    p.add_argument("--java",default="java")
    p.add_argument("--actors",type=int,default=1,choices=range(1,17))
    p.add_argument("--x",type=int,default=0);p.add_argument("--z",type=int,default=0)
    p.add_argument("--ticks",type=int,default=24000)
    p.add_argument("--startup-timeout",type=int,default=240)
    p.add_argument("--wall-timeout",type=int,default=1800)
    p.add_argument("--output",type=pathlib.Path,default=pathlib.Path("runs"))
    p.add_argument("--args-file",type=pathlib.Path,help="NeoForge native win_args.txt/unix_args.txt relative to server folder")
    a=p.parse_args()
    root=a.server_dir.resolve()
    if not root.is_dir() or not (root/"eula.txt").is_file() or not re.search(r"(?m)^\s*eula\s*=\s*true\s*$",(root/"eula.txt").read_text(errors="replace")):
        p.error("Use an installed disposable server whose EULA you already accepted.")
    if a.ticks<100 or a.wall_timeout<10:p.error("invalid experiment bounds")
    mods=read_mods(root);sky=[m for m in mods if m["skylyn"]]
    if len(sky)!=1 or not sky[0]["correct_version"]:p.error(f"Expected exactly one SkyLyn {VERSION} JAR in mods/")
    native=a.args_file
    if native is None:
        name="win_args.txt" if os.name=="nt" else "unix_args.txt"
        candidates=list((root/"libraries/net/neoforged/neoforge").glob(f"*/{name}"))
        if len(candidates)!=1:p.error("Set --args-file to the unique NeoForge args file")
        native=candidates[0]
    if not native.is_absolute():native=root/native
    if not native.is_file():p.error("Missing NeoForge args file")
    if not native.resolve().is_relative_to(root):p.error("args file must belong to this disposable server")
    stamp=time.strftime("%Y%m%d-%H%M%S");out=(a.output.resolve()/stamp);out.mkdir(parents=True,exist_ok=False)
    manifest={"version":VERSION,"server":str(root),"java":a.java,"native_args":str(native),"mods":mods,
              "planned_ticks":a.ticks,"actors":a.actors,"origin":[a.x,a.z]}
    if (root/"server.properties").is_file():
        manifest["server_properties_sha256"]=digest(root/"server.properties")
        for line in (root/"server.properties").read_text(errors="replace").splitlines():
            if line.startswith(("level-name=","level-seed=","level-type=","difficulty=","gamemode=")):manifest.setdefault("world_settings",[]).append(line)
    (out/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    cmd=[a.java]
    if (root/"user_jvm_args.txt").is_file():cmd.append("@user_jvm_args.txt")
    cmd.extend(["@"+str(native),"nogui"])
    proc=subprocess.Popen(cmd,cwd=root,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,errors="replace",bufsize=1)
    q=queue.Queue()
    def pump():
        for line in proc.stdout:q.put(line)
        q.put(None)
    threading.Thread(target=pump,daemon=True).start()
    def console(s):
        if proc.poll() is None:
            proc.stdin.write(s+"\n");proc.stdin.flush()
    started=False;forced=False;spawn_at=None;first_tick=None;last_tick=None;lines=[];reason="startup_timeout";deadline=time.monotonic()+a.startup_timeout
    x0,z0=a.x-32,a.z-32;x1,z1=a.x+32,a.z+32
    try:
        with (out/"server.log").open("w",encoding="utf-8") as f:
            while time.monotonic()<deadline:
                if spawn_at is not None and time.monotonic()>=spawn_at:
                    console(f"execute in minecraft:overworld positioned {a.x+.5} 0 {a.z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival {a.actors}")
                    spawn_at=None
                try: line=q.get(timeout=.5)
                except queue.Empty:continue
                if line is None:reason="server_exited";break
                f.write(line);f.flush();lines.append(line)
                if not started and "Done (" in line:
                    started=True;deadline=time.monotonic()+a.wall_timeout;reason="wall_timeout"
                    console("skylyn version")
                    console(f"execute in minecraft:overworld run forceload add {x0} {z0} {x1} {z1}");forced=True
                    spawn_at=time.monotonic()+5
                m=EVENT.search(line)
                if m:
                    tick=int(m.group(1))
                    if first_tick is None:first_tick=tick
                    last_tick=max(tick,last_tick or tick)
                    if last_tick-first_tick>=a.ticks:reason="tick_budget_observed";break
            if proc.poll() is None:
                if forced:console(f"execute in minecraft:overworld run forceload remove {x0} {z0} {x1} {z1}");forced=False
                console("stop")
            end=time.monotonic()+60
            while time.monotonic()<end:
                try:line=q.get(timeout=.5)
                except queue.Empty:
                    if proc.poll() is not None:break
                    continue
                if line is None:break
                f.write(line);lines.append(line)
    except KeyboardInterrupt:reason="interrupted"
    finally:
        if proc.poll() is None:
            try:
                if forced:console(f"execute in minecraft:overworld run forceload remove {x0} {z0} {x1} {z1}")
                console("stop");proc.wait(timeout=30)
            except (OSError,subprocess.TimeoutExpired):proc.terminate()
        try:proc.wait(timeout=15)
        except subprocess.TimeoutExpired:proc.kill();proc.wait()
        summary=evaluate(lines);summary.update({"reason":reason,"exit_code":proc.returncode,"first_tick":first_tick,"last_tick":last_tick,"startup_observed":started})
        (out/"summary.json").write_text(json.dumps(summary,indent=2),encoding="utf-8")
        print(out,reason,summary["outcomes"])
    return 0 if reason=="tick_budget_observed" and proc.returncode==0 and len(summary["actors"])==a.actors else 2
if __name__=="__main__":sys.exit(main())
