"""RG2-P2-L0A: freeze a differential oracle on the unchanged original P1 JAR.
No production patch, host build, candidate authorization or Minecraft launch.
"""
from __future__ import annotations
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BASE = "b23996660427563da8414e3a80d7629c4db71bb8"
TREE = "a13d03815d130588d841cffd6370ac9b4b4775c7"
P1 = "31871db0e7779c11494a9dcd0622e972f6e812e8"
P1_TREE = "046414bd1ec6c7d6ba529fa28a1107bd9f41c40e"
JAR = "22a24b8db530505d207a93fd82131a8d3739c25f11498503553f73675b5a3671"
JAVA = "d5f1b9e03e298ebfb04d2326ecc1e2af3e6817f9b4d7f9f151fe856d56975650"
ATTR = "17b11ebd49710d79c748f6a280d28f7c4ad9caf71bb3a4543fdbc16e1731ab5b"
BASELINE = "fba9e04d840ebeda1cb5c82ed5005bd022dbc842abb8870b185e18665b360c33"
VECTOR = "594d9c7dfea1e0cfae86ff65712cdfc1aff7dd6bc90172101ca3b05b94b7db7a"
MAP = "core/src/main/java/skylyn/minecraft/core/ObservedWorldMap.java"
HOST = "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"
LOCKS = {MAP:"d82397348d8781eae2a95f13bfc7933423b957d9dfeffa407f44979e88fec06e",
         HOST:"de4ac1318e023f6650736125516ad3f3b8cd202799b4228e237446a5d8754e03"}
FILES = {"tools/rg2p2l0a/oracle.py", "tools/rg2p2l0a/FrontierOracle.java",
         "tools/rg2p2l0a/test_oracle.py"}
CASES = tuple(f"seed{s}.step{i}" for s in range(32) for i in range(12)) + (
    "exception.within","exception.eligible","post_exception.stateful","post_exception.mutated")
HEX = re.compile(r"[0-9a-f]{64}")

def require(ok, msg):
    if not ok: raise ValueError(msg)

def digest(data):
    return hashlib.sha256(data).hexdigest()

def sha(path):
    with Path(path).open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def canon(obj):
    return json.dumps(obj,sort_keys=True,separators=(",",":"),ensure_ascii=False,allow_nan=False).encode("utf-8")

def seal(obj):
    return {**obj,"seal_sha256":digest(canon(obj))}

def read_sealed(path, expected):
    obj=json.loads(Path(path).read_text(encoding="utf-8-sig"))
    body=dict(obj); s=body.pop("seal_sha256",None)
    require(s==expected==digest(canon(body)),f"seal mismatch: {path}")
    return obj

def write(path,obj):
    with Path(path).open("x",encoding="utf-8",newline="\n") as f:
        json.dump(obj,f,indent=2,sort_keys=True,ensure_ascii=False,allow_nan=False); f.write("\n")

def git(*args):
    return subprocess.check_output(["git","-C",str(ROOT),*args])

def source_lock():
    require(not git("status","--porcelain","--untracked-files=normal"),"dirty source")
    require(git("rev-parse",BASE+"^{tree}").decode().strip()==TREE,"P1R tree mismatch")
    require(git("rev-parse",P1+"^{tree}").decode().strip()==P1_TREE,"P1 tree mismatch")
    require(git("rev-parse","HEAD^").decode().strip()==BASE,"must be one commit directly atop P1R")
    diff=git("diff","--name-status","--no-renames","-z",BASE,"HEAD").decode().split("\0")
    require(diff[-1]=="" and len(diff)==2*len(FILES)+1 and
            set(diff[1:-1:2])==FILES and all(x=="A" for x in diff[:-1:2]),"unexpected source changes")
    for rel,expected in LOCKS.items():
        # Match prior source lock: normalized LF text, independent of worktree CRLF.
        require(digest((ROOT/rel).read_text(encoding="utf-8").encode())==expected,"source lock: "+rel)
    return {"commit":git("rev-parse","HEAD").decode().strip(),"tree":git("rev-parse","HEAD^{tree}").decode().strip(),"clean":True}

