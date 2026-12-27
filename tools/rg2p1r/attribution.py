"""RG2-P1R: immutable P1 re-attribution, no production changes or new runtime.

Replay the old classifier exactly; expose source lines, exact call paths and
overlapping method lenses without changing old families or selecting a P2 fix.
"""
from __future__ import annotations
import argparse
from collections import Counter, defaultdict
import gzip
import hashlib
import json
import re
import shutil
from pathlib import Path
import subprocess
import sys

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / "rg2p"))
import jfr_audit as old
from build_gate import ROOT, source_identity, source_fingerprint
from rg_evidence import check_seal, read, require, seal, sha, write_new
from stream_json import RecordingStream

BASE = "31871db0e7779c11494a9dcd0622e972f6e812e8"
TREE = "046414bd1ec6c7d6ba529fa28a1107bd9f41c40e"
INPUTS = {"files": 550, "scheme": "skylyn-build-input-v1", "sha256": "b5774856555ac8c6ac8b89b2e476c9fa21eac17d1b2aac3b4c5d0567b2402325"}
JAR = "22a24b8db530505d207a93fd82131a8d3739c25f11498503553f73675b5a3671"
P1_SEAL = "18198fecab0c15bd6fff8184e13cccde48f55dfec4cbfb8fd55fad1346b3ff03"
PROFILE_SEAL = "0a4c35e401c5b1dbcbbcbc0208eea5e5ad401f8369e8ca10beb83fdf209ad186"
HISTORY_SEAL = "6ef1f0c4cce31218ed9f5ca1991d838bbf77306c353fadd4ae8845fc159e8cc1"
JSON_ID = {"sha256": "af8d01fafbaae0e6d246022277f5662bec795327d47d4880f0879aa49dfa1c42", "bytes": 1861172596, "events": 10348}
JFR_ID = {"sha256": "6302dd78434fd47182a718df392d7421a73419cac0fd16bef6fe372de5935375", "bytes": 11327808}
FILES = {"tools/rg2p1r/stream_json.py", "tools/rg2p1r/attribution.py", "tools/rg2p1r/test_attribution.py",
         "tools/rg2p1r/FrontierBaseline.java"}
JAVA_SHA = "d5f1b9e03e298ebfb04d2326ecc1e2af3e6817f9b4d7f9f151fe856d56975650"
VECTOR_SHA = "594d9c7dfea1e0cfae86ff65712cdfc1aff7dd6bc90172101ca3b05b94b7db7a"
CASES = ("empty", "bound_zero_limit", "bound_one", "bound_all", "bound_filtered", "bound_mutated",
         "negative_origin", "sparse_24", "dense_24", "dense_cap32", "deny_within", "deny_eligible")
HOST = "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"
MAP = "core/src/main/java/skylyn/minecraft/core/ObservedWorldMap.java"
SOURCE_DIGESTS = {
    HOST: "de4ac1318e023f6650736125516ad3f3b8cd202799b4228e237446a5d8754e03",
    MAP: "d82397348d8781eae2a95f13bfc7933423b957d9dfeffa407f44979e88fec06e",
}
# Source-ordered disjoint lexical regions (not disjoint L0-L4 CPU costs).
REGIONS = (
    (3280, 3298, "PREP_DEFENSE"), (3299, 3315, "EQUIPMENT_INVENTORY_PICKUP"),
    (3316, 3347, "LOCAL_RESOURCE_OFFERS"), (3348, 3387, "FACILITY_INFRASTRUCTURE_HEAT"),
    (3388, 3435, "WAREHOUSE_INSPECT_WITHDRAW"), (3436, 3444, "SEED_OFFERS"),
    (3445, 3463, "DEPOSIT_OFFERS"), (3464, 3469, "DOMAIN_OFFERS"),
    (3470, 3487, "ADVICE_GRACE"), (3488, 3502, "SURVEY_ADMISSION"),
    (3503, 3516, "BASE_RETURN"), (3517, 3519, "FRONTIER_QUERY"),
    (3520, 3541, "FRONTIER_RANK_AND_ADMISSION"), (3542, 3560, "SURVEY_FALLBACK"),
    (3561, 3575, "SURVEY_SCOPE"), (3576, 3577, "FINAL_COMMIT"),
)
MAP_CLASS = "skylyn.minecraft.core.ObservedWorldMap"
FRONTIER = MAP_CLASS + ".frontiers"
# Predeclared exact method lenses. Overlapping, never summed as a family.
LENSES = (FRONTIER, MAP_CLASS + ".unknown", MAP_CLASS + ".stands", MAP_CLASS + ".retry",
          MAP_CLASS + ".recentlySurveyed", "skylyn.minecraft.core.TravelMemory.route",
          "skylyn.minecraft.core.FrontierMemory.retry", "skylyn.minecraft.host.CraftBackend.plainStock",
          "skylyn.minecraft.core.SettlementCommitments.current", "skylyn.minecraft.core.SettlementCommitments.remaining",
          "skylyn.minecraft.core.SettlementCommitments.assigned",
          old.SETTLEMENT + ".expeditionOffers", old.SETTLEMENT + ".districtTripOffers",
          old.SETTLEMENT + ".commitBest", old.SETTLEMENT + ".ruleOffers")
