#!/usr/bin/env python3
"""Run a real, dedicated NeoForge fixture using console only for setup and teardown.
Requires an already installed and EULA-accepted *disposable* server, with this built JAR
in mods/. Console never directs actor work. No client or RCON is needed.
"""
import argparse, collections, hashlib, json, os, pathlib, platform, queue, re, subprocess, sys, threading, time, zipfile, uuid
VERSION = "0.4.0-alpha.28"
from state_evidence import summarize
from movement_evidence import analyze as movement_evidence
EVENT = re.compile(r"SKYLYN_WORK tick=(\d+) actor=([0-9a-f-]+) task=(\S+)(?: mission=(\S+))? event=(\S+) pos=([^\n]*)")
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
    actors={}; events=collections.Counter(); outcomes=collections.Counter(); movement={}; performance=[]; facilities={}; station_users={}; missions={}; stock_delta=collections.Counter(); stages=collections.Counter(); profiles=collections.Counter(); heat_batches={}; pending_heat={}; relay_batches={}; store_delta=collections.Counter(); aid_requests={}; memory_events=collections.Counter(); memory_rechecks=collections.Counter(); recovery_events=collections.Counter(); recovery_reviews=collections.Counter(); aid_production_events=collections.Counter(); aid_production_results=collections.Counter()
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
        tick,actor,task,mission,event,detail=m.groups()
        v=actors.setdefault(actor,{"events":collections.Counter(),"first_tick":int(tick),"last_tick":int(tick),"kinds_observed":collections.Counter()})
        events[event]+=1;v["events"][event]+=1;v["last_tick"]=int(tick)
        if event=="REGISTER":
            profile=re.search(r"profile=(\S+)",detail)
            if profile:profiles[profile.group(1)]+=1
        if event in ("L0_DEPENDENCY","STOCK_RESERVED","WAREHOUSE_OBSERVED","PLOT_TILLED","PLOT_PLANTED","PLOT_RENEWED","PLOT_NEEDS_SEED","PLOT_INVALID","CONTEXT_OBSERVED","L1_OPPORTUNITY_REVIEW","PLAYER_SHARED_ACCESS","L1_REVIEW_REQUIRED","HEAT_LOADED","HEAT_LOAD_EFFECT","HEAT_COLLECTED","HEAT_ABANDONED","TRAVEL_HINT_USED"):
            stages[event]+=1
        if event in ("AID_DEPENDENCY","AID_DEPENDENCY_RESULT","AID_PLAN_BLOCKED"):
            stages[event]+=1
            aid_production_events[event]+=1
            if event=="AID_DEPENDENCY_RESULT":
                mode=re.search(r"\bmode=(\S+)",detail)
                confirmed=re.search(r"\bconfirmed=(\S+)",detail)
                if mode and confirmed:aid_production_results[mode.group(1)+":"+confirmed.group(1)]+=1
        if event in ("RECOVERY_GRANTED","RECOVERY_REVIEW","RECOVERY_FACILITY","RECOVERY_DEFERRED"):
            stages[event]+=1
            recovery_events[event]+=1
            if event=="RECOVERY_REVIEW":
                disposition=re.search(r"\bdisposition=(\S+)",detail)
                if disposition:recovery_reviews[disposition.group(1)]+=1
        if event in ("MEMORY_ATTACHED","MEMORY_RECHECK","MEMORY_UNAVAILABLE"):
            stages[event]+=1
            memory_events[event]+=1
            if event=="MEMORY_RECHECK":
                kind=re.search(r"\bkind=(\S+)",detail);outcome=re.search(r"\boutcome=(\S+)",detail)
                if kind and outcome:memory_rechecks[kind.group(1)+":"+outcome.group(1)]+=1
        if event in ("PLAYER_AID_REQUESTED","PLAYER_AID_ASSIGNED","PLAYER_AID_PICKED","PLAYER_AID_DELIVERED","PLAYER_AID_STOPPED","PLAYER_AID_CANCELLED","PLAYER_AID_EXPIRED"):
            stages[event]+=1
            fields=dict(re.findall(r"\b(request|attempt|player|role|item|qty|remaining|source|state)=([^\s]+)",detail))
            key=fields.get("request");attempt=fields.get("attempt")
            qty=int(fields["qty"]) if fields.get("qty","").isdigit() else 0
            if event=="PLAYER_AID_REQUESTED" and key and key not in aid_requests and fields.get("player") and 0<qty<=16:
                aid_requests[key]={"player":fields["player"],"role":fields.get("role"),"item":fields.get("item"),"requested":qty,"delivered":0,"state":"OPEN_REPORTED","attempts":{}}
            elif key in aid_requests:
                req=aid_requests[key];attempts=req["attempts"]
                if event=="PLAYER_AID_CANCELLED" and req["state"]=="OPEN_REPORTED" and fields.get("player")==req["player"]:
                    req["state"]="CANCELLED_REPORTED"
                elif event=="PLAYER_AID_EXPIRED" and req["state"]=="OPEN_REPORTED" and fields.get("player")==req["player"]:
                    req["state"]="EXPIRED_REPORTED"
                elif event=="PLAYER_AID_ASSIGNED" and req["state"]=="OPEN_REPORTED" and attempt and attempt not in attempts and fields.get("player")==req["player"] and 0<qty<=req["requested"]-req["delivered"] and (req["item"]=="any_food" or req["item"]==fields.get("item")) and not any(a["state"] in ("ASSIGNED","PICKED") for a in attempts.values()):
                    attempts[attempt]={"actor":actor,"state":"ASSIGNED","source":fields.get("source"),"item":fields.get("item"),"quantity":qty}
                elif attempt in attempts and attempts[attempt]["actor"]==actor:
                    a=attempts[attempt]
                    match=fields.get("player")==req["player"] and fields.get("item")==a["item"] and qty==a["quantity"]
                    if event=="PLAYER_AID_PICKED" and req["state"]=="OPEN_REPORTED" and a["state"]=="ASSIGNED" and a["source"]!="held" and match:
                        a["state"]="PICKED"
                    elif event=="PLAYER_AID_DELIVERED" and req["state"]=="OPEN_REPORTED" and match and (a["state"]=="PICKED" or a["state"]=="ASSIGNED" and a["source"]=="held") and qty<=req["requested"]-req["delivered"] and fields.get("remaining")==str(req["requested"]-req["delivered"]-qty):
                        a["state"]="DELIVERED_REPORTED";req["delivered"]+=qty
                        if req["delivered"]==req["requested"]:req["state"]="FULFILLED_REPORTED"
                    elif event=="PLAYER_AID_STOPPED" and a["state"] in ("ASSIGNED","PICKED"):
                        a["state"]="STOPPED_REPORTED";a["stop_state"]=fields.get("state")
                        if req["state"]=="OPEN_REPORTED" and fields.get("state") in ("UNCERTAIN","EXPIRED","CANCELLED"):
                            req["state"]=fields["state"]+"_REPORTED"
        if event in ("RELAY_RESERVED","RELAY_PICKED","RELAY_DELIVERED","RELAY_STOPPED"):
            stages[event]+=1
            fields=dict(re.findall(r"\b(haul|source|destination|item|qty|state)=([^\s]+)",detail))
            key=fields.get("haul")
            if key:
                if event=="RELAY_RESERVED" and key not in relay_batches and fields.get("source")!=fields.get("destination"):
                    relay_batches[key]={"actor":actor,"state":"RESERVED","source":fields.get("source"),"destination":fields.get("destination"),"item":fields.get("item"),"quantity":int(fields["qty"]) if fields.get("qty","").isdigit() else 0,"picked":0,"delivered":0,"start_tick":int(tick)}
                elif key in relay_batches and relay_batches[key]["actor"]==actor:
                    batch=relay_batches[key]
                    matches=all(fields.get(k)==batch[k] for k in ("source","destination","item"))
                    qty=int(fields["qty"]) if fields.get("qty","").isdigit() else 0
                    if event=="RELAY_PICKED" and batch["state"]=="RESERVED" and matches and qty==batch["quantity"] and qty>0:
                        batch["state"]="IN_TRANSIT";batch["picked"]=qty
                    elif event=="RELAY_DELIVERED" and batch["state"]=="IN_TRANSIT" and matches and qty==batch["picked"]:
                        batch["state"]="DELIVERED_REPORTED";batch["delivered"]=qty;batch["end_tick"]=int(tick)
                    elif event=="RELAY_STOPPED" and batch["state"] in ("RESERVED","IN_TRANSIT"):
                        batch["state"]="STOPPED_REPORTED";batch["stop_state"]=fields.get("state");batch["end_tick"]=int(tick)
        if event in ("HEAT_LOADED","HEAT_COLLECTED","HEAT_ABANDONED"):
            batch=re.search(r"\bbatch=(\S+)",detail)
            if batch:
                key=batch.group(1)
                if event=="HEAT_LOADED" and key not in heat_batches and actor not in pending_heat:
                    heat_batches[key]={"actor":actor,"load_tick":int(tick),"loaded_detail":detail,"state":"WAITING","other_decisions":0,"other_effects":0}
                    pending_heat[actor]=key
                elif event in ("HEAT_COLLECTED","HEAT_ABANDONED") and key in heat_batches and heat_batches[key]["actor"]==actor and heat_batches[key]["state"]=="WAITING":
                    heat_batches[key]["state"]="COLLECTED_REPORTED" if event=="HEAT_COLLECTED" else "ABANDONED"
                    heat_batches[key]["end_tick"]=int(tick);heat_batches[key]["end_detail"]=detail
                    if pending_heat.get(actor)==key:pending_heat.pop(actor)
        if actor in pending_heat and "heat:" not in detail and "heat-collect:" not in detail:
            batch=heat_batches[pending_heat[actor]]
            if event=="DECISION":batch["other_decisions"]+=1
            if event=="EFFECT_OBSERVED":batch["other_effects"]+=1
        if event.startswith("MISSION_"):
            ident=re.search(r"\bid=(\S+)",detail)
            key=ident.group(1) if ident else mission
            if key and key!="none":
                trace=missions.setdefault(key,{"actor":actor,"events":collections.Counter(),"local_intents":set(),"last_detail":""})
                trace["events"][event]+=1;trace["last_detail"]=detail
                if task!="none":trace["local_intents"].add(task)
        if event=="STOCK_DELTA":
            role=re.search(r"role=(\S+)",detail);item=re.search(r"item=(\S+)",detail);delta=re.search(r"delta=(-?\d+)",detail)
            if role and item and delta:stock_delta[role.group(1)+":"+item.group(1)]+=int(delta.group(1))
            store=re.search(r"store=(\S+)",detail)
            if store and item and delta:store_delta[store.group(1)+":"+item.group(1)]+=int(delta.group(1))
        if event=="FACILITY_SHARED":
            group=re.search(r"group=(\S+)",detail);role=re.search(r"role=(\S+)",detail)
            if group and role:facilities.setdefault(group.group(1),collections.Counter())[role.group(1)]+=1
        if event=="DECISION" and "kind=PRODUCE " in detail:
            site=re.search(r"site=(-?\d+)",detail)
            if site:station_users.setdefault(site.group(1),set()).add(actor)
        if event in ("EFFECT_OBSERVED","TASK_BLOCKED","COMBAT_REPORT","BLOCK_OBSERVED"):
            kind=re.search(r"kind=(\w+)",detail);key=f"{event}:{kind.group(1) if kind else 'unspecified'}";outcomes[key]+=1
            if event=="EFFECT_OBSERVED" and kind:v["kinds_observed"][kind.group(1)]+=1
    for v in missions.values():v["local_intents"]=sorted(v["local_intents"])
    return {"aid_production_events":aid_production_events,"aid_production_results":aid_production_results,"recovery_events":recovery_events,"recovery_reviews":recovery_reviews,"memory_events":memory_events,"memory_rechecks":memory_rechecks,"aid_requests":aid_requests,"relay_batches":relay_batches,"store_delta":store_delta,"heat_batches":heat_batches,"profiles":profiles,"research_events":stages,"missions":missions,"stock_delta":stock_delta,"actors":actors,"events":events,"outcomes":outcomes,"movement":movement,"movement_evidence":movement_evidence(lines),"performance":performance,"confirmed_facility_events":facilities,"production_site_decision_actors":{k:sorted(v) for k,v in station_users.items()},
            "note":"Host telemetry labels are not independent verification of effects or survival. mod_* is measured hook cost, not full server MSPT; post_tick_interval_ms includes pauses."}
