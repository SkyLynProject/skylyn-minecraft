"""Static Host integration contracts; actual forestry requires a native test."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
HOST=ROOT/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class ForestryContinuationContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.s=HOST.read_text()
    def test_observed_remainder_uses_existing_resource_gates(self):
        s=self.s
        refresh=s.split('private void refreshStem(',1)[1].split('private BlockPos firstObstruction(',1)[0]
        for token in ('processLive(w)','!known(w,p)','!sight(w,p,state.isAir())','!land(w,p)','!resourceSurfaceSafe(w,p)','tree.observe(resourceCell(p),TreeWorkEvidence.Observation.SAME_LOG)','publishResource(w,new Seen('):
            self.assertIn(token,refresh)
        self.assertIn('forestryContinuation(w,x,now)',s)
        self.assertIn('forestryContinuations.contains(p)?45:treeStartBonus(w,p)',s)
        self.assertIn('!w.level.getBlockState(p).equals(s.state())||!sight(w,p,false)||!land(w,p)',s)
        self.assertIn('log&&!treeCandidate(w,p)',s)
    def test_side_access_reuses_native_checks(self):
        s=self.s
        self.assertIn('w.treeWork.preferSideAccess(from,destination)',s)
        self.assertIn('if(sideFirst&&approachSupportBase(w,target,origin,tried,query))return true;',s)
        helper=s.split('private boolean approachSupportBase(',1)[1].split('private void reportReach(',1)[0]
        for token in ('supportAuthorized(w)','!walkStand(w,q)','!walkSight(w,q)','!move.destinationAvailable(w.actor,q)','!MoveSession.supported(origin,q)','TemporarySupportSession.feasibleBase','supportLand(w,p)','supportRetention(w,item)','startMove(w,q)'):
            self.assertIn(token,helper)