KINDS = {"jdk.ExecutionSample", "jdk.NativeMethodSample"}

def source_lines(root):
    lines = {}
    for rel, expected in SOURCE_DIGESTS.items():
        # Text identity normalizes CRLF only. Full build fingerprint checked separately.
        value = (root / rel).read_text(encoding="utf-8")
        require(hashlib.sha256(value.encode("utf-8")).hexdigest() == expected, "source line map drift: " + rel)
        lines[rel] = value.splitlines()
    require("private void choose(" in lines[HOST][3279] and ".observedMap.frontiers(" in lines[HOST][3517], "choose source map drift")
    return lines

def source_lock():
    source = source_identity()
    require(source.get("clean") is True, "clean committed worktree required")
    cmd = ["git", "-C", str(ROOT)]
    tree = subprocess.check_output(cmd + ["rev-parse", BASE + "^{tree}"], text=True).strip()
    require(tree == TREE, "P1 tree mismatch")
    subprocess.run(cmd + ["merge-base", "--is-ancestor", BASE, "HEAD"], check=True, capture_output=True)
    diff = subprocess.check_output(cmd + ["diff", "--name-status", "-z", "--no-renames", BASE, "HEAD"]).decode("utf-8").split("\0")
    require(diff[-1] == "" and len(diff) == len(FILES)*2 + 1 and
            all(diff[i] == "A" for i in range(0, len(diff)-1, 2)) and
            {diff[i+1] for i in range(0, len(diff)-1, 2)} == FILES,
            "only four added RG2P1R offline files permitted")
    require(source_fingerprint() == INPUTS, "runtime build inputs changed")
    source_lines(ROOT)
    return source

def original(profile):
    audit = check_seal(read(profile / "jfr-audit.json"))
    result = check_seal(read(profile / "profile-result.json"))
    receipt = read(profile / "build-receipt.json")
    require(audit["seal_sha256"] == P1_SEAL and result["seal_sha256"] == PROFILE_SEAL, "P1 seals differ")
    require(result["jfr_audit_seal"] == P1_SEAL and result["history_seal"] == HISTORY_SEAL and
            result["status"] == audit["status"] == "MIXED_PROFILE_NO_SINGLE_LEAD" and
            result["hard_ready"] is True and result["runtime_hard_ready"] is True and
            result["source"] == result["source_identity_after"] and result["source"]["commit"] == BASE and
            result["source"]["tree"] == TREE and result["source"]["clean"] is True and
            result["jar_sha256"] == receipt["jar_sha256"] == JAR and
            receipt["source_before"] == receipt["source_after"] == result["source"] and
            receipt["inputs_before"] == receipt["inputs_after"] == INPUTS and receipt["rebuilt"] is True and
            all(receipt[k] == "PASS" for k in ("core", "python", "host_build", "jar")), "P1 source/build identity")
    require(audit["jfr_json_sha256"] == result["jfr_json_sha256"] == JSON_ID["sha256"] and
            audit["raw_jfr_sha256"] == result["raw_jfr_sha256"] == JFR_ID["sha256"], "P1 recording identity")
    return audit, result

