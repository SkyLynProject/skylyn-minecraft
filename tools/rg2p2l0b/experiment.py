"""One isolated L0 candidate experiment; no Minecraft, no host build, no release."""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import statistics
import subprocess
import sys
import zipfile

ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/"tools/rg2p2l0a"))
import oracle as old

BASE="6f594a22a8cf99a717d3de031e371717ff6ca6c8"
TREE="2fa35b8ca52d65eed8c5cb6d21180c6007cee43f"
A_SEAL="398f80ae6c0c36123c17f5fe7236dbb4463edbb0279067a91802c6077dbfbadb"
A_VECTOR="69fd0a33f276dbb9f278898b2d380017d246dcbe4d99e0ea6905481d5b3d9a14"
A_TSV="fb70eb3d1b4b227070a763d5b86c76f3ae89abd0d0c742df75058ca3c432bf1c"
MAP=old.MAP
CANDIDATE="e2014270c73ea01e076729be66eae4012e74679936afb9bdbeadc725cf3fca7c"
NEW={f"tools/rg2p2l0b/{name}" for name in ("experiment.py","test_experiment.py","FrontierCost.java","FrontierAdversarial.java")}
HARNESS={
 "tools/rg2p1r/FrontierBaseline.java":"aae8ecb8a81a8c2572d90b0a5726961b1273832a15ea92522268384351403237",
 "tools/rg2p2l0a/FrontierOracle.java":"b7ccf29c197706e8b69f39a6ec7cb39eca020d6e4abc980411ed31fd15f020e4",
 "tools/rg2p2l0b/FrontierCost.java":"2430bbd00f6ca1e8c0f3d510e3979e57d492d2d06712a5449deffa5f93bd8cb1",
 "tools/rg2p2l0b/FrontierAdversarial.java":"e320604b6214dabe46a555b8ffb8de51bac5476a7c4967c38294eb235f260d48",
}
WORKLOADS=("sparse_24","dense_24","boundary_1","dynamic_24")
COUNTS={"sparse_24":(2048,256),"dense_24":(2048,256),"boundary_1":(8192,2048),"dynamic_24":(2048,512)}
BASE_CASES=("empty","bound_zero_limit","bound_one","bound_all","bound_filtered","bound_mutated",
            "negative_origin","sparse_24","dense_24","dense_cap32","deny_within","deny_eligible")
EDGE_CASES=("callback_insert","callback_evict","callback_reentrant",
            "callback_stand_mutation","callback_survey_mutation","integer_wrap",
            "null_within","null_eligible","zero_limit_null","direct_unknown")
HEX=re.compile(r"[0-9a-f]{64}")
FLAGS=["-ea","-Xbatch","-Xms512m","-Xmx512m","-XX:+UseG1GC","-XX:ActiveProcessorCount=4"]
BLOCKS=7
require=old.require
sha=old.sha
seal=old.seal
digest=old.digest
write=old.write

def normalized_sha(p):
    return digest(Path(p).read_text(encoding="utf-8").encode("utf-8"))

def git(*cmd):
    return subprocess.check_output(["git","-C",str(ROOT),*cmd])

def source_lock():
    require(not git("status","--porcelain","--untracked-files=normal"),"dirty source")
    require(git("rev-parse",BASE+"^{tree}").decode().strip()==TREE,"L0A tree mismatch")
    require(git("rev-parse","HEAD^").decode().strip()==BASE,"must be direct child of L0A")
    d=git("diff","--name-status","--no-renames","-z",BASE,"HEAD").decode().split("\0")
    require(d[-1]=="" and len(d)==2*(len(NEW)+1)+1 and
            dict(zip(d[1:-1:2],d[:-1:2]))=={MAP:"M",**{n:"A" for n in NEW}},"candidate scope changed")
    before=git("show",BASE+":"+MAP).decode().replace("\r\n","\n").encode()
    require(digest(before)==old.LOCKS[MAP],"original map source mismatch")
    require(normalized_sha(ROOT/MAP)==CANDIDATE,"candidate source drift")
    require(normalized_sha(ROOT/old.HOST)==old.LOCKS[old.HOST],"host changed")
    for p,h in HARNESS.items():require(normalized_sha(ROOT/p)==h,"harness drift: "+p)
    return {"commit":git("rev-parse","HEAD").decode().strip(),"tree":git("rev-parse","HEAD^{tree}").decode().strip(),"clean":True}

def load_json(p):
    return json.loads(Path(p).read_text(encoding="utf-8-sig"))

def check_seal(p):
    d=load_json(p);body=dict(d);s=body.pop("seal_sha256",None)
    require(seal(body)["seal_sha256"]==s,"seal mismatch: "+str(p));return d

