#!/usr/bin/env python3
"""One fresh server for RG4-A-R1F: STONE_PICK_TO_FURNACE_NATIVE_OBSERVED.
Only fixture spawn (food 32, stone pickaxe, 2 cobblestone, real placed table),
forceload, a server-side furnace block probe and stop are controlled. No item,
task or furnace placement commands are sent by the runner."""
import argparse, hashlib, json, os, pathlib, queue, re, shutil, subprocess, sys, threading, time, zipfile
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import build_gate as bg
import playability_suite as ps
from server_research import digest
try:
    from .verify_technology import PREFIX, FURNACE
    from .verify_furnace import MAX_TICKS, SEED, FOOD, RADIUS, PROBE_MARKER, replay_result, read_work, read_records
except ImportError:
    from verify_technology import PREFIX, FURNACE
    from verify_furnace import MAX_TICKS, SEED, FOOD, RADIUS, PROBE_MARKER, replay_result, read_work, read_records
def require(ok, msg):
    if not ok: raise ValueError(msg)
def save(p, data):
    p.write_text(json.dumps(data, sort_keys=True, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
def launch_plan(a):
    identity = bg.source_identity(); inputs = bg.source_fingerprint(); bg.require_clean(identity)
    receipt = json.loads(a.receipt.read_text(encoding="utf-8"))
    require(all(receipt.get(k) == "PASS" for k in ("core", "python", "host_build", "jar")) and receipt.get("rebuilt") is True, "full fresh build gate required")
    require(receipt.get("source_before") == receipt.get("source_after") == identity and receipt.get("inputs_before") == receipt.get("inputs_after") == inputs, "source/input drift")
    jar = bg.verify_jar(bg.HOST / "build/libs").resolve()
    require(jar == a.jar.resolve() and digest(jar) == receipt.get("jar_sha256") == a.jar_sha256, "JAR identity mismatch")
    with zipfile.ZipFile(jar) as z:
        require(all(x in z.namelist() for x in ("skylyn/minecraft/core/TechnologyProgress.class", "skylyn/minecraft/host/TechChainTrace.class")), "not RG4 assembled candidate")
    require(not a.output.exists() and not a.output.is_symlink(), "output must not exist")
    require(not a.output.resolve().is_relative_to(bg.ROOT) and not a.output.resolve().is_relative_to(a.template.resolve()), "output must be independent of source and template")
    require(not any(os.environ.get(k) for k in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS")), "clean Java options required")
    java = shutil.which(a.java); require(java is not None, "Java not available")
    plan = ps.preflight(a.template, a.output, SEED, MAX_TICKS, 4, a.port, 1, actor_counts="1", world_spawn=True)
    plan.update({"work_radius": RADIUS, "profile": "technology", "initial_food": FOOD, "screen": "RG4_A_R1F_STONE_PICK_TO_FURNACE", "batch": "RG4-A-R2",
                 "fixture": {"stone_pickaxe": 1, "cobblestone": 2, "crafting_table": "real_placed", "furnace_coal_iron": "none",
                             "stone_outcrop": {"controlled": True, "material": "minecraft:stone", "blocks": 12, "source": "initialization_fixture", "natural_discovery": False}},
                 "source": identity, "inputs": inputs, "receipt_sha256": digest(a.receipt), "jar_sha256": digest(jar), "jar": str(jar),
                 "java": str(pathlib.Path(java).resolve()), "java_sha256": digest(pathlib.Path(java).resolve()),
                 "java_version": subprocess.run([java, "-version"], capture_output=True, text=True, check=True).stderr,
                 "tools": {p.name: digest(p) for p in pathlib.Path(__file__).parent.glob("*.py")}, "startup_timeout_s": 300, "wall_timeout_s": 3600, "retry": False})
    return plan, jar
def run(a, plan, jar):
    out = a.output.resolve(); out.mkdir(parents=True, exist_ok=False); save(out / "plan.json", plan)
    shutil.copyfile(a.receipt, out / "build-receipt.json")
    folder = out / "server"; settings = ps.create_fixture(plan, folder, jar); save(out / "fixture-fingerprint.json", settings)
    fixture_properties = ["skylyn.research.rg4.furnacefixture=true", "skylyn.research.rg4.stoneoutcrop=true"]
    cmd = [plan["java"], "-Dskylyn.research.snapshot=true", "-Dskylyn.research.techchain=true", f"-Dskylyn.research.techchain.initial_food={FOOD}"] + ["-D" + p for p in fixture_properties] + ["@user_jvm_args.txt", "@" + plan["native"], "nogui"]
    save(out / "launch.json", {"argv": cmd, "cwd": str(folder), "jar_sha256": digest(jar), "fixture_property": fixture_properties[0], "fixture_properties": fixture_properties})
    proc = subprocess.Popen(cmd, cwd=folder, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, encoding="utf-8", errors="replace", bufsize=1)
    q = queue.Queue()
    def pump():
        try:
            for line in proc.stdout: q.put(line)
        finally: q.put(None)
    reader = threading.Thread(target=pump); reader.start()
    writes = []; stop_attempts = []; spawn_count = 0; start_tick = None; last_world = None; anchor = None; forced = None; probe_sent = None; probe_seen = False; furnace_site = None
    reason = "STARTUP_TIMEOUT"; start_deadline = time.monotonic() + 300; deadline = start_deadline; started = False
    def console(command):
        require(proc.poll() is None, "server stopped before command")
        proc.stdin.write(command + "\n"); proc.stdin.flush(); writes.append(command)
        with (out / "console-commands.jsonl").open("a", encoding="utf-8") as f: f.write(json.dumps({"command": command, "written": True}) + "\n")
    def stop():
        if proc.poll() is not None: return
        if forced:
            try: console("execute in minecraft:overworld run forceload remove " + forced)
            except (OSError, ValueError): pass
        try: console("stop"); stop_attempts.append("stop_sent")
        except (OSError, ValueError): stop_attempts.append("stop_failed")
    try:
        with (out / "server.log").open("w", encoding="utf-8") as log, (out / "measurement.log").open("w", encoding="utf-8") as measured:
            spawn_deadline = None; spawn_at = None; origin_deadline = None
            while time.monotonic() < deadline:
                if spawn_at is not None and time.monotonic() >= spawn_at:
                    x, y, z = anchor
                    console(f"execute in minecraft:overworld positioned {x+.5} 0 {z+.5} positioned over motion_blocking_no_leaves run skylyn spawn_survival 1 technology {RADIUS}")
                    spawn_at = None; spawn_count += 1; spawn_deadline = time.monotonic() + 120
                if origin_deadline is not None and anchor is None and time.monotonic() > origin_deadline: reason = "ORIGIN_TIMEOUT"; break
                if spawn_deadline is not None and start_tick is None and time.monotonic() > spawn_deadline: reason = "SPAWN_TIMEOUT"; break
                try: line = q.get(timeout=.25)
                except queue.Empty: continue
                if line is None: reason = "SERVER_EXITED"; break
                log.write(line); measured.write(line)
                if not started and "Done (" in line:
                    started = True; reason = "WALL_TIMEOUT"; deadline = time.monotonic() + 3600
                    console("skylyn version"); console("execute in minecraft:overworld run skylyn field_origin"); origin_deadline = time.monotonic() + 60
                if anchor is None:
                    m = re.search(r"SKYLYN_FIELD_ORIGIN x=(-?\d+) y=(-?\d+) z=(-?\d+)", line)
                    if m:
                        anchor = tuple(map(int, m.groups())); x, y, z = anchor; forced = f"{x-80} {z-80} {x+80} {z+80}"
                        console("execute in minecraft:overworld run forceload add " + forced); spawn_at = time.monotonic() + 5
                if PROBE_MARKER in line and "say RG4_R1F_FURNACE_PRESENT" not in line:
                    probe_seen = True
                    if start_tick is not None: reason = "FIRST_NATIVE_FURNACE_PLACED_PROBE_CONFIRMED"; break
                if PREFIX in line:
                    e = json.loads(line.split(PREFIX, 1)[1]); kind = e["event"]; last_world = e["world_tick"]
                    if kind == "START":
                        require(start_tick is None and spawn_count == 1, "multiple or unexpected start"); start_tick = last_world
                    if kind == "DEATH": reason = "DEATH"; break
                    if kind == "PLACE" and e.get("item") == FURNACE and furnace_site is None:
                        furnace_site = e.get("site"); fx, fy, fz = furnace_site
                        probe_sent = f"execute in minecraft:overworld if block {fx} {fy} {fz} minecraft:furnace run say {PROBE_MARKER}"
                        console(probe_sent)
                    if start_tick is not None and last_world - start_tick >= MAX_TICKS: reason = "BUDGET_REACHED"; break
                if "SKYLYN_RG4_TRACE_ERROR" in line: reason = "TRACE_ERROR"; break
            measured.flush(); log.flush()
    except (KeyboardInterrupt, ValueError, KeyError, TypeError, OSError) as ex:
        reason = "RUN_ERROR:" + str(ex)
    finally:
        stop()
        try: proc.wait(timeout=60)
        except subprocess.TimeoutExpired:
            proc.terminate(); stop_attempts.append("terminate_owned")
            try: proc.wait(timeout=15)
            except subprocess.TimeoutExpired: proc.kill(); stop_attempts.append("kill_owned"); proc.wait()
        reader.join(timeout=20)
        with (out / "server.log").open("a", encoding="utf-8") as log:
            while True:
                try: line = q.get_nowait()
                except queue.Empty: break
                if line is not None: log.write(line)
        meta = {"reason": reason, "pid": proc.pid, "process_exited": proc.poll() is not None, "reader_joined": not reader.is_alive(),
                "exit_code": proc.returncode, "start_world_tick": start_tick, "end_world_tick": last_world, "spawn_count": spawn_count,
                "world_spawn": anchor, "stop_attempts": stop_attempts, "commands": writes, "probe_sent": probe_sent, "probe_seen": probe_seen, "furnace_site": furnace_site,
                "server_log_sha256": digest(out / "server.log"), "measurement_log_sha256": digest(out / "measurement.log"), "console_sha256": digest(out / "console-commands.jsonl") if (out / "console-commands.jsonl").exists() else None}
        save(out / "meta.json", meta)
    report = replay_result(out); save(out / "result.json", report)
    print(report["status"], report["missing"], report["issues"]); return 0 if report["status"] == "RG4_FURNACE_TARGET_OBSERVED" else 2
def main():
    if len(sys.argv) > 1 and sys.argv[1] == "replay":
        p = argparse.ArgumentParser(description="Independent RG4-A-R1F replay"); p.add_argument("replay"); p.add_argument("--run", required=True, type=pathlib.Path); p.add_argument("--out", required=True, type=pathlib.Path); a = p.parse_args()
        if a.out.exists(): p.error("replay output exists")
        try:
            report = replay_result(a.run); save(a.out, report); print(report["status"]); return 0 if report["status"] == "RG4_FURNACE_TARGET_OBSERVED" else 2
        except (ValueError, OSError, KeyError, TypeError) as ex: print("RG4 R1F REPLAY REFUSED:", ex, file=sys.stderr); return 2
    p = argparse.ArgumentParser(description=__doc__)
    for name in ("template", "output", "receipt", "jar"): p.add_argument("--" + name, type=pathlib.Path, required=True)
    p.add_argument("--jar-sha256", required=True); p.add_argument("--java", default="java"); p.add_argument("--port", type=int, default=25577)
    p.add_argument("--execute", action="store_true", help="Explicitly authorize one fresh world")
    a = p.parse_args()
    try:
        plan, jar = launch_plan(a)
        if not a.execute: print(json.dumps(plan, indent=2)); return 0
        return run(a, plan, jar)
    except (ValueError, OSError, KeyError, subprocess.SubprocessError) as ex: print("RG4 R1F STOP:", ex, file=sys.stderr); return 2
if __name__ == "__main__": sys.exit(main())
