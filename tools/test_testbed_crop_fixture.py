import pathlib, unittest
from testbed_crop_fixture import parse_probe, parse_fake, evaluate

ROOT=pathlib.Path(__file__).resolve().parents[1]


def line(prefix,**fields):
    return "LOG INFO " + prefix + " " + " ".join(f"{k}={str(v).lower() if isinstance(v,bool) else v}" for k,v in fields.items())


class ProbeParseTest(unittest.TestCase):
    def test_probe_types_and_nearest(self):
        p=parse_probe(line("SKYLYN_TESTFIXTURE probe",tick=300,gameTime=300,dayTime=1000,x=0,y=64,z=288,
            block="minecraft:wheat",age=2,light=15,loaded=True,shouldTick=True,forceTicks=True,
            entityTicking=True,players=1,playerList=0,nearest="SkyLynFixture",nearestFake=True,
            spawnProximity=0,hasPlayersNearby=False,naturalSpawningAllowed=True,randomTickSpeed=3))
        self.assertEqual(p["tick"],300)
        self.assertEqual(p["block"],"minecraft:wheat")
        self.assertIs(p["loaded"],True)
        self.assertIs(p["nearestFake"],True)
        self.assertEqual(p["players"],1)
        self.assertEqual(p["spawnProximity"],0)
    def test_fake_fields_parse(self):
        f=parse_fake("x SKYLYN_TESTFIXTURE fakeplayer added=true already=false present=true tick=1")
        self.assertIs(f["added"],True)
        self.assertIs(f["present"],True)
    def test_bad_probe_is_rejected(self):
        with self.assertRaises(ValueError):parse_probe("not a probe")


class EvaluateTest(unittest.TestCase):
    def base(self):
        return {"tick":100,"age":0,"light":15,"loaded":True,"shouldTick":True,"entityTicking":True,
                "forceTicks":False,"randomTickSpeed":3,"naturalSpawningAllowed":True,
                "players":0,"playerList":0,"block":"minecraft:wheat"}
    def control(self):
        return {"tick":24100,"age":0}
    def fake(self):
        return {"tick":24110,"players":1,"nearestFake":True,"nearest":"SkyLynFixture",
                "spawnProximity":1,"hasPlayersNearby":True}
    def fake_after(self):
        return {"tick":48110,"age":3}
    def test_control_pass_requires_forceload_no_force_ticks_and_no_growth(self):
        checks=evaluate(self.base(),self.control(),24000)
        self.assertTrue(all(c["ok"] for c in checks),checks)
        self.assertEqual(len(checks),12)
    def test_control_age_and_elapsed_must_hold(self):
        checks={c["name"]:c["ok"] for c in evaluate(self.base(),{"tick":24100,"age":1},24000)}
        self.assertFalse(checks["control_age_unchanged_without_player"])
        checks={c["name"]:c["ok"] for c in evaluate(self.base(),{"tick":101,"age":0},24000)}
        self.assertFalse(checks["control_elapsed_ticks_at_least_requested"])
    def test_control_expects_forceload_not_force_ticks(self):
        b=dict(self.base(),forceTicks=True)
        checks={c["name"]:c["ok"] for c in evaluate(b,self.control(),24000)}
        self.assertFalse(checks["forceload_only_not_force_ticks"])
    def test_fakeplayer_checks_and_growth(self):
        checks=evaluate(self.base(),self.control(),24000,self.fake(),self.fake_after())
        self.assertTrue(all(c["ok"] for c in checks),checks)
        self.assertEqual(len(checks),18)
    def test_fake_needs_nearby_maps_and_age_growth(self):
        f=dict(self.fake(),spawnProximity=0,hasPlayersNearby=False)
        a=dict(self.fake_after(),age=0)
        checks={c["name"]:c["ok"] for c in evaluate(self.base(),self.control(),24000,f,a)}
        self.assertFalse(checks["fakeplayer_spawn_proximity"])
        self.assertFalse(checks["fakeplayer_has_players_nearby"])
        self.assertFalse(checks["age_increased_after_fakeplayer"])
    def test_fake_after_probe_required(self):
        with self.assertRaises(ValueError):evaluate(self.base(),self.control(),24000,self.fake(),None)
    def test_source_has_property_gate(self):
        mod=(ROOT/"neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java").read_text(encoding="utf-8")
        fixture=(ROOT/"neoforge-1.21.1/src/main/java/skylyn/minecraft/host/TestFixtureCommands.java").read_text(encoding="utf-8")
        self.assertIn("Boolean.getBoolean(\"skylyn.testfixture\")",mod)
        self.assertIn("Commands.literal(\"skylyn_testfixture\")",fixture)

if __name__=="__main__":unittest.main()