def validate_a(profile,p1r,a_dir):
    jar=old.verify_evidence(profile,p1r)
    a=old.read_sealed(a_dir/"oracle-result.json",A_SEAL)
    require(a["status"]=="EXTENDED_ORACLE_FROZEN" and a["vector_sha256"]==A_VECTOR and a["rows"]==388 and a["throw_rows"]==2 and
            a["source"]["commit"]==BASE and a["source"]["tree"]==TREE and a["source"]["clean"] is True and
            a["jar_sha256"]==old.JAR and a["java_sha256"]==old.JAVA and a["original_12_vector_sha256"]==old.VECTOR,"L0A drift")
    for i in (1,2):
        p=a_dir/f"oracle-{i}.tsv"
        require(sha(p)==A_TSV==a["transcripts"][p.name] and
                old.parse_rows(p.read_text(encoding="utf-8"))["vector_sha256"]==A_VECTOR,"oracle transcript drift")
    require(sha(a_dir/"source-capsule.zip")==a["source_capsule_sha256"],"capsule drift")
    return jar

def baseline_rows(text):
    vs=[];times=[];finished=False
    for l in text.splitlines():
        c=l.split("\t");require(not finished,"baseline trailing output")
        if c[0]=="VECTOR":
            require(len(c)==8 and len(vs)<12 and c[1]==BASE_CASES[len(vs)] and
                    all(HEX.fullmatch(c[i]) for i in (3,5,7)) and
                    0<=int(c[2])<=32 and int(c[4])>=0 and int(c[6])>=0,"baseline vector row")
            vs.append(l)
        elif c[0]=="TIMING":
            require(len(c)==6 and c[1] in WORKLOADS[:2] and c[1] not in times and
                    int(c[2])==64 and 0<int(c[4])<=int(c[3])<=int(c[5]),"baseline timing row")
            times.append(c[1])
        elif c==["FRONTIER_BASELINE_COMPLETE","12"]:
            finished=True
        else:raise ValueError("baseline invalid output")
    require(finished and len(vs)==12 and set(times)==set(WORKLOADS[:2]),"incomplete baseline")
    return digest(("\n".join(vs)+"\n").encode())

def edge_rows(text):
    ls=text.splitlines()
    require(len(ls)==11 and ls[-1]=="EDGE_COMPLETE\t10","edge completion")
    for i,l in enumerate(ls[:-1]):
        c=l.split("\t")
        status="ConcurrentModificationException" if i==3 else "NullPointerException" if i in (6,7) else "RETURN"
        require(len(c)==6 and c[:3]==["EDGE",EDGE_CASES[i],status] and HEX.fullmatch(c[3]) and HEX.fullmatch(c[4]),"edge row")
        n=int(c[5]);require(n>0 if i<5 or i==9 else n==0,"edge coverage count")
    return digest(("\n".join(ls)+"\n").encode())

def parse_cost(text,block):
    require(type(block) is int and 0<=block<BLOCKS,"cost block")
    ls=text.splitlines();require(len(ls)==len(WORKLOADS)+1 and ls[-1]==f"COST_COMPLETE\t{block}","cost completion")
    result={}
    for i,line in enumerate(ls[:-1]):
        c=line.split("\t"); name=WORKLOADS[(i+block)%len(WORKLOADS)]
        require(len(c)==12 and c[:2]==["COST",name] and re.fullmatch(r"[0-9a-f]{1,16}",c[4]),"cost row")
        warm,n=COUNTS[name]
        require((int(c[2]),int(c[3]))==(warm,n),"cost sample counts")
        times=list(map(int,c[5:]))
        require(len(times)==7 and all(0<t<10**12 for t in times),"cost round times")
        result[name]={"warm_queries":warm,"queries_per_round":n,"witness":c[4],"round_ns":times,
                      "median_round_ns":statistics.median(times)}
    return result

def order(block):
    return ("original","candidate") if block%2==0 else ("candidate","original")

def verdict(blocks):
    require(len(blocks)==BLOCKS,"missing cost blocks")
    all_stats={}
    for name in WORKLOADS:
        ratios=[];witness=set()
        for b in blocks:
            require(set(b)=={"original","candidate"},"incomplete paired block")
            a=b["original"][name];c=b["candidate"][name]
            witness.update([a["witness"],c["witness"]])
            ratios.append(c["median_round_ns"]/a["median_round_ns"])
        require(len(witness)==1,"benchmark output witness changed: "+name)
        med=statistics.median(ratios);wins=sum(x<1 for x in ratios)
        passed=(med<=.80 and wins>=5) if name in WORKLOADS[:2] else med<=1.05
        all_stats[name]={"paired_ratios":ratios,"median_paired_ratio":med,"candidate_faster_pairs":wins,
                         "output_witness":next(iter(witness)),"pass":passed}
    return {"all_cost_gates_pass":all(v["pass"] for v in all_stats.values()),"workloads":all_stats}

