#!/usr/bin/env python3
"""Portable build gate. A passing build is not a passing Minecraft experiment."""
import argparse, hashlib, pathlib, re, shutil, subprocess, sys, tempfile, zipfile, os, json
from server_research import VERSION
ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1"
def source_identity(root=ROOT):
    """Git evidence of the checked-out tree, not an attestation of a JAR."""
    def read(*args):
        return subprocess.run(["git","-C",str(root),*args],check=True,capture_output=True,text=True).stdout.strip()
    try:
        if pathlib.Path(read("rev-parse","--show-toplevel")).resolve()!=root.resolve():
            return {"status":"UNAVAILABLE"}
        return {"status":"OBSERVED","commit":read("rev-parse","HEAD"),
                "tree":read("rev-parse","HEAD^{tree}"),
                "clean":not bool(read("status","--porcelain","--untracked-files=normal"))}
    except (OSError,subprocess.CalledProcessError):
        return {"status":"UNAVAILABLE"}
def source_fingerprint(root=ROOT):
    """Deterministic digest of actual build and verification inputs, not a Git commit.
    Excludes outputs/caches and historical docs. Rejects symlinks in the selected files."""
    root=pathlib.Path(root)
    host=root/"neoforge-1.21.1"
    paths=set((root/"core/src").rglob("*.java"))
    paths.update(p for p in (host/"src").rglob("*") if p.is_file())
    paths.update(p for p in (host/"gradle").rglob("*") if p.is_file())
    paths.update((root/"tools").glob("*.py"))
    paths.update(host/n for n in ("build.gradle","settings.gradle","gradle.properties","gradlew","gradlew.bat"))
    paths.add(root/"settings.gradle")
    paths.add(root/"core/build.gradle")
    if not paths:raise ValueError("Missing source inputs")
    digest=hashlib.sha256()
    for p in sorted(paths,key=lambda p:p.relative_to(root).as_posix()):
        if not p.is_file() or p.is_symlink():raise ValueError(f"Missing or symlinked build input: {p}")
        name=p.relative_to(root).as_posix().encode("utf-8")
        data=p.read_bytes()
        digest.update(len(name).to_bytes(8,"big"));digest.update(name)
        digest.update(len(data).to_bytes(8,"big"));digest.update(data)
    return {"sha256":digest.hexdigest(),"files":len(paths),"scheme":"skylyn-build-input-v1"}

def require_clean(identity):
    if identity.get("status")!="OBSERVED" or identity.get("clean") is not True:
        raise ValueError("Recovery build requires a clean, identified Git worktree")
def check_versions(root=ROOT):
    host=root/"neoforge-1.21.1"
    files={
        host/"build.gradle":r"(?m)^version\s*=\s*'([^']+)'",
        host/"src/main/resources/META-INF/neoforge.mods.toml":r'(?m)^version="([^"]+)"',
        host/"src/main/java/skylyn/minecraft/host/SkyLynMod.java":r"SkyLyn S01-L / ([^;]+);",
    }
    for path,pattern in files.items():
        match=re.search(pattern,path.read_text(encoding="utf-8"))
        if not match or match.group(1)!=VERSION:
            raise ValueError(f"Version mismatch: {path}")
