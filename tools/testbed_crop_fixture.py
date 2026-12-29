#!/usr/bin/env python3
"""Test-only crop / FakePlayer condition fixture. NOT an acceptance or S01 field run.

Creates a fresh disposable NeoForge fixture, plants wheat on farmland in a forceloaded
chunk, runs one console tick sprint with no player (control), then optionally adds
a NeoForge FakePlayer via ServerLevel.addNewPlayer and runs a second sprint. It probes
block state and nearby-player state via the skylyn_testfixture command, which is enabled
only when the JVM has -Dskylyn.testfixture=true. It does not change normal production
behavior or S01 acceptance logic.
"""
import argparse, hashlib, json, pathlib, re, subprocess, sys, threading, time

from playability_suite import create_fixture, template_info

PROBE_RE = re.compile(r"SKYLYN_TESTFIXTURE probe (.+)$")
FAKE_RE = re.compile(r"SKYLYN_TESTFIXTURE fakeplayer (.+)$")
FIELD_ORIGIN_RE = re.compile(r"SKYLYN_FIELD_ORIGIN x=(-?\d+) y=(-?\d+) z=(-?\d+)")
VERSION_RE = re.compile(r"SkyLyn S01-L / 0\.4\.0-alpha\.28")


def sha256(path):
    h=hashlib.sha256()
    with pathlib.Path(path).open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()


def convert(value):
    if value=="true":return True
    if value=="false":return False
    if re.fullmatch(r"-?\d+",value):return int(value)
    return value


def parse_fields(text):
    out={}
    for token in text.split():
        key,sep,value=token.partition("=")
        if not sep:continue
        out[key]=convert(value)
    return out


def parse_probe(line):
    m=PROBE_RE.search(line)
    if not m:raise ValueError("not a SKYLYN_TESTFIXTURE probe line")
    out=parse_fields(m.group(1))
    if "tick" not in out or "age" not in out:raise ValueError("probe line missing required fields")
    return out


def parse_fake(line):
    m=FAKE_RE.search(line)
    if not m:raise ValueError("not a SKYLYN_TESTFIXTURE fakeplayer line")
    return parse_fields(m.group(1))


class Console:
    def __init__(self,argv,cwd,log_path,commands_path):
        self.lines=[]
        self.cond=threading.Condition()
        self.eof=False
        self.commands_path=pathlib.Path(commands_path)
        self._log=open(log_path,"w",encoding="utf-8",newline="\n")
        self.proc=subprocess.Popen(argv,cwd=str(cwd),stdin=subprocess.PIPE,stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,text=True,encoding="utf-8",errors="replace",bufsize=1)
        self._reader=threading.Thread(target=self._pump,daemon=True)
        self._reader.start()
    def _pump(self):
        try:
            for line in self.proc.stdout:
                line=line.rstrip("\r\n")
                with self.cond:
                    self.lines.append(line)
                    self.cond.notify_all()
                self._log.write(line+"\n")
                self._log.flush()
        finally:
            with self.cond:
                self.eof=True
                self.cond.notify_all()
            self._log.close()
    def mark(self):
        with self.cond:return len(self.lines)
    def tail(self,n=25):
        with self.cond:return "\n".join(self.lines[-n:])
    def send(self,command):
        if self.proc.poll() is not None:raise RuntimeError("server already exited")
        row={"command":command,"wall_time_utc":time.strftime("%Y-%m-%dT%H:%M:%SZ",time.gmtime()),"monotonic_s":time.monotonic()}
        self.proc.stdin.write(command+"\n")
        self.proc.stdin.flush()
        row["written"]=True
        with self.commands_path.open("a",encoding="utf-8") as f:f.write(json.dumps(row,ensure_ascii=False)+"\n")
    def wait(self,pattern,mark=0,timeout=300):
        rx=re.compile(pattern)
        end=time.monotonic()+timeout
        while True:
            with self.cond:
                for i in range(mark,len(self.lines)):
                    if rx.search(self.lines[i]):return i,self.lines[i]
                if self.eof:raise TimeoutError("server exited while waiting for "+pattern)
                left=end-time.monotonic()
                if left<=0:raise TimeoutError("timeout waiting for "+pattern)
                self.cond.wait(min(left,0.5))
    def stop(self):
        if self.proc.poll() is None:
            try:self.send("stop")
            except (OSError,RuntimeError):pass
        try:code=self.proc.wait(timeout=90)
        except subprocess.TimeoutExpired:
            self.proc.kill();code=self.proc.wait(timeout=30)
        return code