def run(cmd,out,name,timeout=240):
    write(out/(name+".invocation.json"),{"argv":list(map(str,cmd))})
    with (out/(name+".tsv")).open("xb") as so,(out/(name+".stderr.log")).open("xb") as se:
        rc=subprocess.run(list(map(str,cmd)),cwd=ROOT,stdout=so,stderr=se,timeout=timeout).returncode
    require(rc==0,f"{name} exit {rc}")

def collect_equivalence(out):
    data={}
    for k in ("original","candidate"):
        b=baseline_rows((out/f"{k}.baseline.tsv").read_text(encoding="utf-8"))
        a=old.parse_rows((out/f"{k}.oracle.tsv").read_text(encoding="utf-8"))["vector_sha256"]
        e=edge_rows((out/f"{k}.edge.tsv").read_text(encoding="utf-8"))
        require(b==old.VECTOR and a==A_VECTOR,f"{k} original vector/oracle mismatch")
        data[k]={"baseline":b,"oracle":a,"edge":e}
    require(data["original"]==data["candidate"],"adversarial differential mismatch")
    return data

def summarize(out):
    plan=check_seal(out/"plan.json")
    require(plan["schema"]=="rg2p2l0b-plan-v1" and plan["candidate_source_sha256_lf"]==CANDIDATE and
            plan["blocks"]==BLOCKS and plan["flags"]==FLAGS and plan["source"]["clean"] is True and
            plan["schedule"]==[list(order(i)) for i in range(BLOCKS)] and
            plan["counts"]=={k:list(v) for k,v in COUNTS.items()} and plan["rounds"]==7 and
            plan["gate"]=={"main_median_ratio_max":.80,"main_min_faster_pairs":5,"boundary_ratio_max":1.05} and
            plan["oracle_seal"]==A_SEAL and plan["original_jar_sha256"]==old.JAR and
            plan["java_sha256"]==old.JAVA and plan["release"]=="HOLD","plan drift")
    eq=collect_equivalence(out)
    eq_receipt=check_seal(out/"equivalence.json")
    require(eq_receipt["status"]=="COMPONENT_EQUIVALENCE_OBSERVED" and eq_receipt["checks"]==eq and
            eq_receipt["plan_seal"]==plan["seal_sha256"],"equivalence receipt mismatch")
    blocks=[];hashes={}
    for i in range(BLOCKS):
        block={}
        for k in order(i):
            p=out/f"block-{i}.{k}.cost.tsv"
            block[k]=parse_cost(p.read_text(encoding="utf-8"),i)
            hashes[p.name]=sha(p)
            inv=out/f"block-{i}.{k}.cost.invocation.json"
            argv=load_json(inv)["argv"]
            require(argv[1:1+len(FLAGS)]==FLAGS and argv[-3]=="FrontierCost" and argv[-1]==str(i),
                    "cost invocation drift")
            hashes[inv.name]=sha(inv)
            err=out/f"block-{i}.{k}.cost.stderr.log";hashes[err.name]=sha(err)
        blocks.append(block)
    v=verdict(blocks)
    for k in ("original","candidate"):
        for test in ("baseline","oracle","edge"):
            p=out/f"{k}.{test}.tsv";hashes[p.name]=sha(p)
    return seal({"schema":"rg2p2l0b-result-v1","status":"COMPONENT_COST_PASS" if v["all_cost_gates_pass"] else "COMPONENT_COST_HOLD",
                 "plan_seal":plan["seal_sha256"],"source":plan["source"],"equivalence":eq,
                 "cost":v,"blocks":blocks,"transcript_sha256":hashes,
                 "production_release_authorized":False,"canonical_authorized":False,"release":"HOLD"})