REQUIRED_CLASSES=(
    "core/DirectionalPerception","core/TreeWorkEvidence","core/RecipeNeedAdvisor","core/CapabilityRegistry","core/CapabilityProcess",
    "core/CapabilitySequence","core/LocalProductionPlan","core/CollectiveWorkAdvisor",
    "core/SettlementSpaceAdvisor","core/MissionProgressBudget","core/ForestMemory","core/HusbandryAdvisor","core/EngineeringProject","core/EquipmentAdvisor","core/ResourceRecovery","core/ReturnJourney","core/BreedingPlan","core/MaterialDemandBoard","core/RangedEvidence","core/FacilitySitePlan","core/ExpeditionHints","core/MineSitePlan","core/ProductionDistricts","core/IdleWorkAdvisor","core/PlacementInteraction","core/FacilityCommitment","core/FacilityIntent","core/ReachAdvisor","core/SupportMaterialAdvisor","core/OrganizationKnowledge","core/MissionIntent","core/OrganizationArchive","core/AdviceRuntime","core/SurvivalDevelopment","core/WorkshopShelter","core/PreparationContinuity","core/OpportunityWindow",
    "core/ObservedWorldMap","core/TravelMemory","core/CollectiveServiceAdvisor","core/EngineeringKnowledge","core/EngineeringTemplates",
    "core/ActionEconomics","core/EngineeringAssets","core/WorkExperience","core/TerrainStepAdvisor","core/TerrainRouteAdvisor","core/TerrainDistress","core/CommissioningAdvisor","core/ProductionContinuity","core/SurveyRetryMemory","core/InteractionPoseAdvisor","core/FacilityPreparations","core/LeadContinuity","core/BottleneckAdvisor","core/ProjectControlPlane","core/ProjectDirective","core/ProjectEvent","core/ProjectPlan","core/ForestryObservation","core/ForestryProject","core/ProjectAction","core/ProjectDelegation","core/ProjectActionReceipt","core/ProjectLedger",
    "core/L0ModuleRegistry","core/L0ObjectViews","core/MinecraftKnowledge","core/ForestryWorkJournal",
    "core/RelayReservations","core/WarehouseLedger","core/StrategicContinuity","core/StrategicStockAdvisor",
    "host/SettlementSession","host/TablePlacementPort","host/RestrictedActorPlacement","host/OrganizationCheckpoint","host/NutritionCapability","host/MoveSession",
    "host/PlayerMoveAuthority","host/MoveOperationHistory",
    "host/PickupSession","host/MiningSession","host/CombatSession",
)
def verify_jar(directory, version=VERSION):
    valid=[]
    for jar in sorted(directory.glob("*.jar")):
        with zipfile.ZipFile(jar) as z:
            names=set(z.namelist())
            if "META-INF/neoforge.mods.toml" not in names or "skylyn/minecraft/host/SkyLynMod.class" not in names:
                continue
            meta=z.read("META-INF/neoforge.mods.toml").decode()
            if 'modId="skylyn_minecraft"' not in meta or f'version="{version}"' not in meta:
                raise ValueError(f"Stale or wrong runtime JAR: {jar.name}")
            if "skylyn/minecraft/core/ProjectActionPermit.class" in names:
                raise ValueError(f"Obsolete pre-14D permit class in runtime JAR: {jar.name}")
            missing=[c for c in REQUIRED_CLASSES if "skylyn/minecraft/"+c+".class" not in names]
            if missing:raise ValueError(f"Missing integrated classes: {jar.name}: {missing}")
            valid.append(jar)
    if len(valid)!=1: raise ValueError(f"Expected exactly one runtime JAR, got {len(valid)}")
    return valid[0]
def core_tests():
    src=sorted((ROOT/"core/src/main/java").rglob("*.java"))
    tests=sorted((ROOT/"core/src/test/java").rglob("*.java"))
    if not src or not tests: raise ValueError("Missing core sources/tests")
    with tempfile.TemporaryDirectory() as tmp:
        argfile=pathlib.Path(tmp)/"sources.txt"
        argfile.write_text("\n".join('"'+p.as_posix().replace('"','\\\"')+'"' for p in src+tests)+"\n",encoding="utf-8")
        subprocess.run(["javac","--release","17","-encoding","UTF-8","-d",tmp,"@"+str(argfile)],check=True)
        for test in tests:
            subprocess.run(["java","-ea","-cp",tmp,"skylyn.minecraft.core."+test.stem],check=True,stdout=subprocess.DEVNULL)
    print(f"Core passed: {len(tests)}/{len(tests)}")
WRAPPER_SHA256="2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046"
DISTRIBUTION_URL="https://services.gradle.org/distributions/gradle-8.10.2-bin.zip"
def base36(n):
    digits="0123456789abcdefghijklmnopqrstuvwxyz"
    result=""
    while n:
        n,r=divmod(n,36);result=digits[r]+result
    return result or "0"
def wrapper_cache(home):
    # Gradle PathAssembler uses the unsigned MD5 of the distribution URI in base36.
    key=base36(int.from_bytes(hashlib.md5(DISTRIBUTION_URL.encode(),usedforsecurity=False).digest(),"big"))
    return pathlib.Path(home)/"wrapper/dists/gradle-8.10.2-bin"/key