def frame_tuple(f):
    m = f["method"]
    cls, name = old.frame_name(f)
    # Keep raw class spelling for exact original replay (old normalizes slash).
    return (m["type"]["name"], name, m.get("descriptor"), f.get("lineNumber"),
            f.get("bytecodeIndex"), f.get("type"))

def compact(events):
    """Retain all event order/counts, all relevant server frames; intern frame table."""
    frame_ids, frames, rows = {}, [], []
    for e in events:
        kind = e["type"]
        require(kind in KINDS, "unexpected event from original JFR print")
        v = e["values"]; t = v.get("sampledThread")
        tn = t.get("javaName") if isinstance(t, dict) else None
        tid, ts, truncated, ids = None, None, None, None
        if tn == "Server thread":
            tid, ts = t.get("javaThreadId"), v.get("startTime")
            trace = v.get("stackTrace")
            if isinstance(trace, dict):
                truncated = trace.get("truncated")
                if trace.get("frames") is not None:
                    ids = []
                    for f in trace["frames"]:
                        key = frame_tuple(f)
                        if key not in frame_ids:
                            frame_ids[key] = len(frames)
                            frames.append(list(key))
                        ids.append(frame_ids[key])
        rows.append([kind, tn, tid, ts, truncated, ids])
    return {"schema": "rg2p1r-compact-v1", "original_json": JSON_ID, "original_jfr": JFR_ID,
            "original_p1_seal": P1_SEAL, "frame_fields": ["class", "name", "descriptor", "line", "bci", "type"],
            "event_fields": ["kind", "thread", "thread_id", "start_time", "truncated", "stack"],
            "frames": frames, "events": rows}

def unpack(proj):
    require(proj["schema"] == "rg2p1r-compact-v1" and proj["original_json"] == JSON_ID and
            proj["original_jfr"] == JFR_ID and proj["original_p1_seal"] == P1_SEAL,
            "projection source identity mismatch")
    tbl = []
    for c, n, d, l, b, t in proj["frames"]:
        tbl.append({"method": {"type": {"name": c}, "name": n, "descriptor": d},
                    "lineNumber": l, "bytecodeIndex": b, "type": t})
    rows = []
    for k, tn, tid, ts, tr, ids in proj["events"]:
        require(k in KINDS, "unexpected compact event")
        v = {}
        if tn is not None:
            v["sampledThread"] = {"javaName": tn, "javaThreadId": tid}
        if tn == "Server thread":
            v["startTime"] = ts
            if ids is not None or tr is not None:
                require(ids is None or all(type(i) is int and 0 <= i < len(tbl) for i in ids), "invalid stack frame index")
                v["stackTrace"] = {"frames": None if ids is None else [tbl[i] for i in ids], "truncated": tr}
        rows.append({"type": k, "values": v})
    return {"recording": {"events": rows}}

def method(f):
    return ".".join(old.frame_name(f))

def region(line):
    if type(line) is not int or line <= 0:
        return "NO_SOURCE_LINE"
    for lo, hi, label in REGIONS:
        if lo <= line <= hi:
            return label
    return "OUTSIDE_CHOOSE_SOURCE"