class TickSprint:
    """Console-only sprint control. Never substitutes tick rate, randomTickSpeed,
    sleeps, a guessed elapsed wall time, or a player/operator account."""
    def __init__(self,mode,ticks):
        if mode not in ("realtime","sprint") or ticks<100 or ticks%100:raise ValueError("invalid tick mode/budget")
        self.mode=mode;self.ticks=ticks
        self.requested_at=None;self.requested_ticks=None;self.first_tick=None
        self.acknowledged=False;self.ack_lines=[];self.completed=[];self.error=None
    def start(self,tick,now,population_ok):
        if self.first_tick is not None:return []
        self.first_tick=tick
        if self.mode=="realtime":return []
        if not population_ok:
            self.error="sprint_population_mismatch";return []
        self.requested_at=now
        # There can be a short delay before stdin is consumed. Sprint slightly
        # beyond the observation end; the actual PERF boundary, not this count,
        # ends measurement. No frozen ticks and no changed target tick rate.
        self.requested_ticks=self.ticks+200
        return [f"tick sprint {self.requested_ticks}t","tick query"]
    def observe(self,line):
        if self.requested_at is None:return
        line=line.strip()
        # Dedicated server console is en_us; run-specific raw output is retained.
        if "The game is sprinting" in line or "ignored, reference only" in line:
            self.acknowledged=True;self.ack_lines.append(line)
        if "Sprint completed with " in line:
            self.acknowledged=True;self.completed.append(line)
        if ("Unknown or incomplete command" in line or "Incorrect argument for command" in line or "You do not have permission" in line) and not self.acknowledged:
            self.error="sprint_command_rejected"
    def expired(self,now):
        return self.requested_at is not None and not self.acknowledged and now-self.requested_at>=30
    def finish_reason(self):
        if self.mode=="sprint" and not self.acknowledged:return self.error or "sprint_unconfirmed"
        return self.error or "tick_budget_observed"
    def cleanup(self):
        if self.requested_at is not None:return ["tick sprint stop","tick query"]
        return []
    def receipt(self):
        return {"mode":self.mode,"first_perf_tick":self.first_tick,"requested_ticks":self.requested_ticks,"acknowledged":self.acknowledged,
          "ack_lines":self.ack_lines,"sprint_reports":self.completed,"error":self.error,
          "note":"Requested sprint duration is not measured elapsed; first and last actual PERF and world-clock state define the observation window. Sprint restores prior tick rate. No OP account required."}

