"""Host source wiring contracts, not a Minecraft runtime test."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
HOST=ROOT/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class WorkToolsContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.s=HOST.read_text()
    def test_active_full_work_and_native_evidence(self):
        text=self.s.split('private List<RecipeNeedAdvisor.Root> workToolRoots(',1)[1].split('private boolean workToolPreparation(',1)[0]
        for token in ('mission==null','w.group.profile!=DelegationProfile.FULL','w.actor.hunger<=7','!currentObjective(w,mission.goal())','!candidateLive(w,c)','!known(w,c.pos())','state.is(BlockTags.LOGS)','state.is(BlockTags.MINEABLE_WITH_SHOVEL)','index.availableRecipe(name,true,false)','effectiveWorkTool(new ItemStack','readyWorkTool(w,state)'):
            self.assertIn(token,text)
        self.assertIn('WorkToolAdvisor.effective(MiningSession.supportedTool(stack),stack.getDestroySpeed(state)',self.s)
    def test_scope_and_credit(self):
        self.assertIn('terrainTask(c)||workToolPreparation(w,g,c)',self.s)
        self.assertIn('WorkToolAdvisor.professionalPreparation(advice,goal.key())&&advice.first().filter(step->ProductionContinuity.matchesCraftOffer',self.s)
        self.assertIn('case SUPPLY -> preparingTool?0:',self.s)
        self.assertIn('!a.root().heldCraftOnly()||WorkToolAdvisor.completePreparation(a)',self.s)
        self.assertIn('L3_WORK_TOOL_PREPARED',self.s)
