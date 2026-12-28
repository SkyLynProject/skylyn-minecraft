"""Offline source-contract guards for RG4-A-R1F (F2/F3 and verifier integration).

These are static guards that run before the authorized full NeoForge build;
the build itself compiles the modified host class. Runtime mine safety keeps
its own real checks in SettlementSession.mineCellDenial.
"""
import pathlib, unittest
ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"
VERIFIER = ROOT / "tools/rg4/verify_technology.py"

class Tests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text(encoding="utf-8")
        cls.verifier = VERIFIER.read_text(encoding="utf-8")

    def test_f2_facility_site_relaxation_is_technology_furnace_only(self):
        self.assertIn('boolean furnaceMaterial=technology(w)&&g.subject().equals("furnace")&&count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:furnace")<1;', self.host)
        self.assertIn('return canBuild(w,g.subject())&&(furnaceMaterial||w.group.facilityPlan.site(g.subject()).isPresent())&&tableTaskAvailable(w,g)&&!readyFacilityCarrier(w,g,item)&&availablePreparedUnit(w,g);', self.host)
        self.assertNotIn("(!needsSite||w.group.facilityPlan.site", self.host)
        self.assertNotIn("boolean needsSite=item==null||", self.host)

    def test_f3_staged_stair_floor_and_service_safety_remain(self):
        self.assertIn('boolean finalStairCell=stairs&&p.equals(pos(project.sectionStand()));', self.host)
        self.assertIn('var floor=stairs?(finalStairCell?p.below():service.below()):p.below(dy+1);', self.host)
        for token in ('"CELL_SERVICE_LAND"', '"CELL_SERVICE_STAND"', '"CELL_FLOOR_UNKNOWN"', '"CELL_FLOOR_NOT_STURDY"', '"CELL_FLOOR_FLUID"', '"CELL_FLOOR_FALLING"', '"CELL_DRY_NEIGHBORS"', '"CELL_LIGHTING"', '"CELL_HEIGHT_DELTA"', '"CELL_CANNOT_MINE"', '"CELL_RETURN_ROUTE"'):
            self.assertIn(token, self.host, token)
        self.assertIn("if(exact&&!mineRouteUsable(w,project))return \"CELL_RETURN_ROUTE\";", self.host)
        self.assertIn("var floor=pos(project.sectionStand()).below();", self.host)
        self.assertNotIn("var floor=pos(service).below();\n      if(known(w,floor)){", self.host)

    def test_f3_technology_mine_offer_gate_logging(self):
        self.assertIn("boolean technologyMine=technology(w)&&availableGoals.stream().anyMatch", self.host)
        self.assertIn("TECHNOLOGY_FURNACE", self.host)
        self.assertIn("boolean technologyMineMission=technology(w)&&(mission.goal().key().equals(\"FACILITY:furnace\")", self.host)
        self.assertIn("MINE_OFFER_GATE", self.host)
        self.assertIn("w.mineOfferDenialDetail", self.host)

    def test_verifier_uses_original_origin_batches(self):
        self.assertIn("for origin,qty in res.get(\"confirmed_by_origin\",{}).items():", self.verifier)
        self.assertIn("d=drops.get(origin)", self.verifier)
        self.assertIn("drops[d[\"id\"]]=", self.verifier)
        self.assertNotIn("confirmed=res[\"source_credit\"]", self.verifier)

if __name__ == "__main__":
    unittest.main()
