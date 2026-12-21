#!/usr/bin/env python3
"""Portable build gate. A passing build is not a passing Minecraft experiment."""
import argparse, hashlib, pathlib, re, shutil, subprocess, sys, tempfile, zipfile
from server_research import VERSION
ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1"
def check_versions(root=ROOT):
    host=root/"neoforge-1.21.1"
    files={
        host/"build.gradle":r"(?m)^version\s*=\s*'([^']+)'",
        host/"src/main/resources/META-INF/neoforge.mods.toml":r'(?m)^version="([^"]+)"',
        host/"src/main/java/skylyn/minecraft/host/SkyLynMod.java":r"SkyLyn AR2-07 / ([^;]+);",
    }
    for path,pattern in files.items():
        match=re.search(pattern,path.read_text(encoding="utf-8"))
        if not match or match.group(1)!=VERSION:
            raise ValueError(f"Version mismatch: {path}")
REQUIRED_CLASSES=(
    "core/RecipeNeedAdvisor","core/CapabilityRegistry","core/CapabilityProcess",
    "core/CapabilitySequence","core/LocalProductionPlan","core/CollectiveWorkAdvisor",
    "core/SettlementSpaceAdvisor","core/MissionProgressBudget","core/ForestMemory","core/HusbandryAdvisor","core/EngineeringProject","core/EquipmentAdvisor","core/ResourceRecovery","core/ReturnJourney","core/BreedingPlan","core/MaterialDemandBoard","core/RangedEvidence","core/FacilitySitePlan","core/ExpeditionHints","core/MineSitePlan","core/ProductionDistricts","core/IdleWorkAdvisor","core/PlacementInteraction","core/FacilityCommitment","core/FacilityIntent","core/ReachAdvisor","core/SupportMaterialAdvisor","core/OrganizationKnowledge","core/MissionIntent","core/OrganizationArchive","core/AdviceRuntime",
    "host/SettlementSession","host/TablePlacementPort","host/RestrictedActorPlacement","host/OrganizationCheckpoint","host/NutritionCapability","host/MoveSession",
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
        subprocess.run(["javac","--release","17","-d",tmp,*map(str,src+tests)],check=True)
        for test in tests:
            subprocess.run(["java","-ea","-cp",tmp,"skylyn.minecraft.core."+test.stem],check=True,stdout=subprocess.DEVNULL)
    print(f"Core passed: {len(tests)}/{len(tests)}")
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--gradle",default="gradle",help="Installed Gradle executable/path, or wrapper")
    p.add_argument("--offline",action="store_true",help="Use cached Gradle dependencies; wrapper distribution must already exist")
    g=p.add_mutually_exclusive_group()
    g.add_argument("--verify-only",action="store_true")
    g.add_argument("--core-only",action="store_true")
    a=p.parse_args()
    try:
        check_versions()
        if not a.verify_only:
            core_tests()
            subprocess.run([sys.executable,"-m","unittest","discover","-s",str(ROOT/"tools"),"-p","test_*.py"],check=True)
            if a.core_only:
                print("CORE GATE PASSED; HOST NOT TESTED");return 0
            if a.gradle=="wrapper":
                if sys.platform=="win32":cmd=["cmd.exe","/d","/c","gradlew.bat"]
                else:cmd=["sh","./gradlew"]
            else:
                gradle=shutil.which(a.gradle)
                if not gradle: raise ValueError("Gradle not available; host compilation NOT TESTED")
                cmd=[gradle]
            subprocess.run(cmd+["clean","build","--stacktrace","--console=plain"]+(["--offline"] if a.offline else []),cwd=HOST,check=True)
        jar=verify_jar(HOST/"build/libs")
        print(f"JAR IDENTITY PASSED: {jar} SHA256={hashlib.sha256(jar.read_bytes()).hexdigest()}")
        print("Host runtime/autonomy gates remain pending.")
        return 0
    except (ValueError,OSError,subprocess.CalledProcessError,zipfile.BadZipFile) as ex:
        print(f"BUILD GATE NOT PASSED: {ex}",file=sys.stderr);return 2
if __name__=="__main__":sys.exit(main())