def execute(a):
    identity=source_lock()
    for name in ("JAVA_TOOL_OPTIONS","_JAVA_OPTIONS","JDK_JAVA_OPTIONS","JDK_JAVAC_OPTIONS"):
        require(not os.environ.get(name),f"unset injected JVM options: {name}")
    jar=validate_a(a.profile,a.p1r,a.oracle)
    java_path=shutil.which(a.java)
    require(java_path is not None and sha(java_path)==old.JAVA,"wrong original JDK")
    java=Path(java_path).resolve()
    javac=java.with_name("javac.exe" if os.name=="nt" else "javac")
    require(javac.is_file(),"sibling javac missing; no substitute")
    javac_id=sha(javac)
    a.output.mkdir(parents=True,exist_ok=False);out=a.output.resolve()
    overlay=out/"overlay";classes=out/"harness-classes";overlay.mkdir();classes.mkdir()
    # No host/Gradle build. Only the reviewed map class and offline harnesses.
    run([javac,"--release","17","-proc:none","-encoding","UTF-8","-cp",jar,"-d",overlay,ROOT/MAP],out,"compile-map")
    run([javac,"--release","17","-proc:none","-encoding","UTF-8","-cp",jar,"-d",classes,*[ROOT/p for p in HARNESS]],out,"compile-harness")
    paths={p.relative_to(overlay).as_posix():sha(p) for p in overlay.rglob("*.class")}
    expected_prefix="skylyn/minecraft/core/ObservedWorldMap"
    with zipfile.ZipFile(jar) as z:
        original_names={n for n in z.namelist() if n.startswith(expected_prefix) and n.endswith(".class")}
    require(set(paths)==original_names|{expected_prefix+"$FrontierMemo.class"},"unexpected overlay class set")
    harness_classes={p.relative_to(classes).as_posix():sha(p) for p in classes.rglob("*.class")}
    plan=seal({"schema":"rg2p2l0b-plan-v1","source":identity,"candidate_source_sha256_lf":CANDIDATE,
               "original_jar_sha256":old.JAR,"java_sha256":old.JAVA,"javac_sha256":javac_id,
               "oracle_seal":A_SEAL,"candidate_classes":paths,"harness_classes":harness_classes,
               "flags":FLAGS,"blocks":BLOCKS,"schedule":[list(order(i)) for i in range(BLOCKS)],
               "counts":COUNTS,"rounds":7,
               "gate":{"main_median_ratio_max":.80,"main_min_faster_pairs":5,"boundary_ratio_max":1.05},
               "release":"HOLD"})
    write(out/"plan.json",plan)
    cp={"original":os.pathsep.join(map(str,[classes,jar])),
        "candidate":os.pathsep.join(map(str,[classes,overlay,jar]))}
    origin={"original":jar,"candidate":overlay}
    for k in ("original","candidate"):
        for test,cls,args in (("baseline","FrontierBaseline",[]),("oracle","FrontierOracle",[origin[k]]),("edge","FrontierAdversarial",[origin[k]])):
            run([java,"-ea","-cp",cp[k],cls,*args],out,f"{k}.{test}")
    eq=collect_equivalence(out)
    write(out/"equivalence.json",seal({"status":"COMPONENT_EQUIVALENCE_OBSERVED","checks":eq,"plan_seal":plan["seal_sha256"]}))
    for i in range(BLOCKS):
        for k in order(i):
            print(f"cost block {i+1}/{BLOCKS} {k}",flush=True)
            run([java,*FLAGS,"-cp",cp[k],"FrontierCost",origin[k],str(i)],out,f"block-{i}.{k}.cost",timeout=600)
            parse_cost((out/f"block-{i}.{k}.cost.tsv").read_text(encoding="utf-8"),i)
    require(source_lock()==identity and sha(jar)==old.JAR and sha(java)==old.JAVA and sha(javac)==javac_id,"source/JDK/JAR changed")
    require(paths=={p.relative_to(overlay).as_posix():sha(p) for p in overlay.rglob("*.class")} and
            harness_classes=={p.relative_to(classes).as_posix():sha(p) for p in classes.rglob("*.class")},"compiled input changed")
    result=summarize(out);write(out/"result.json",result)
    print(result["status"],result["seal_sha256"])
    return 0 if result["cost"]["all_cost_gates_pass"] else 3

def main():
    p=argparse.ArgumentParser(description=__doc__)
    sp=p.add_subparsers(dest="cmd",required=True)
    e=sp.add_parser("execute")
    for flag in ("profile","p1r","oracle","output"):e.add_argument("--"+flag,type=Path,required=True)
    e.add_argument("--java",default="java")
    r=sp.add_parser("replay");r.add_argument("--run-dir",type=Path,required=True);r.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    try:
        if a.cmd=="execute":return execute(a)
        result=summarize(a.run_dir)
        require(result==check_seal(a.run_dir/"result.json"),"independent cost replay mismatch")
        write(a.output,result);print(result["status"],result["seal_sha256"])
        return 0 if result["cost"]["all_cost_gates_pass"] else 3
    except (ValueError,OSError,subprocess.SubprocessError,KeyError,TypeError) as exc:
        print("STOP_L0B:",exc,file=sys.stderr);return 2

if __name__=="__main__":raise SystemExit(main())