def extract_row(e):
    v = e["values"]; t = v.get("sampledThread")
    if e["type"] != "jdk.ExecutionSample" or not t or t.get("javaName") != "Server thread":
        return None
    trace = v.get("stackTrace") or {}; frames = trace.get("frames") or []
    if not frames:
        return None
    p1 = old.classify_stack(frames)
    if p1["scope"] != "CHOOSE":
        return None
    keys = [old.frame_name(f) for f in frames]
    mod = keys.index((old.MOD, "tick"))
    settle = keys[:mod].index((old.SETTLEMENT, "tick"))
    choose = keys[:settle].index((old.SETTLEMENT, "choose"))
    local = frames[:choose]; root = frames[choose]
    direct = next((f for f in reversed(local) if old.frame_name(f)[0].startswith("skylyn.minecraft.")), None)
    methods = {method(f) for f in local}
    direct_method = method(direct) if direct is not None else "NO_DIRECT_SKYLYN_CHILD"
    line = root.get("lineNumber")
    require(p1["direct_method"] == (None if direct is None else direct_method), "projection direct method disagreement")
    return {"time": old.sample_time(v["startTime"]), "timestamp": v["startTime"], "p1": p1["family"],
            "line": line if type(line) is int and line > 0 else None, "bci": root.get("bytecodeIndex"),
            "choose_descriptor": root["method"].get("descriptor"), "region": region(line),
            "direct": direct_method, "direct_descriptor": None if direct is None else direct["method"].get("descriptor"),
            "immediate": None if not local else method(local[-1]), "leaf": method(frames[0]),
            "lenses": [m for m in LENSES if m in methods], "truncated": trace.get("truncated") is True}

def counts(rows, key):
    return dict(sorted(Counter(r[key] for r in rows).items(), key=lambda kv: (-kv[1], str(kv[0]))))

def grouped(rows, key):
    result = defaultdict(list)
    for r in rows:
        result[r[key]].append(r)
    return result

