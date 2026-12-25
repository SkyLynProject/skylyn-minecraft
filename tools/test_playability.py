import json,pathlib,tempfile,unittest,os,zipfile
from playability_evidence import parse_effect,classify,screen,PREFIX
from playability_suite import preflight,create_fixture
from server_research import VERSION
def boundary(t,**kw):
    return {"server_tick":t,"world_tick":1000+t,"stock":{},"pos":[0,64,0],**kw}
def effect(kind,out,b,a,item=None,ok=True):
    row={"schema":1,"actor":"aa","group":"g","task":"t","kind":kind,"outcome":out,"reported_ok":ok,"before":b,"after":a}
    if item:row["item"]=item
    return row
def site(block,**kw):
    return {"site":[1,64,0],"block":block,"log":False,"mineral":False,**kw}
def perf(t):
    return f"SKYLYN_PERF tick={t} actors=1 mod_avg_ms=1 mod_max_ms=2 move_avg_ms=0 production_avg_ms=0 settlement_avg_ms=1 queue=0 catalog=ready interval_ms=50"
class EvidenceTest(unittest.TestCase):
    def test_log_gain_not_break_only(self):
        b=boundary(101,**site("minecraft:oak_log",log=True))
        a=boundary(102,**site("minecraft:air"),stock={"minecraft:oak_log":1})
        row=effect("ACQUIRE","COMPLETED",b,a,"minecraft:oak_log")
        self.assertEqual(classify(parse_effect(PREFIX+json.dumps(row))),["gathering"])
        a["stock"]={};self.assertEqual(classify(row),[])
    def test_seed_and_renew(self):
        b=boundary(101,**site("minecraft:air"),stock={"minecraft:wheat_seeds":2})
        a=boundary(102,**site("minecraft:wheat",soil="minecraft:farmland",mature=False),stock={"minecraft:wheat_seeds":1})
        self.assertEqual(classify(effect("PLANT","CROP_PLANTED",b,a)),["planting"])
        b["block"]="minecraft:wheat";b["mature"]=True;a["stock"]["minecraft:wheat"]=1
        self.assertEqual(classify(effect("HARVEST","RENEWAL_OBSERVED",b,a)),["renewal","crop_harvest"])
        b["mature"]=False;self.assertEqual(classify(effect("HARVEST","RENEWAL_OBSERVED",b,a)),[])
    def test_craft_has_consumption(self):
        b=boundary(101,stock={"log":1});a=boundary(102,stock={"board":4})
        self.assertEqual(classify(effect("PRODUCE","NATIVE_CRAFT_OBSERVED",b,a,"board")),["crafting"])
        a["stock"]["log"]=1;self.assertEqual(classify(effect("PRODUCE","NATIVE_CRAFT_OBSERVED",b,a,"board")),[])
    def test_combat_damage_vs_loss(self):
        b=boundary(101,enemy="mob",enemy_alive=True,enemy_health=20)
        a=boundary(102,enemy="mob",enemy_alive=True,enemy_health=15)
        self.assertEqual(classify(effect("DEFEND","COMBAT_NO_DAMAGE",b,a,ok=False)),["combat_damage"])
        a["enemy_alive"]=False;a["enemy_health"]=0
        self.assertEqual(classify(effect("DEFEND","COMBAT_TARGET_DEFEATED",b,a)),["combat_damage","combat_defeat"])
    def test_window_identity_receipt_and_missing(self):
        b=boundary(101,**site("minecraft:oak_log",log=True));a=boundary(102,**site("minecraft:air"),stock={"log":1})
        row=effect("ACQUIRE","COMPLETED",b,a,"log")
        lines=["SKYLYN_WORK tick=1 actor=aa task=none event=REGISTER pos=0 group=g profile=FULL",perf(100),PREFIX+json.dumps(row),
               "SKYLYN_WORK tick=1102 actor=aa task=t mission=m event=EFFECT_OBSERVED pos=0 COMPLETED kind=ACQUIRE target=x",perf(200)]
        gate={"start_server_tick":100,"end_server_tick":200,"registered":["aa"]}
        r=screen(lines,gate,"full",True);self.assertEqual(r["abilities"]["gathering"],"OBSERVED");self.assertEqual(r["abilities"]["mining"],"NOT_OBSERVED");self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(screen(lines,gate,"full",False)["abilities"]["gathering"],"INCOMPLETE")
        row["group"]="other";lines[2]=PREFIX+json.dumps(row);self.assertEqual(screen(lines,gate,"full",True)["invalid_records"],1)
    def test_missing_boundary(self):
        lines=["SKYLYN_WORK tick=1 actor=aa task=none event=REGISTER pos=0 group=g profile=FULL",perf(100),
        "SKYLYN_WORK tick=1101 actor=aa task=t mission=m event=DECISION pos=0 kind=ACQUIRE",
        "SKYLYN_WORK tick=1102 actor=aa task=t mission=m event=EFFECT_OBSERVED pos=0 COMPLETED kind=ACQUIRE target=x",perf(200)]
        gate={"start_server_tick":100,"end_server_tick":200,"registered":["aa"]}
        r=screen(lines,gate,"full",True)
        self.assertEqual(r["missing_task_boundaries"],1)
        self.assertEqual(r["abilities"]["gathering"],"INCOMPLETE")
class FixtureTest(unittest.TestCase):
    def test_copy_isolation_and_stale_output(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);t=p/"template";lib=t/"libraries/net/neoforged/neoforge/21.1.200";lib.mkdir(parents=True)
            (lib/("win_args.txt" if os.name=="nt" else "unix_args.txt")).write_text("fixture only")
            (t/"eula.txt").write_text("eula=true\n");(t/"world").mkdir();(t/"world/keep").write_text("untouched")
            out=p/"out";plan=preflight(t,out,71,24000,4,25575,1)
            self.assertFalse(out.exists())
            jar=p/"mod.jar"
            with zipfile.ZipFile(jar,"w") as z:z.writestr("META-INF/neoforge.mods.toml",f'modId="skylyn_minecraft"\nversion="{VERSION}"')
            folder=out/"fixture";fp=create_fixture(plan,folder,jar)
            self.assertFalse((folder/"world").exists());self.assertEqual((t/"world/keep").read_text(),"untouched")
            self.assertEqual(fp["seed"],"71")
            with self.assertRaises(ValueError):preflight(t,out,71,24000,4,25575,1)
            with self.assertRaises(ValueError):preflight(t,t/"new",71,24000,4,25575,1)