def probe(run,x,y,z,timeout=30):
    mark=run.mark()
    run.send(f"execute in minecraft:overworld positioned {x+0.5} {y} {z+0.5} run skylyn_testfixture probe")
    _,line=run.wait(r"SKYLYN_TESTFIXTURE probe ",mark,timeout)
    return parse_probe(line),line


def evaluate(initial,control,ticks,after_fake=None,fake_after=None):
    checks=[]
    def check(name,ok,detail):checks.append({"name":name,"ok":bool(ok),"detail":detail})
    check("block_is_wheat_initial",initial.get("block")=="minecraft:wheat",str(initial.get("block")))
    check("age_initial_zero",initial.get("age")==0,str(initial.get("age")))
    check("light_at_least_9",initial.get("light",0)>=9,str(initial.get("light")))
    check("chunk_loaded",initial.get("loaded") is True,str(initial.get("loaded")))
    check("block_ticking_enabled",initial.get("shouldTick") is True,str(initial.get("shouldTick")))
    check("chunk_entity_ticking",initial.get("entityTicking") is True,str(initial.get("entityTicking")))
    check("random_tick_speed_default_3",initial.get("randomTickSpeed")==3,str(initial.get("randomTickSpeed")))
    check("natural_spawning_allowed",initial.get("naturalSpawningAllowed") is True,str(initial.get("naturalSpawningAllowed")))
    check("no_real_or_fake_players_initial",initial.get("players")==0 and initial.get("playerList")==0,
          f"players={initial.get('players')} playerList={initial.get('playerList')}")
    check("forceload_only_not_force_ticks",initial.get("forceTicks") is False,str(initial.get("forceTicks")))
    delta=control.get("tick",0)-initial.get("tick",0)
    check("control_elapsed_ticks_at_least_requested",delta>=ticks,f"{initial.get('tick')} -> {control.get('tick')} (delta {delta}, requested {ticks})")
    check("control_age_unchanged_without_player",control.get("age")==initial.get("age"),
          f"{initial.get('age')} -> {control.get('age')}")
    if after_fake is not None:
        if fake_after is None:raise ValueError("fake_after probe is required with after_fake")
        check("fakeplayer_in_level_players",after_fake.get("players",0)>=1,str(after_fake.get("players")))
        check("fakeplayer_is_nearest_player",after_fake.get("nearestFake") is True,
              f"nearest={after_fake.get('nearest')} nearestFake={after_fake.get('nearestFake')}")
        check("fakeplayer_spawn_proximity",after_fake.get("spawnProximity",0)>=1,str(after_fake.get("spawnProximity")))
        check("fakeplayer_has_players_nearby",after_fake.get("hasPlayersNearby") is True,str(after_fake.get("hasPlayersNearby")))
        fdelta=fake_after.get("tick",0)-after_fake.get("tick",0)
        check("fake_elapsed_ticks_at_least_requested",fdelta>=ticks,
              f"{after_fake.get('tick')} -> {fake_after.get('tick')} (delta {fdelta}, requested {ticks})")
        check("age_increased_after_fakeplayer",fake_after.get("age",-1)>control.get("age",-1),
              f"{control.get('age')} -> {fake_after.get('age')}")
    return checks

def evaluate_ticket(control, enabled, grown, released, ticks):
    checks=[]
    def check(name, ok, detail): checks.append({"name":name,"ok":bool(ok),"detail":detail})
    for label, phase in (("enabled",enabled),("grown",grown),("released",released)):
        check("ticket_"+label+"_no_players",phase.get("players")==0 and phase.get("playerList")==0 and phase.get("nearestFake") is False,str(phase))
        check("ticket_"+label+"_native_rules",phase.get("randomTickSpeed")==3 and phase.get("block")=="minecraft:wheat",str(phase))
    check("ticket_forces_ticks",enabled.get("forceTicks") is True and grown.get("forceTicks") is True,str(enabled))
    check("ticket_elapsed",grown.get("tick",0)-enabled.get("tick",0)>=ticks,str(grown.get("tick")))
    check("ticket_growth",grown.get("age",-1)>control.get("age",-1),f"{control.get('age')} -> {grown.get('age')}")
    check("ticket_released",released.get("forceTicks") is False and released.get("loaded") is True,str(released))
    return checks