def report(obj, expected_old, source, projection_sha, lines):
    p1 = seal({**old.analyze(obj), "raw_jfr_sha256": JFR_ID["sha256"], "jfr_json_sha256": JSON_ID["sha256"]})
    require(p1["seal_sha256"] == expected_old["seal_sha256"], "original audit reproduction mismatch: no new attribution")
    rows = [r for e in obj["recording"]["events"] if (r := extract_row(e)) is not None]
    require(len(rows) == p1["decision"]["choose_samples"], "sample conservation")
    t0, t1 = min(r["time"] for r in rows), max(r["time"] for r in rows)
    mid = (t0 + t1) / 2
    for r in rows:
        r["half"] = "first" if r["time"] <= mid else "second"
    require([sum(r["half"] == h for r in rows) for h in ("first", "second")] == p1["decision"]["half_sizes"], "P1 half split mismatch")
    unknown = [r for r in rows if r["p1"] == "UNCLASSIFIED_CHOOSE"]
    stages = grouped(rows, "p1")
    require({k: len(v) for k, v in stages.items()} == p1["exclusive_choose_families"], "P1 family conservation")
    callsites = []
    # Exact region and direct-child intersection; never infer from marginals.
    for (line, bci, desc, direct, direct_desc), members in grouped_use(rows).items():
        callsites.append({"choose_line": line, "choose_bci": bci, "choose_descriptor": desc,
                          "source": lines[HOST][line-1].strip() if type(line) is int and 3280 <= line <= 3577 else None,
                          "source_region": region(line), "direct": direct, "direct_descriptor": direct_desc,
                          "n": len(members), "old_family_counts": counts(members, "p1"),
                          "halves": counts(members, "half"), "leaf_top5": Counter(r["leaf"] for r in members).most_common(5)})
    callsites.sort(key=lambda x: (-x["n"], str(x["choose_line"]), str(x["choose_bci"]), x["direct"], str(x["direct_descriptor"])))
    require(sum(c["n"] for c in callsites) == len(rows), "callsite conservation")
    lenses = {}
    for name in LENSES:
        relevant = [r for r in rows if name in r["lenses"]]
        direct = [r for r in relevant if r["direct"] == name]
        lenses[name] = {
            "inclusive_n": len(relevant), "inclusive_share_all_choose": len(relevant)/len(rows),
            "direct_n": len(direct), "direct_old_family_counts": counts(direct, "p1"),
            "inclusive_old_family_counts": counts(relevant, "p1"), "inclusive_halves": counts(relevant, "half"),
            "inclusive_regions": counts(relevant, "region"), "inclusive_direct_callers": counts(relevant, "direct"),
            "direct_regions": counts(direct, "region"), "direct_halves": counts(direct, "half"),
            "unclassified_inclusive_n": sum(r["p1"] == "UNCLASSIFIED_CHOOSE" for r in relevant),
            "unclassified_direct_n": sum(r["p1"] == "UNCLASSIFIED_CHOOSE" for r in direct),
        }
    direct = [r for r in rows if r["direct"] == FRONTIER]
    anchored = [r for r in direct if r["line"] in (3518, 3519) and not r["truncated"]]
    contradict = [r for r in direct if r["line"] is not None and r["line"] not in (3518, 3519)]
    frontier_status = ("DIRECT_SOURCE_PATH_OBSERVED" if anchored and not contradict else
                       "CALLSITE_CONFLICT_OR_UNRESOLVED" if direct else "NOT_OBSERVED")
    return seal({
        "schema": "rg2p1r-attribution-v1", "status": "ATTRIBUTION_REPLAYED",
        "release": "HOLD", "non_regression_pass": None, "gate2_pass": None,
        "source": source, "profile_source_commit": BASE, "profile_jar_sha256": JAR,
        "source_text_sha256_lf": SOURCE_DIGESTS, "original_profile_seal": PROFILE_SEAL,
        "original_audit_seal": p1["seal_sha256"], "original_p1_decision_unchanged": p1["decision"],
        "original_json": JSON_ID, "original_jfr": JFR_ID, "projection_sha256": projection_sha,
        "choose_n": len(rows), "unclassified_n": len(unknown), "old_families": p1["exclusive_choose_families"],
        "choose_regions": counts(rows, "region"), "unclassified_regions": counts(unknown, "region"),
        "unclassified_direct_children": counts(unknown, "direct"),
        "unclassified_region_by_half": {h: counts([r for r in unknown if r["half"] == h], "region") for h in ("first", "second")},
        "old_family_by_region": {k: counts(v, "region") for k, v in stages.items()},
        "source_line_missing_n": sum(r["line"] is None for r in rows),
        "source_line_outside_choose_n": sum(r["region"] == "OUTSIDE_CHOOSE_SOURCE" for r in rows),
        "exact_callsites": callsites, "exact_method_lenses_overlapping": lenses,
        "frontier_source_path": {"status": frontier_status, "direct_count": len(direct),
           "source_anchored_count": len(anchored), "direct_missing_line_count": sum(r["line"] is None for r in direct),
           "direct_conflicting_line_count": len(contradict), "source_anchored_halves": counts(anchored, "half"),
           "source_anchored_old_families": counts(anchored, "p1")},
        "optimization_target": None, "production_change_authorized": False,
        "notes": ["A second descriptive view of the same recording; not a second independent run.",
                  "Method lenses are inclusive/overlapping; do not sum. Callsite and region counts partition choose samples.",
                  "Observed source caller and bytecode index locate work; they are not operation frequency, exclusive latency, causal regression or L0-L4 timings.",
                  "P1 G1-P remains failed. A confirmed isolated L0 frontier query path permits design of a separate offline component equivalence/cost experiment, not a production fix. No change to P1 or RG1 gates."]})

def grouped_use(rows):
    out = defaultdict(list)
    for r in rows:
        out[(r["line"], r["bci"], r["choose_descriptor"], r["direct"], r["direct_descriptor"])].append(r)
    return out

