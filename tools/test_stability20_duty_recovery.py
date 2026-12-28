"""Host integration contracts; not a native behavior test."""
import unittest
from pathlib import Path
HOST=Path(__file__).resolve().parents[1]/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class DutyRecoveryContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.s=HOST.read_text()
    def test_only_local_exhaustion_recovers(self):
        self.assertEqual(self.s.count('SettlementWorkPool.PausePolicy.RECOVER_LOCAL'),3)
        for reason in ('bounded local planning exhausted; L2 may reassign','two survey attempts without required resource evidence or intervening productive effect','bounded steps without mission credit or verified plan progress'):
            self.assertIn('State.PAUSED,"'+reason+'",SettlementWorkPool.PausePolicy.RECOVER_LOCAL)',self.s)
        self.assertIn('closeMission(w,state,reason,SettlementWorkPool.PausePolicy.RELEASE)',self.s)
    def test_recovery_keeps_existing_guards(self):
        self.assertIn('if(replacing==null&&displaced==null){',self.s)
        self.assertIn('.deferOrdinaryAssignment(w.actor.getUUID(),directRanked,closures,w.actor.hunger<=7,w.level.getGameTime())',self.s)
        self.assertIn('w.group.materialDemands.close(m.id());w.group.stock.detach(m.id())',self.s)
        self.assertIn('w.goalCooldown.put(m.goal().key(),w.level.getGameTime()+100)',self.s)
        self.assertIn('if(emergency.isEmpty()&&retrieval.isEmpty()&&m==null)',self.s)
