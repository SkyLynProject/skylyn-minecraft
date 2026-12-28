"""Host must use quantity-aware native dependency hints without granting execution."""
from pathlib import Path
import unittest

HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'

class EarlyDependencyContractTest(unittest.TestCase):
    def test_furnace_tool_advice_uses_actual_counts_and_observed_blocked_sources(self):
        text = HOST.read_text(encoding='utf-8')
        body = text.split('private List<RecipeNeedAdvisor.Root> roots(', 1)[1].split('private AdviceRuntime.Scope adviceScope', 1)[0]
        self.assertIn('index.blockedSingleInput(product,stock,sources,blockedInputs,true)', body)
        self.assertIn('w.level.getGameTime()-r.at()<=400&&inside(w,r.pos())&&!canMine(w,r.state())', body)
        self.assertIn('if(count(stock,tool)<1)roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,1,g.priority()-1))', body)
        self.assertNotIn('boolean materialPresent=', body)
    def test_missing_material_targets_keep_existing_mission_and_delivery_gates(self):
        text = HOST.read_text(encoding='utf-8')
        body = text.split('private boolean ruleOffers(', 1)[1].split('private void rememberPlanOffer(', 1)[0]
        self.assertIn('mission!=null&&!best.containsKey(mission.goal().key())&&w.adviceFuture==null&&sources.equals(w.adviceSources)', body)
        self.assertIn('advice.status()==RecipeNeedAdvisor.Status.NO_PLAN', body)
        self.assertIn('RecipeNeedAdvisor.missingMaterialTargets(hints,advice.missing(),stock,sources)', body)
        self.assertIn('requestMaterial(w,mission,missing,stock)', body)
        request = text.split('private void requestMaterial(', 1)[1].split('private void requestSupport(', 1)[0]
        self.assertIn('!g.profile.permits(m.goal())||!currentObjective(w,m.goal())', request)
        self.assertIn('Math.max(0,Math.min(16,e.getValue())-count(stock,key))', request)
        self.assertIn('g.stock.available(wh.store(),key,now,STOCK_AGE)>0', request)
        self.assertIn('g.materialDemands.canRequest(m.id())', request)