def verify_evidence(profile, p1r):
    a=read_sealed(p1r/"attribution.json",ATTR)
    b=read_sealed(p1r/"replay.json",ATTR)
    require(a==b and a["original_p1_decision_unchanged"]["status"]=="MIXED_PROFILE_NO_SINGLE_LEAD" and
            a["production_change_authorized"] is False,"P1R attribution changed")
    require(sha(p1r/"compact-events.json.gz")==a["projection_sha256"],"projection hash mismatch")
    f=a["frontier_source_path"]
    require(f["status"]=="DIRECT_SOURCE_PATH_OBSERVED" and f["direct_count"]==f["source_anchored_count"]==647 and
            f["direct_conflicting_line_count"]==f["direct_missing_line_count"]==0 and
            f["source_anchored_halves"]=={"first":264,"second":383},"frontier witness drift")
    baseline=read_sealed(p1r/"frontier"/"frontier-baseline.json",BASELINE)
    require(baseline["vector_sha256"]==VECTOR and baseline["jar_sha256"]==JAR and
            baseline["java_sha256"]==JAVA and baseline["production_change_authorized"] is False and
            sha(p1r/"frontier"/"frontier-baseline.tsv")==baseline["stdout_sha256"],"reference identity mismatch")
    r=json.loads((profile/"build-receipt.json").read_text(encoding="utf-8-sig"))
    require(r["source_before"]==r["source_after"] and r["source_before"]["commit"]==P1 and
            r["source_before"]["tree"]==P1_TREE and r["source_before"]["clean"] is True and
            r["jar_sha256"]==JAR and r["rebuilt"] is True and
            all(r[k]=="PASS" for k in ("core","python","host_build","jar")),"P1 receipt mismatch")
    jar=Path(r["jar_path"])
    require(jar.is_file() and sha(jar)==JAR,"original P1 JAR missing/changed; do not rebuild")
    return jar

def parse_rows(text):
    rows=[]
    lines=text.splitlines()
    for line in lines:
        c=line.split("\t")
        if c[0]=="ROW":
            require(len(c)==8 and len(rows)<len(CASES) and c[1]==CASES[len(rows)],"row schema/order")
            status=c[2]; count,w,e=map(int,(c[3],c[5],c[6]))
            require(HEX.fullmatch(c[4]) and HEX.fullmatch(c[7]) and w>=0 and e>=0,"row digest/counters")
            is_throw=c[1] in ("exception.within","exception.eligible")
            require((status=="THROW" and count==-1) if is_throw else (status=="RETURN" and 0<=count<=32),"row result")
            if c[1].startswith("seed"):
                step=int(c[1].split(".step")[1])
                cap=min(32,(0,1,7,24,48,24,1,32,24,48,24,3)[step])
                require(count<=cap,"step limit exceeded")
            if c[1]=="post_exception.stateful": require(w>1 and e>1,"stateful callback coverage")
            if c[1]=="exception.within": require(w==1,"within exception propagation")
            if c[1]=="exception.eligible": require(e==1 and w>=0,"eligible exception propagation")
            rows.append(line)
        elif c[0]=="ORACLE_COMPLETE":
            require(c==["ORACLE_COMPLETE",str(len(CASES)),"2"] and len(rows)==len(CASES),"completion mismatch")
            # Completion must be last; loops below explicitly reject any suffix.
            require(line==lines[-1] and lines.count(line)==1,"duplicate/trailing output")
        else:
            raise ValueError("unexpected oracle output")
    require(len(rows)==len(CASES) and lines[-1]==f"ORACLE_COMPLETE\t{len(CASES)}\t2","incomplete oracle")
    return {"rows":len(rows),"throw_rows":2,"vector_sha256":digest(("\n".join(rows)+"\n").encode()),"ordered_rows":rows}