def build_command(gradle,offline):
    if gradle!="wrapper":
        path=shutil.which(gradle)
        if not path:raise ValueError("Gradle not available; host compilation NOT TESTED")
        return [path]
    jar=HOST/"gradle/wrapper/gradle-wrapper.jar"
    if hashlib.sha256(jar.read_bytes()).hexdigest()!=WRAPPER_SHA256:
        raise ValueError("Gradle wrapper JAR checksum mismatch")
    if offline:
        home=os.environ.get("GRADLE_USER_HOME",str(pathlib.Path.home()/".gradle"))
        cache=wrapper_cache(home)
        executable=cache/"gradle-8.10.2/bin"/("gradle.bat" if sys.platform=="win32" else "gradle")
        if not executable.is_file() or not (cache/"gradle-8.10.2-bin.zip.ok").is_file():
            raise ValueError("Offline wrapper distribution not cached; use an installed Gradle path or initialize online first")
    return ["cmd.exe","/d","/c","gradlew.bat"] if sys.platform=="win32" else ["sh","./gradlew"]
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--gradle",default="wrapper",help="Installed Gradle executable/path, or wrapper")
    p.add_argument("--offline",action="store_true",help="Use cached Gradle dependencies; wrapper distribution must already exist")
    g=p.add_mutually_exclusive_group()
    g.add_argument("--verify-only",action="store_true")
    g.add_argument("--core-only",action="store_true")
    p.add_argument("--receipt",type=pathlib.Path,help="Write machine-readable build evidence")
    p.add_argument("--require-clean-source",action="store_true",help="Require unchanged clean Git identity around actual rebuild")
    a=p.parse_args()
    receipt={"version":VERSION,"core":"UNTESTED","python":"UNTESTED","host_build":"UNTESTED","jar":"UNTESTED","c2":"UNTESTED","e1":"UNTESTED"}
    try:
        check_versions()
        receipt["source_before"]=source_identity()
        receipt["inputs_before"]=source_fingerprint()
        if a.require_clean_source:
            if a.verify_only or a.core_only:raise ValueError("Clean-source recovery gate requires a real rebuild")
            require_clean(receipt["source_before"])
        if not a.verify_only:
            if not a.core_only:
                try:cmd=build_command(a.gradle,a.offline)
                except ValueError:
                    receipt["host_build"]="BLOCKED";raise
            core_tests();receipt["core"]="PASS"
            subprocess.run([sys.executable,"-m","unittest","discover","-s",str(ROOT/"tools"),"-p","test_*.py"],check=True);receipt["python"]="PASS"
            if a.core_only:
                print("CORE GATE PASSED; HOST NOT TESTED");return 0
            try:
                subprocess.run(cmd+["clean","build","--stacktrace","--console=plain"]+(["--offline"] if a.offline else []),cwd=HOST,check=True)
            except subprocess.CalledProcessError:
                receipt["host_build"]="NOT_PASSED";raise
            receipt["host_build"]="PASS"
        receipt["source_after"]=source_identity()
        receipt["inputs_after"]=source_fingerprint()
        if receipt["inputs_after"]!=receipt["inputs_before"]:raise ValueError("Build inputs changed during verification")
        if a.require_clean_source:
            require_clean(receipt["source_after"])
            if receipt["source_after"]!=receipt["source_before"]:raise ValueError("Git identity changed during build")
        jar=verify_jar(HOST/"build/libs")
        receipt["jar"]="PASS";receipt["jar_sha256"]=hashlib.sha256(jar.read_bytes()).hexdigest()
        receipt["jar_path"]=str(jar);receipt["rebuilt"]=not a.verify_only
        print(f"JAR IDENTITY PASSED: {jar} SHA256={hashlib.sha256(jar.read_bytes()).hexdigest()}")
        print("Host runtime/autonomy gates remain pending.")
        return 0
    except (ValueError,OSError,subprocess.CalledProcessError,zipfile.BadZipFile) as ex:
        receipt["error"]=str(ex)
        print(f"BUILD GATE NOT PASSED: {ex}",file=sys.stderr);return 2
    finally:
        if a.receipt:
            a.receipt.parent.mkdir(parents=True,exist_ok=True)
            a.receipt.write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf-8")
if __name__=="__main__":sys.exit(main())