def field_marker_check(lines,manifest):
    marks=[l.split("SKYLYN_FIELD_START ",1)[1] for l in lines if "SKYLYN_FIELD_START " in l]
    if len(marks)!=1:return {"valid":False,"count":len(marks),"reason":"expected_one_field_start"}
    raw=marks[0];fields=dict(re.findall(r"\b(\w+)=(\S+)",raw))
    origin=re.search(r"\borigin=(-?\d+),\s*(-?\d+),\s*(-?\d+)",raw)
    xyz=[int(x) for x in origin.groups()] if origin else None
    valid=(fields.get("stage")=="S01-L" and fields.get("version")==manifest.get("version") and fields.get("requested")==str(manifest.get("actors"))
        and fields.get("profile","").lower()==manifest.get("profile") and fields.get("radius")==str(manifest.get("work_radius"))
        and fields.get("snapshot")=="true" and fields.get("dimension")=="minecraft:overworld"
        and xyz is not None and [xyz[0],xyz[2]]==manifest.get("origin")
        and fields.get("server_tick","").isdigit() and fields.get("world_tick","").isdigit())
    return {"valid":valid,"count":1,"fields":fields,"origin_xyz":xyz}

def experiment_gate(lines, expected, profile, ticks, reason, exit_code, started):
    """Assess only the active measurement window; shutdown REVOKED is not a failure."""
    registered = {}
    duplicates = set()
    groups = set()
    ready_tick = None
    measurement_start = None
    end_tick = None
    revoked = set()
    death_events=collections.Counter()
    recovered=collections.Counter()
    pending_death=set()
    expected_register=set()
    unexpected_respawns=[]
    effects = collections.Counter()
    perf_samples = []
    for line in lines:
        m = EVENT.search(line)
        if m:
            tick, actor, task, mission, event, detail = m.groups()
            tick = int(tick)
            if event == "REGISTER":
                if actor in registered:
                    if actor in expected_register:expected_register.remove(actor)
                    else:duplicates.add(actor)
                else:registered[actor] = tick
                role = re.search(r"\bprofile=(\S+)", detail)
                group = re.search(r"\bgroup=(\S+)", detail)
                if group: groups.add(group.group(1))
                if not group or not role or role.group(1).lower() != profile:
                    duplicates.add(actor)
                if len(registered) == expected and ready_tick is None:
                    ready_tick = tick
            if end_tick is None:
                if event=="ACTOR_DEATH" and actor in registered:
                    death_events[actor]+=1;pending_death.add(actor)
                if event == "REVOKED" and actor in registered:
                    if "reason=EXPERIMENTAL_RESPAWN" in detail and actor in pending_death:
                        expected_register.add(actor)
                    else:revoked.add(actor)
                if ready_tick is not None and event == "EFFECT_OBSERVED" and actor in registered:
                    effects[actor] += 1
        if "SKYLYN_RESPAWN " in line and end_tick is None:
            try:
                receipt=json.loads(line.split("SKYLYN_RESPAWN ",1)[1]);actor=receipt["actor"]
                if actor not in pending_death or actor in expected_register or not all(receipt.get(k) is True for k in ("lease_restored","inventory_equal","equipment_equal","expiry_unchanged","death_counted")):
                    unexpected_respawns.append(actor)
                else:
                    recovered[actor]+=1;pending_death.remove(actor)
            except (ValueError,KeyError,TypeError):
                unexpected_respawns.append("invalid_receipt")
        perf = PERF.search(line)
        if perf and ready_tick is not None and end_tick is None:
            tick, count = int(perf.group(1)), int(perf.group(2))
            if measurement_start is None: measurement_start = tick
            perf_samples.append((tick, count))
            if tick - measurement_start >= ticks:
                end_tick = tick
    checks = {
        "startup": bool(started),
        "clean_exit": exit_code == 0,
        "measurement_end": reason == "tick_budget_observed" and end_tick is not None,
        "registered_members": len(registered) == expected and not duplicates,
        "single_group": len(groups) == 1,
        "no_early_revocation": not revoked,
        "respawn_receipts_reconciled": not pending_death and not expected_register and not unexpected_respawns,
        "population_samples": bool(perf_samples) and all(n == expected for _, n in perf_samples),
        "exact_contiguous_window": measurement_start is not None and end_tick is not None and end_tick-measurement_start==ticks
            and len(perf_samples)==ticks//100+1 and all(b[0]-a[0]==100 for a,b in zip(perf_samples,perf_samples[1:])) ,
    }
    return {"checks": checks, "runtime_window_pass": all(checks.values()),
            "registered": sorted(registered), "ready_world_tick": ready_tick, "start_server_tick": measurement_start, "end_server_tick": end_tick,
            "early_revocations": sorted(revoked), "performance_samples": len(perf_samples),
            "death_events":dict(death_events),"confirmed_respawns":dict(recovered),
            "death_free":not death_events,"unresolved_respawns":sorted(pending_death),
            "unexpected_respawn_receipts":unexpected_respawns,
            "actors_with_reported_effects": sorted(effects),
            "autonomy_pass": None,
            "note": "Population and elapsed-window gate only. Reported effects are not independent inventory/world evidence."}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--server-dir",type=pathlib.Path,required=True)
    p.add_argument("--disposable-test-world",action="store_true",required=True)
    p.add_argument("--java",default="java")
    p.add_argument("--actors",type=int,default=1,choices=range(1,17))
    p.add_argument("--profile",default="full",choices=("full","production","food","logistics","exploration","guard"))
    p.add_argument("--x",type=int,default=0);p.add_argument("--z",type=int,default=0)
    p.add_argument("--world-spawn",action="store_true",help="Query actual world spawn before loading and spawning")
    p.add_argument("--ticks",type=int,default=24000)
    p.add_argument("--tick-mode",choices=("realtime","sprint"),default="realtime",help="Sprint uses dedicated-server stdin after first full-population sample; no player OP required.")
    p.add_argument("--startup-timeout",type=int,default=240)
    p.add_argument("--wall-timeout",type=int,default=1800)
    p.add_argument("--output",type=pathlib.Path,default=pathlib.Path("runs"))
    p.add_argument("--args-file",type=pathlib.Path,help="NeoForge native win_args.txt/unix_args.txt relative to server folder")
    a=p.parse_args()
    root=a.server_dir.resolve()
    if not root.is_dir() or not (root/"eula.txt").is_file() or not re.search(r"(?m)^\s*eula\s*=\s*true\s*$",(root/"eula.txt").read_text(errors="replace")):
        p.error("Use an installed disposable server whose EULA you already accepted.")
    if not 100<=a.ticks<=144000 or a.ticks%100 or a.wall_timeout<10:p.error("invalid experiment bounds: ticks multiple of 100, 100..144000")
    properties=root/"server.properties"
    if not properties.is_file():p.error("Missing server.properties in disposable fixture")
    settings=dict(line.split("=",1) for line in properties.read_text(errors="replace").splitlines() if "=" in line and not line.lstrip().startswith("#"))
    level=settings.get("level-name","world")
    if not re.fullmatch(r"[A-Za-z0-9_-]+",level) or (root/level).exists() or (root/level).is_symlink():
        p.error("Use a new independently prepared world; refusing an existing/unsafe level-name")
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
    stamp=time.strftime("%Y%m%d-%H%M%S")+"-"+uuid.uuid4().hex[:8];out=(a.output.resolve()/stamp);out.mkdir(parents=True,exist_ok=False)
    manifest={"version":VERSION,"server":str(root),"java":a.java,"native_args":str(native),"mods":mods,
              "planned_ticks":a.ticks,"tick_mode":a.tick_mode,"work_radius":24,"actors":a.actors,"profile":a.profile,"origin":[a.x,a.z],"sample_interval_ticks":100,"snapshot_enabled":True,"platform":platform.platform(),"machine":platform.machine(),"cpu_count":os.cpu_count(),"native_args_sha256":digest(native)}
    if (root/"user_jvm_args.txt").is_file():manifest["jvm_args_sha256"]=digest(root/"user_jvm_args.txt")
    if (root/"server.properties").is_file():
        manifest["server_properties_sha256"]=digest(root/"server.properties")
        for line in (root/"server.properties").read_text(errors="replace").splitlines():
            if line.startswith(("level-name=","level-seed=","level-type=","difficulty=","gamemode=")):manifest.setdefault("world_settings",[]).append(line)
    (out/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    safe_keys=("level-name","level-seed","level-type","difficulty","gamemode","spawn-protection","view-distance","simulation-distance","op-permission-level","enable-command-block","enable-rcon","white-list","online-mode","server-ip","server-port")
    (out/"fixture-settings.json").write_text(json.dumps({"properties_sha256":manifest.get("server_properties_sha256"),"settings":{k:settings[k] for k in safe_keys if k in settings},"tick_mode":a.tick_mode},indent=2),encoding="utf-8")
    cmd=[a.java,"-Dskylyn.research.snapshot=true"]
    if (root/"user_jvm_args.txt").is_file():cmd.append("@user_jvm_args.txt")
    cmd.extend(["@"+str(native),"nogui"])
    proc=subprocess.Popen(cmd,cwd=root,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,errors="replace",bufsize=1)
    q=queue.Queue()
    def pump():
        for line in proc.stdout:q.put(line)
        q.put(None)
    threading.Thread(target=pump,daemon=True).start()
    control=TickSprint(a.tick_mode,a.ticks)
    commands=out/"console-commands.jsonl"
    def console(s):
        if proc.poll() is not None:return False
        row={"command":s,"wall_time_utc":time.strftime("%Y-%m-%dT%H:%M:%SZ",time.gmtime()),"monotonic_s":time.monotonic()}
        try:
            proc.stdin.write(s+"\n");proc.stdin.flush();row["written"]=True
        except OSError as ex:
            row["written"]=False;row["error"]=str(ex)
        with commands.open("a",encoding="utf-8") as f:f.write(json.dumps(row)+"\n")
        return row["written"]
    started=False;forced=False;spawn_at=None;first_tick=None;last_tick=None;registered=set();lines=[];measurement=[];reason="startup_timeout";deadline=time.monotonic()+a.startup_timeout
    origin_x,origin_z=a.x,a.z
    x0,z0=origin_x-32,origin_z-32;x1,z1=origin_x+32,origin_z+32
    manifest["origin_mode"]="world_spawn" if a.world_spawn else "coordinates"
    origin_resolved=not a.world_spawn
    origin_deadline=None;spawn_deadline=None
    (out/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
    shutdown_sent=False
    def shutdown():
        nonlocal forced,shutdown_sent
        if shutdown_sent or proc.poll() is not None:return
        shutdown_sent=True
        for command in control.cleanup():console(command)
        if forced:console(f"execute in minecraft:overworld run forceload remove {x0} {z0} {x1} {z1}");forced=False
        console("stop")
    try:
        with (out/"server.log").open("w",encoding="utf-8") as f:
            while time.monotonic()<deadline:
                if control.error:reason=control.error;break
                if control.expired(time.monotonic()):reason="sprint_ack_timeout";break
                if origin_deadline is not None and not origin_resolved and time.monotonic()>=origin_deadline:reason="world_spawn_query_timeout";break
                if spawn_deadline is not None and first_tick is None and time.monotonic()>=spawn_deadline:reason="registration_or_baseline_timeout";break
                if spawn_at is not None and time.monotonic()>=spawn_at:
                    console(f"execute in minecraft:overworld positioned {origin_x+.5} 0 {origin_z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival {a.actors} {a.profile} 24")
                    spawn_at=None;spawn_deadline=time.monotonic()+120
                try: line=q.get(timeout=.5)
                except queue.Empty:continue
                if line is None:reason="server_exited";break
                f.write(line);f.flush();lines.append(line);measurement.append(line);control.observe(line)
                if not started and "Done (" in line:
                    started=True;deadline=time.monotonic()+a.wall_timeout;reason="wall_timeout"
                    console("skylyn version")
                    if a.world_spawn:
                        console("execute in minecraft:overworld run skylyn field_origin");origin_deadline=time.monotonic()+60
                    else:
                        console(f"execute in minecraft:overworld run forceload add {x0} {z0} {x1} {z1}");forced=True
                        spawn_at=time.monotonic()+5
                if started and not origin_resolved:
                    anchor=re.search(r"SKYLYN_FIELD_ORIGIN x=(-?\d+) y=(-?\d+) z=(-?\d+)",line)
                    if anchor:
                        origin_x,origin_z=int(anchor.group(1)),int(anchor.group(3))
                        manifest["origin"]=[origin_x,origin_z]
                        manifest["world_spawn"]=[origin_x,int(anchor.group(2)),origin_z]
                        (out/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")
                        x0,z0=origin_x-32,origin_z-32;x1,z1=origin_x+32,origin_z+32
                        origin_resolved=True
                        console(f"execute in minecraft:overworld run forceload add {x0} {z0} {x1} {z1}");forced=True
                        spawn_at=time.monotonic()+5
                spawned=re.search(r"SkyLyn S01-L spawned (\d+)/(\d+) working actors",line)
                if spawned and (int(spawned.group(1))!=a.actors or int(spawned.group(2))!=a.actors):
                    reason="partial_spawn";break
                m=EVENT.search(line)
                if m and m.group(5)=="REGISTER":
                    registered.add(m.group(2))
                perf=PERF.search(line)
                if perf and len(registered)==a.actors:
                    last_tick=int(perf.group(1))
                    if first_tick is None:
                        first_tick=last_tick
                        for command in control.start(first_tick,time.monotonic(),int(perf.group(2))==a.actors):
                            if not console(command):control.error="sprint_console_write_failed";break
                    if last_tick-first_tick>=a.ticks:
                        reason=control.finish_reason();break
            shutdown()
            end=time.monotonic()+60
            while time.monotonic()<end:
                try:line=q.get(timeout=.5)
                except queue.Empty:
                    if proc.poll() is not None:break
                    continue
                if line is None:break
                f.write(line);lines.append(line);control.observe(line)
    except KeyboardInterrupt:reason="interrupted"
    finally:
        if proc.poll() is None:
            try:
                shutdown();proc.wait(timeout=30)
            except (OSError,subprocess.TimeoutExpired):proc.terminate()
        try:proc.wait(timeout=15)
        except subprocess.TimeoutExpired:proc.kill();proc.wait()
        # The pump may still contain final lines after Ctrl+C or fast sprint.
        # Save them as raw post-window evidence, never extend measurement.
        with (out/"server.log").open("a",encoding="utf-8") as f:
            until=time.monotonic()+3
            while time.monotonic()<until:
                try:line=q.get(timeout=.1)
                except queue.Empty:break
                if line is None:break
                f.write(line);lines.append(line);control.observe(line)
        (out/"measurement.log").write_text("".join(measurement),encoding="utf-8")
        summary=evaluate(lines);summary["gate"]=experiment_gate(measurement,a.actors,a.profile,a.ticks,reason,proc.returncode,started);summary["native_state"],state_samples=summarize(measurement,summary["gate"],a.profile,[int(m.group(1)) for line in measurement if (m:=PERF.search(line))])
        (out/"state.jsonl").write_text("".join(json.dumps(s,sort_keys=True)+"\n" for s in state_samples),encoding="utf-8")
        summary["origin_resolved"]=origin_resolved
        summary["tick_control"]=control.receipt()
        summary["field_marker"]=field_marker_check(measurement,manifest)
        summary.update({"reason":reason,"exit_code":proc.returncode,"first_server_tick":first_tick,"last_server_tick":last_tick,"startup_observed":started})
        (out/"summary.json").write_text(json.dumps(summary,indent=2),encoding="utf-8")
        print(out,reason,summary["outcomes"])
    return 0 if summary["gate"]["runtime_window_pass"] and summary["native_state"]["state_coverage_pass"] and summary["field_marker"]["valid"] else 2
if __name__=="__main__":sys.exit(main())