def export_sources(out):
    # Read the frozen git object, not any editable working-tree file.
    # All tracked core sources/tests/build metadata, exact caller and build gate.
    names=git("ls-tree","-r","--name-only","-z",BASE).decode().split("\0")
    chosen=[n for n in names if n.startswith("core/") or n in (HOST,"tools/build_gate.py","tools/rg_evidence.py")]
    require(MAP in chosen and HOST in chosen,"required sources absent")
    require(any(n.startswith("core/src/test/") for n in chosen),"core tests absent")
    require(len(chosen)<=1000,"unexpectedly large source export")
    manifest={}
    with zipfile.ZipFile(out/"source-capsule.zip","x",compression=zipfile.ZIP_DEFLATED) as z:
        for n in sorted(chosen):
            data=git("show",BASE+":"+n)
            require(len(data)<=4*1024*1024,"oversized source member: "+n)
            if n in LOCKS:
                normalized=data.decode("utf-8").replace("\r\n","\n").replace("\r","\n").encode()
                require(digest(normalized)==LOCKS[n],"git object source drift: "+n)
            z.writestr(n,data)
            manifest[n]={"sha256":digest(data),"bytes":len(data)}
        z.writestr("SOURCE-MANIFEST.json",json.dumps({"base":BASE,"tree":TREE,"files":manifest},indent=2,sort_keys=True)+"\n")
    return {"source_capsule_sha256":sha(out/"source-capsule.zip"),"source_members":len(manifest)}

def freeze(args):
    identity=source_lock()
    args.output.mkdir(parents=True,exist_ok=False)
    out=args.output
    info=export_sources(out)
    jar=verify_evidence(args.profile,args.p1r)
    java=shutil.which(args.java)
    require(java is not None and sha(java)==JAVA,"original JDK identity mismatch")
    harness=Path(__file__).with_name("FrontierOracle.java")
    # Independent original-original JVMs: determinism only, no time threshold.
    # Same classpath in both processes, actual loaded class origin checked inside Java.
    vectors=[]
    for idx in (1,2):
        cmd=[java,"-ea","-cp",str(jar),str(harness),str(jar)]
        with (out/f"oracle-{idx}.tsv").open("xb") as stdout, (out/f"oracle-{idx}.stderr.log").open("xb") as stderr:
            rc=subprocess.run(cmd,cwd=ROOT,stdout=stdout,stderr=stderr,timeout=240).returncode
        require(rc==0,f"reference run {idx} exit {rc}")
        vectors.append(parse_rows((out/f"oracle-{idx}.tsv").read_text(encoding="utf-8")))
    require(vectors[0]==vectors[1],"original oracle nondeterminism, do not freeze")
    require(source_lock()==identity and sha(jar)==JAR and sha(java)==JAVA,"identity changed during oracle")
    v=vectors[0]
    result=seal({"schema":"rg2p2l0a-oracle-v1","status":"EXTENDED_ORACLE_FROZEN","source":identity,
                 "p1r_seal":ATTR,"reference_seal":BASELINE,"original_12_vector_sha256":VECTOR,
                 "jar_sha256":JAR,"java_sha256":JAVA,"harness_sha256":sha(harness),
                 "transcripts":{f"oracle-{i}.tsv":sha(out/f"oracle-{i}.tsv") for i in (1,2)},
                 "rows":v["rows"],"throw_rows":v["throw_rows"],"vector_sha256":v["vector_sha256"],
                 **info,"production_change_authorized":False,"release":"HOLD"})
    write(out/"oracle-result.json",result)
    print(result["status"],result["seal_sha256"],result["vector_sha256"])

def compare_transcripts(reference, candidate):
    # Reusable comparator for later authorized P2 candidate experiments.
    # No candidate invocation or production authorization here.
    a=parse_rows(Path(reference).read_text(encoding="utf-8"))
    b=parse_rows(Path(candidate).read_text(encoding="utf-8"))
    return {"equal":a==b,"reference_sha256":a["vector_sha256"],"candidate_sha256":b["vector_sha256"],
            "mismatch_cases":[CASES[i] for i,(x,y) in enumerate(zip(a["ordered_rows"],b["ordered_rows"])) if x!=y]}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--profile",type=Path,required=True)
    p.add_argument("--p1r",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--java",default="java")
    a=p.parse_args()
    try: freeze(a);return 0
    except (ValueError,OSError,subprocess.SubprocessError,KeyError,TypeError) as ex:
        print("STOP_ORACLE:",ex,file=sys.stderr);return 2

if __name__=="__main__": raise SystemExit(main())