def write_projection(p, projection):
    with p.open("xb") as f:
        with gzip.GzipFile(filename="", fileobj=f, mode="wb", mtime=0) as gz:
            gz.write(json.dumps(projection, ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode("utf-8"))

def read_projection(p):
    # Compact expected projection <= 32 MiB uncompressed; fail closed rather than inflate indefinitely.
    with gzip.open(p, "rb") as f:
        data = f.read(32*1024*1024+1)
    require(len(data) <= 32*1024*1024, "projection too large")
    return json.loads(data.decode("utf-8"))

def extract(a, source, expected):
    profile = a.profile_dir
    raw = profile / "server" / "profile.jfr"
    js = profile / "jfr-samples.json"
    require(raw.is_file() and raw.stat().st_size == JFR_ID["bytes"] and sha(raw) == JFR_ID["sha256"], "raw JFR identity")
    require(js.is_file() and js.stat().st_size == JSON_ID["bytes"], "original JSON length")
    require(not a.output.exists(), "output exists")
    with js.open("rb") as stream:
        decoder = RecordingStream(stream)
        projection = compact(decoder)
        require(decoder.identity() == JSON_ID, "original JSON content identity")
    obj = unpack(projection)
    lines = source_lines(ROOT)
    # Verify old classification exactly before publishing any new results.
    require(seal({**old.analyze(obj), "raw_jfr_sha256": JFR_ID["sha256"], "jfr_json_sha256": JSON_ID["sha256"]})["seal_sha256"] == expected["seal_sha256"],
            "P1 exact replay disagreement")
    a.output.mkdir(parents=True, exist_ok=False)
    packet = a.output / "compact-events.json.gz"
    write_projection(packet, projection)
    r = report(obj, expected, source, sha(packet), lines)
    require(source_lock() == source, "source changed")
    write_new(a.output / "attribution.json", r)
    print(r["status"], r["seal_sha256"], r["frontier_source_path"])
    return 0

def replay(a, source, expected):
    original_report = check_seal(read(a.report))
    require(original_report["projection_sha256"] == sha(a.projection), "projection SHA mismatch")
    r = report(unpack(read_projection(a.projection)), expected, source, sha(a.projection), source_lines(ROOT))
    require(r["seal_sha256"] == original_report["seal_sha256"], "attribution exact replay disagreement")
    require(source_lock() == source, "source changed")
    write_new(a.output, r)
    print("ATTRIBUTION_REPLAYED", r["seal_sha256"])
    return 0

def parse_baseline(path):
    rows = []; vector_lines = []; times = {}; complete = None
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        cols = line.split("\t")
        if cols[0] == "VECTOR":
            require(complete is None and len(cols) == 8 and all(re.fullmatch(r"[0-9a-f]{64}", cols[i]) for i in (3, 5, 7)),
                    "invalid vector row")
            n, w, e = (int(cols[i]) for i in (2, 4, 6))
            require(0 <= n <= 32 and w >= 0 and e >= 0, "invalid vector bounds")
            rows.append({"case": cols[1], "count": n, "ordered_output_sha256": cols[3],
                         "within_calls": w, "within_trace_sha256": cols[5], "eligible_calls": e,
                         "eligible_trace_sha256": cols[7]})
            vector_lines.append(line)
        elif cols[0] == "TIMING":
            require(complete is None and len(cols) == 6 and cols[1] not in times, "invalid timing row")
            n, median, low, high = map(int, cols[2:])
            require(n == 64 and 0 < low <= median <= high, "invalid timing bounds")
            times[cols[1]] = {"queries_per_round": n, "median_round_ns": median, "min_round_ns": low, "max_round_ns": high}
        elif cols[0] == "FRONTIER_BASELINE_COMPLETE":
            require(complete is None and len(cols) == 2, "duplicate baseline completion")
            complete = int(cols[1])
        else:
            raise ValueError("unexpected baseline output")
    require(tuple(r["case"] for r in rows) == CASES and complete == len(CASES) and set(times) == {"sparse_24","dense_24"},
            "incomplete component vector coverage")
    digest = hashlib.sha256(("\n".join(vector_lines)+"\n").encode("utf-8")).hexdigest()
    # Local reference uses the same untouched core source; mismatch is a hold,
    # not permission to rewrite vectors. No timing comparison across JDKs.
    require(digest == VECTOR_SHA, "reference vector disagreement")
    return {"vector_sha256": digest, "vectors": rows, "timing_diagnostic_only": times}

def baseline(a, source):
    r = check_seal(read(a.report)); replayed = check_seal(read(a.replay_report))
    require(r["seal_sha256"] == replayed["seal_sha256"] and r["schema"] == "rg2p1r-attribution-v1" and
            r["status"] == "ATTRIBUTION_REPLAYED" and r["original_audit_seal"] == P1_SEAL and
            r["source"] == source and r["production_change_authorized"] is False, "attribution replay needed")
    f = r["frontier_source_path"]
    require(not a.output.exists(), "output exists")
    if f["status"] != "DIRECT_SOURCE_PATH_OBSERVED" or not all(f["source_anchored_halves"].get(h, 0)>0 for h in ("first","second")):
        a.output.mkdir(parents=True, exist_ok=False)
        write_new(a.output/"frontier-baseline.json", seal({"schema":"rg2p1r-component-v1","status":"BASELINE_NOT_AUTHORIZED",
                                  "source":source,"attribution_seal":r["seal_sha256"],"release":"HOLD"}))
        print("BASELINE_NOT_AUTHORIZED")
        return 3
    receipt = read(a.profile_dir / "build-receipt.json")
    jar = Path(receipt["jar_path"])
    java = shutil.which(a.java)
    require(java is not None and sha(java) == JAVA_SHA, "original P1 java identity")
    require(jar.is_file() and sha(jar) == JAR, "preserved P1 JAR absent or changed; no rebuild")
    harness = Path(__file__).with_name("FrontierBaseline.java")
    # Separate adjacent output directory, no Minecraft launch, no class file in repo.
    out = a.output
    out.mkdir(parents=True, exist_ok=False)
    cmd = [java, "-ea", "-cp", str(jar), str(harness)]
    with (out/"frontier-baseline.tsv").open("x", encoding="utf-8") as stdout, (out/"frontier-baseline.stderr.log").open("x", encoding="utf-8") as stderr:
        rc = subprocess.run(cmd, cwd=ROOT, stdout=stdout, stderr=stderr, timeout=180).returncode
    require(rc == 0, "component source-launch failure; preserve logs")
    data = parse_baseline(out/"frontier-baseline.tsv")
    require(source_lock() == source and sha(jar) == JAR and sha(java) == JAVA_SHA, "component source identity changed")
    result = seal({"schema":"rg2p1r-component-v1", "status":"FRONTIER_REFERENCE_VECTORS_OBSERVED",
                   "release":"HOLD", "source":source, "attribution_seal":r["seal_sha256"],
                   "jar_sha256":JAR,"java_sha256":JAVA_SHA, "harness_sha256":sha(harness),
                   "stdout_sha256":sha(out/"frontier-baseline.tsv"), **data,
                   "non_regression_pass":None,"gate2_pass":None,"production_change_authorized":False})
    write_new(out/"frontier-baseline.json",result)
    print(result["status"],result["seal_sha256"])
    return 0

def main():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="command", required=True)
    for mode in ("extract", "replay", "baseline"):
        a = sub.add_parser(mode)
        a.add_argument("--profile-dir", type=Path, required=True)
        a.add_argument("--output", type=Path, required=True)
        if mode == "replay":
            a.add_argument("--projection", type=Path, required=True)
            a.add_argument("--report", type=Path, required=True)
        elif mode == "baseline":
            a.add_argument("--report", type=Path, required=True)
            a.add_argument("--replay-report", type=Path, required=True)
            a.add_argument("--java", default="java")
    a = p.parse_args()
    try:
        expected, _ = original(a.profile_dir)
        source = source_lock()
        if a.command == "extract":
            return extract(a, source, expected)
        if a.command == "replay":
            return replay(a, source, expected)
        return baseline(a, source)
    except (OSError, ValueError, KeyError, TypeError, IndexError, subprocess.SubprocessError) as ex:
        print("RG2P1R BLOCKED:", ex, file=sys.stderr)
        return 2

if __name__ == "__main__":
    sys.exit(main())
