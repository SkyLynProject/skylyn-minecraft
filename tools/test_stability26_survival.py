"""Host wiring contracts only; do not substitute these for Minecraft tests."""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'

class Stability26SurvivalTest(unittest.TestCase):
    def setUp(self):
        self.src = HOST.read_text(encoding='utf-8')

    def test_dry_pilot_keeps_realtime_validation_and_same_action_plant(self):
        self.assertIn('SurvivalDevelopment.earlyPlotTarget(bucketReady,naturalWater,needs.desiredPlots(),existingPlots,previousPlots,', self.src)
        self.assertIn('heldSeeds>0&&g.board.site("table").isPresent()', self.src)
        self.assertIn('if(!wet&&(!dryPilot||!cover.isAir()))return "WATER_REQUIRED";', self.src)
        self.assertIn('if(!wet&&requireReach&&!reach(w,crop,true))return "DRY_PLANT_REACH";', self.src)
        self.assertIn('if(result.equals("SOIL_TILLED")&&!waterNear(w,c.pos()))', self.src)
        self.assertIn('String planted=plant(w,c.pos());', self.src)
        self.assertIn('FoodSecurityAdvisor.rank(soils,dryPilot)', self.src)
        self.assertIn('hydration.test(p),true,true,false,false,false,near', self.src)
        self.assertIn('if(g.profile!=DelegationProfile.FULL||g.cx0||g.bucketReady||!g.farm.snapshot().isEmpty()', self.src)

    def test_existing_food_actions_and_scope_remain(self):
        self.assertIn('FoodSecurityAdvisor.survivalChoice(emergencyOffers,w.cooldown.keySet())', self.src)
        self.assertIn('g.profile==DelegationProfile.FULL&&!g.cx0?12:7', self.src)
        self.assertIn('w.actor.hunger<(w.group.profile==DelegationProfile.FULL?16:12)', self.src)
        self.assertIn('nutritionCapability.choose(a,w.level,16).isPresent()', self.src)
        self.assertIn('harvestBerries(w,c.pos())', self.src)
        self.assertIn('if(w.taskMission!=null&&!processLive(w))', self.src)

if __name__ == '__main__':
    unittest.main()
