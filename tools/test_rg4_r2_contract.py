"""Offline R2 contract guards for furnace material focus, retention, pickup recovery and controlled outcrop."""
import pathlib, tempfile, unittest
ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"
CORE = ROOT / "core/src/main/java/skylyn/minecraft/core/TechnologyProgress.java"
PICKUP = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/PickupSession.java"
MOVE = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/MoveSession.java"
SKY = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java"
SUPPORT = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/TemporarySupportSession.java"
RUNNER = ROOT / "tools/rg4/run_furnace_native.py"
VERIFIER = ROOT / "tools/rg4/verify_furnace.py"
FULLSCAN = ROOT / "tools/rg4/audit_furnace_fullscan.py"
class Tests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text(encoding="utf-8")
        cls.core = CORE.read_text(encoding="utf-8")
        cls.pickup = PICKUP.read_text(encoding="utf-8")
        cls.move = MOVE.read_text(encoding="utf-8")
        cls.sky = SKY.read_text(encoding="utf-8")
        cls.support = SUPPORT.read_text(encoding="utf-8")
        cls.runner = RUNNER.read_text(encoding="utf-8")
        cls.verifier = VERIFIER.read_text(encoding="utf-8")
    def test_furnace_material_focus_wired_in_allowed_initial_and_recipe_path(self):
        self.assertIn("private boolean furnaceMaterialFocus(Worker w,Goal g,Candidate c,Option o){", self.host)
        focus = self.host.split("private boolean furnaceMaterialFocus(Worker w,Goal g,Candidate c,Option o){", 1)[1].split("private boolean allowed(", 1)[0]
        self.assertIn("if(!TechnologyProgress.furnaceMaterialRelevant(technology(w),g,o.kind(),c.item(),o.role()))return true;", focus)
        self.assertIn("var stage=technologyStage(w);", focus)
        self.assertIn("if(stage!=TechnologyProgress.Stage.FURNACE)return true;", focus)
        self.assertIn("TechnologyProgress.furnaceMaterialAllowed(true,g,stage,o.kind(),c.item(),o.role(),", focus)
        self.assertLess(focus.index("furnaceMaterialRelevant("), focus.index("technologyStage("))
        self.assertLess(focus.index("if(stage!="), focus.index("CraftBackend.plainStock("))
        self.assertIn("if(!safety(o)&&!furnaceMaterialFocus(w,g,c,o))return false;", self.host)
        self.assertIn("if(!furnaceMaterialFocus(w,g,c,o))return false;", self.host)
        self.assertIn("||neededMineral(Stage.FURNACE,item,stock);", self.core)
        self.assertIn("return stage!=Stage.FURNACE||!furnaceMaterialRelevant(technology,goal,kind,item,role)", self.core)
        self.assertIn("(kind==WorkDirector.Kind.ACQUIRE||kind==WorkDirector.Kind.PICKUP||kind==WorkDirector.Kind.HAUL)", self.core)
    def test_furnace_retention_and_safety_return_bypass(self):
        keep = self.host.split("private static int plannedKeep(", 1)[1].split("private static Map<String,Integer> terrainFree(", 1)[0]
        self.assertIn("if(m!=null&&!TechnologyProgress.bypassFurnaceRecipeRetention(tech,m.goal(),key,safetyUse)){", keep)
        self.assertIn("if(!tech||safetyUse||!s.is(Items.COBBLESTONE))return keep;", keep)
        self.assertLess(keep.index("if(!tech||safetyUse"), keep.index("technologyStage("))
        self.assertLess(keep.index("bypassFurnaceRecipeRetention"), keep.index("CraftBackend.plainStock("))
        self.assertIn("if(stage!=TechnologyProgress.Stage.FURNACE)return keep;", keep)
        self.assertIn("if(stock==null)stock=CraftBackend.plainStock(inv);", keep)
        self.assertIn("TechnologyProgress.furnaceRetention(true,stage,key,stock,false)", keep)
        self.assertIn("private static int safetySupportRetention(Worker w,net.minecraft.world.item.Item material){", self.host)
        self.assertIn("return ordinaryReserve(w,stack,inv,true);", self.host)
        support = self.host.split("private static int supportRetention(", 1)[1].split("private boolean supportLand(", 1)[0]
        self.assertNotIn("plannedKeep(w,", support)
        self.assertIn("return ordinaryReserve(w,stack,inv);", support)
        self.assertIn("int retained=(returning||escapeTrip(w.selected))?safetySupportRetention(w,item):supportRetention(w,item);", self.host)
        self.assertIn("if(count(CraftBackend.plainStock(before),key)<=retained)continue;", self.host)
        self.assertNotIn("if(count(CraftBackend.plainStock(before),key)<=supportRetention(w,item))continue;", self.host)
        self.assertIn("if(safetyUse||!technology||stage!=Stage.FURNACE||!\"minecraft:cobblestone\".equals(item))return 0;", self.core)
        floor = self.core.split("public static int furnaceRetention(boolean technology,Stage stage,String item,Map<String,Integer> stock,boolean safetyUse){", 1)[1].split("}", 1)[0]
        self.assertIn("return furnacePrepared(stock)?0:FURNACE_COBBLESTONE_COUNT;", floor)
        self.assertNotIn("mineralDeficit(", floor)
    def test_physical_place_receipts_for_support_terrain_and_return(self):
        self.assertIn('TechChainTrace.emit(actor,"PLACE",rg4Before', self.support)
        self.assertIn('"placement_role","TEMPORARY_SUPPORT"', self.support)
        self.assertIn('TechChainTrace.emit(w.actor,"PLACE",rg4Before', self.host)
        self.assertIn('"placement_role",returning?"RETURN_GAP":"TERRAIN_GAP"', self.host)
    def test_pickup_recovery_legal_stand_only(self):
        self.assertIn("boolean scopedRecovery=budgets.containsKey(j.actor.getUUID())&&allowedQuantity(j,e)>0;", self.pickup)
        self.assertIn("if(!j.actor.hasLineOfSight(e)&&!scopedRecovery){stoneCheck(j,e.getUUID(),\"LINE_OF_SIGHT\");continue;}", self.pickup)
        self.assertIn("private static boolean dropVisibleFrom", self.move)
        self.assertIn("if(!dropVisibleFrom(level,q,actor,drop))continue;", self.move)
        self.assertNotIn("||!actor.hasLineOfSight(drop)||actor.distanceToSqr(drop)>64", self.move)
        self.assertIn("if(!(j.actor.distanceToSqr(e)<=2.25))", self.pickup)
        self.assertIn("if(!j.actor.hasLineOfSight(e)){stoneCheck(j,e.getUUID(),\"LINE_OF_SIGHT\");return false;}", self.pickup)
        self.assertIn("||!destinationAvailable(actor,q)||!supported(actor.blockPosition(),q)||!stand(level,q)||!outsideThreats(q,sources)", self.move)
    def test_controlled_stone_outcrop_fixture_registered(self):
        self.assertIn("boolean rg4StoneOutcropFixture=rg4FurnaceFixture&&Boolean.getBoolean(\"skylyn.research.rg4.stoneoutcrop\");", self.sky)
        self.assertIn("SKYLYN_RG4_FIXTURE_CONTROLLED", self.sky)
        self.assertIn("kind=stone_outcrop blocks={}", self.sky)
        self.assertIn("source=initialization_fixture natural_discovery=false", self.sky)
        self.assertIn("if(rg4StoneOutcropFixture&&stoneOutcrop>=8)", self.sky)
        self.assertIn("private static int rg4BuildStoneOutcrop", self.sky)
        self.assertIn('"stone_outcrop": {"controlled": True, "material": "minecraft:stone", "blocks": 12, "source": "initialization_fixture", "natural_discovery": False}', self.runner)
        self.assertIn("skylyn.research.rg4.stoneoutcrop=true", self.runner)
    def test_verifier_keeps_refusal_and_checks_controlled_fixture(self):
        self.assertIn("unattributed sample stock change:", self.verifier)
        self.assertIn("plan controlled stone outcrop fixture missing", self.verifier)
        self.assertIn("controlled_stone_outcrop_fixture", self.verifier)
        self.assertIn("SKYLYN_RG4_FIXTURE_CONTROLLED ", self.verifier)
        self.assertIn("placement_role", self.verifier)
    def test_read_work_parses_controlled_fixture_registration(self):
        from rg4.verify_furnace import read_work
        text = "\n".join([
            '[x] SKYLYN_RG4_FIXTURE actor=11111111-1111-1111-1111-111111111111 table=-1, 64, 289 bread=32 stone_pickaxe=1 cobblestone=2 stone_outcrop=12',
            '[x] SKYLYN_RG4_FIXTURE_CONTROLLED actor=11111111-1111-1111-1111-111111111111 kind=stone_outcrop blocks=12 min=-1, 64, 291 max=1, 65, 292 pad_min=-2, 64, 288 pad_max=2, 64, 294 material=minecraft:stone source=initialization_fixture natural_discovery=false',
        ]) + "\n"
        with tempfile.TemporaryDirectory() as tmp:
            p = pathlib.Path(tmp) / "server.log"; p.write_text(text, encoding="utf-8")
            work = read_work(p)
        self.assertEqual(work["fixture"][0]["stone_outcrop"], 12)
        self.assertEqual(work["controlled_fixture"][0]["kind"], "stone_outcrop")
        self.assertEqual(work["controlled_fixture"][0]["blocks"], 12)
        self.assertEqual(work["controlled_fixture"][0]["natural_discovery"], "false")
        self.assertEqual(work["controlled_fixture"][0]["source"], "initialization_fixture")
    def test_r1f_fullscan_is_diagnostic_and_not_retroactive(self):
        self.assertTrue(FULLSCAN.is_file())
        text = FULLSCAN.read_text(encoding="utf-8")
        self.assertIn('"diagnostic_only": True, "retroactive_seal": False', text)
        self.assertIn("Original result.json verdict is preserved", text)
if __name__ == "__main__": unittest.main()
