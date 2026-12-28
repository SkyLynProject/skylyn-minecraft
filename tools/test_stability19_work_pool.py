"""Host source integration checks; not native behavior tests."""
import unittest
from pathlib import Path
HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class WorkPoolContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.s=HOST.read_text()
    def test_full_publication_and_actual_ranking(self):
        self.assertIn('g.profile==DelegationProfile.FULL&&!g.cx0&&g.commitments.workPool().publish(next,w.level.getGameTime())',self.s)
        self.assertIn('for(var g:w.group.commitments.workPool().goals(w.group.goals))',self.s)
        self.assertIn('!eligibleGoal(w,best)||!w.group.commitments.available(best)||!currentObjective(w,best)',self.s)
    def test_continuation_and_revocation(self):
        self.assertIn('if(replacing==null&&displaced==null)',self.s)
        self.assertIn('.continuation(w.actor.getUUID(),directRanked,closures,w.actor.hunger<=7,w.level.getGameTime())',self.s)
        self.assertIn('close(w.actor.getUUID(),m.id(),state,reason,w.level.getGameTime(),policy)',self.s)
        self.assertIn('workPool().forget(a.getUUID())',self.s)
    def test_review_boundary_keeps_safety(self):
        self.assertIn('w.blocked>=2&&!pendingHeat(w,active)&&workPoolReview(w,active,',self.s)
        self.assertIn('reviewDue&&w.blocked>=1&&!heat&&workPoolReview(w,mission,now)',self.s)
        self.assertIn('emergency.isPresent()?emergency:retrieval.isPresent()?retrieval:',self.s)
        self.assertIn('now-m.issued()>2400||m.steps()>=24||m.failures()>=5',self.s)