def safe_properties(fixture):
    keep=("level-name","level-seed","level-type","difficulty","gamemode","spawn-protection",
          "view-distance","simulation-distance","op-permission-level","enable-command-block",
          "enable-rcon","white-list","online-mode","server-ip","server-port")
    out={}
    for line in (fixture/"server.properties").read_text(encoding="ascii").splitlines():
        key,sep,value=line.partition("=")
        if sep and key in keep:out[key]=value
    return out


def main(argv=None):
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--template",required=True,type=pathlib.Path)
    ap.add_argument("--output",required=True,type=pathlib.Path)
    ap.add_argument("--jar",required=True,type=pathlib.Path)
    ap.add_argument("--java",required=True,type=pathlib.Path)
    ap.add_argument("--seed",type=int,default=19970823)
    ap.add_argument("--ticks",type=int,default=24000)
    ap.add_argument("--port",type=int,default=25576)
    ap.add_argument("--heap-gb",type=int,default=4)
    mode=ap.add_mutually_exclusive_group()
    mode.add_argument("--fakeplayer",action="store_true")
    mode.add_argument("--tickticket",action="store_true",help="Probe native NeoForge ticking ticket, without a FakePlayer")
    ap.add_argument("--startup-timeout",type=int,default=300)
    ap.add_argument("--tick-timeout",type=int,default=900)
    a=ap.parse_args(argv)
    out=a.output.resolve()
    if out.exists():raise SystemExit(f"refuse existing output: {out}")
    out.mkdir(parents=True)
    result={"mode":"TEST_FIXTURE_ONLY_NOT_ACCEPTANCE","checked_at_utc":time.strftime("%Y-%m-%dT%H:%M:%SZ",time.gmtime()),
            "ticks":a.ticks,"seed":a.seed,"port":a.port,"fakeplayer":a.fakeplayer,"tickticket":a.tickticket,"checks":[],"passed":False}
    run=None
    try:
        template=pathlib.Path(a.template).resolve()
        info=template_info(template)
        plan={"template":info["template"],"seed":a.seed,"port":a.port,"heap_gb":a.heap_gb,"native_sha256":info["native_sha256"]}
        fp=create_fixture(plan,out/"fixture",a.jar)
        result.update({"template":info["template"],"native":info["native"],"neoForge":info["neoForge"],
                       "native_sha256":info["native_sha256"],"jar_sha256":sha256(a.jar),"jar":str(a.jar),
                       "fixture":str(out/"fixture"),"fixture_fingerprint":fp,
                       "settings":safe_properties(out/"fixture")})
        result["java"]=subprocess.run([str(a.java),"-version"],capture_output=True,text=True,check=True).stderr
        cmd=[str(a.java),"-Dskylyn.testfixture=true","@user_jvm_args.txt","@"+str(out/"fixture"/info["native"]),"nogui"]
        run=Console(cmd,out/"fixture",out/"server.log",out/"console-commands.jsonl")
        run.wait(r"Done \(",run.mark(),a.startup_timeout)
        mark=run.mark(); run.send("skylyn version"); _,vline=run.wait(r"SkyLyn S01-L /",mark,60)
        if not VERSION_RE.search(vline):raise ValueError("unexpected skylyn version line: "+vline)
        mark=run.mark(); run.send("execute in minecraft:overworld run skylyn field_origin")
        _,fline=run.wait(r"SKYLYN_FIELD_ORIGIN ",mark,60)
        fm=FIELD_ORIGIN_RE.search(fline)
        if not fm:raise ValueError("field_origin missing: "+fline)
        ox,oy,oz=map(int,fm.groups())
        result["origin"]=[ox,oy,oz]
        for command in ("gamerule doDaylightCycle false","gamerule randomTickSpeed 3","time set 1000"):run.send(command)
        run.send(f"forceload add {ox-16} {oz-16} {ox+16} {oz+16}")
        ready_deadline=time.monotonic()+30
        ready=False
        while time.monotonic()<ready_deadline:
            try: state,_=probe(run,ox,oy,oz,timeout=5)
            except TimeoutError: continue
            if state.get("loaded") and state.get("shouldTick") and state.get("entityTicking"):
                ready=True; break
            time.sleep(0.5)
        if not ready:raise TimeoutError("forceloaded chunk did not become block/entity ticking")
        result["forceload_ready"]=True
        execution=f"execute in minecraft:overworld positioned {ox+0.5} {oy} {oz+0.5} run "
        for command in ("fill ~-1 ~ ~-1 ~1 ~2 ~1 minecraft:air",
                        "fill ~-1 ~-1 ~-1 ~1 ~-1 ~1 minecraft:farmland[moisture=7]",
                        "setblock ~2 ~-1 ~ minecraft:water",
                        "setblock ~ ~ ~ minecraft:wheat[age=0]"):
            run.send(execution+command)
        time.sleep(0.4)
        initial,iline=probe(run,ox,oy,oz)
        result["phases"]={"initial":initial}
        result["initial_probe_line"]=iline
        mark=run.mark(); run.send(f"tick sprint {a.ticks+200}t")
        _,sprintline=run.wait(r"Sprint completed with",mark,a.tick_timeout)
        result["control_sprint_completion_line"]=sprintline
        control,cline=probe(run,ox,oy,oz)
        result["phases"]["control_after_sprint"]=control
        result["control_after_sprint_probe_line"]=cline
        after_fake=None; fake_after=None
        if a.fakeplayer:
            mark=run.mark()
            run.send(execution+"skylyn_testfixture fakeplayer")
            _,fkline=run.wait(r"SKYLYN_TESTFIXTURE fakeplayer ",mark,60)
            result["fakeplayer_line"]=fkline
            result["fakeplayer_fields"]=parse_fake(fkline)
            time.sleep(1.0)
            after_fake,afake_line=probe(run,ox,oy,oz)
            result["phases"]["after_fakeplayer"]=after_fake
            result["after_fakeplayer_probe_line"]=afake_line
            mark=run.mark(); run.send(f"tick sprint {a.ticks+200}t")
            _,fsprint=run.wait(r"Sprint completed with",mark,a.tick_timeout)
            result["fake_sprint_completion_line"]=fsprint
            fake_after,fafter_line=probe(run,ox,oy,oz)
            result["phases"]["after_fakeplayer_sprint"]=fake_after
            result["after_fakeplayer_sprint_probe_line"]=fafter_line
        ticket_checks=[]
        if a.tickticket:
            mark=run.mark(); run.send(execution+"skylyn_testfixture tickticket")
            _,line=run.wait(r"SKYLYN_TESTFIXTURE tickticket requested=true",mark,60)
            result["ticket_add_line"]=line
            time.sleep(1.0)
            enabled,_=probe(run,ox,oy,oz)
            result["phases"]["ticket_enabled"]=enabled
            mark=run.mark(); run.send(f"tick sprint {a.ticks+200}t")
            _,line=run.wait(r"Sprint completed with",mark,a.tick_timeout)
            result["ticket_sprint_completion_line"]=line
            grown,_=probe(run,ox,oy,oz)
            result["phases"]["ticket_after_sprint"]=grown
            mark=run.mark(); run.send(execution+"skylyn_testfixture untickticket")
            _,line=run.wait(r"SKYLYN_TESTFIXTURE tickticket requested=false",mark,60)
            result["ticket_remove_line"]=line
            time.sleep(1.0)
            released,_=probe(run,ox,oy,oz)
            result["phases"]["ticket_released"]=released
            ticket_checks=evaluate_ticket(control,enabled,grown,released,a.ticks)
        result["ticks_per_phase"]=a.ticks
        result["sprint_count"]=2 if a.fakeplayer or a.tickticket else 1
        result["checks"]=evaluate(initial,control,a.ticks,after_fake,fake_after)+ticket_checks
        result["passed"]=all(c["ok"] for c in result["checks"])
        result["notes"]=["Test-only fixture: daylight frozen at 1000, randomTickSpeed explicitly 3, 3x3 fertile farmland",
                         "with moisture 7 and one wheat age 0. Not acceptance evidence.",
                         "Observed runtime semantics: /forceload gives loaded/shouldTick/entityTicking true, but forceTicks=false,",
                         "so the no-player control is expected to leave age unchanged. Then --fakeplayer adds a FakePlayer",
                         "via ServerLevel.addNewPlayer and checks both nearby-player maps and whether a second sprint grows the crop.",
                         "FakePlayer is not a client connection: playerList is reported separately from level.players/getNearestPlayer.",
                         "--tickticket instead tests the native ticking ticket with no players; release must leave vanilla forceload intact."
                        ]
        code=run.stop(); result["server_exit_code"]=code; run=None
    except Exception as ex:
        result["error"]=repr(ex)
        if run is not None:
            result["tail"]=run.tail(40)
            result["server_exit_code"]=run.stop(); run=None
    finally:
        (out/"result.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps({"passed":result.get("passed",False),"error":result.get("error"),"checks":result.get("checks",[]),
                      "output":str(out)},ensure_ascii=False,indent=2)[:6000])
    return 0 if result.get("passed") else 2


if __name__=="__main__":sys.exit(main())
