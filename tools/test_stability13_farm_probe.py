"""Host wiring contracts; these are not Minecraft behavior tests."""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'

class Stability13FarmProbeTest(unittest.TestCase):
    def setUp(self):
        self.src = HOST.read_text(encoding='utf-8')
        self.farm = self.src.split('private void farmOffers(',1)[1].split('private String collectSeed(',1)[0]

    def test_only_plausible_hints_replace_local_slots(self):
        self.assertIn('FarmProbeAdvisor.selectHints(candidates,crop->', self.farm)
        self.assertIn('&&(soil.is(Blocks.GRASS_BLOCK)||soil.is(Blocks.DIRT))&&hydration.test(crop)', self.farm)
        self.assertNotIn('fallback.add', self.farm)
        self.assertIn('order,w.soilCursor,localOrder.size()', self.farm)
        self.assertIn('i<hints.size();i++', self.farm)
        self.assertIn('probes.remove(p);localProbes.remove(p);', self.farm)

    def test_memo_only_planning_native_validation_remains(self):
        self.assertEqual(self.src.count('FarmProbeAdvisor.<BlockPos>decisionMemo'), 2)
        self.assertIn('soilRejection(w,p,false,true,hydration,dryPilot)', self.farm)
        self.assertIn('return soilRejection(w,crop,requireReach,clearGrass,p->waterNear(w,p),dryPilot(w));', self.src)
        self.assertIn('soilRejection(w,c.pos(),true,true)', self.src)
        self.assertIn('soilRejection(w,crop,true,false)', self.src)
        self.assertIn('if(!wet&&(!dryPilot||!cover.isAir()))return "WATER_REQUIRED";', self.src)
        self.assertIn('!land(w,crop)||!land(w,soil)', self.src)
        self.assertIn('if(requireReach?!reach(w,target,false):!sight(w,target,false))', self.src)

    def test_survey_focus_is_not_a_new_mission(self):
        focus = self.src.split('private String groupSurveyFocus(',1)[1].split('private BlockPos mapProbe(',1)[0]
        self.assertLess(focus.index('DelegationProfile.EXPLORATION'), focus.index('urgentSurveyFood'))
        self.assertLess(focus.index('if(technology(w))'), focus.index('urgentSurveyFood'))
        self.assertLess(focus.index('urgentSurveyFood'), focus.index('if(g.materialNeed>0'))
        self.assertIn('()->heldNutrition(w,w.actor.inventory().stage())', focus)
        self.assertNotIn('assignMission(', focus)

if __name__ == '__main__':
    unittest.main()
