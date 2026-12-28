"""Host wiring guard, not a replacement for native furnace integration tests."""
from pathlib import Path
import unittest

HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'

class PaidHeatContinuityContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text(encoding='utf-8')

    def between(self, start, end):
        return self.host.split(start, 1)[1].split(end, 1)[0]

    def test_paid_retention_does_not_depend_on_engineering_project(self):
        body = self.between('var pending=g.heat;', '// Forecast may suppress')
        self.assertIn('paidHeatRetention(owner,active)', body)
        self.assertIn('owner.group==g', body)
        self.assertNotIn('engineeringProject(', body)
        self.assertNotIn('goals.add(', body)
        helper = self.between('private Optional<StrategicContinuity.Retention> paidHeatRetention(', 'private boolean heatCandidateLive(')
        self.assertIn('pendingHeat(w,m)', helper)
        self.assertIn('!live(w)', helper)
        self.assertIn('StrategicContinuity.retainPaidHeat(', helper)
        self.assertIn('furnaceAuthorized(w,h.pos())', helper)
        self.assertIn('w.group.profile.permits(m.goal())', helper)

    def test_live_check_precedes_cached_retention(self):
        body = self.between('private String objectiveStatus(', 'private boolean currentObjective(')
        self.assertIn('paidHeatRetention(w,mission)', body)
        self.assertLess(body.index('!w.group.profile.permits(goal)'), body.index('paidHeatRetention(w,mission)'))
        self.assertLess(body.index('paidHeatRetention(w,mission)'), body.index('retainedMissions.get('))
        self.assertIn('r.matches(mission,null,goal,true)', body)
        self.assertIn('Reason.PAID_HEAT)return "HEAT_RETENTION_INVALID"', body)

    def test_retrieval_requires_exact_paid_batch_and_native_submission_check(self):
        body = self.between('private boolean heatCandidateLive(', 'private void closeMission(')
        for check in ('mayInspect(w.actor.getUUID(),m.id()', 'h.pos().equals(c.pos())', 'spec().output(),c.item()', 'spec().quantity()==c.quantity()', 'currentObjective(w,m.goal())', 'furnaceAuthorized(w,h.pos())'):
            self.assertIn(check, body)
        allowed = self.between('private boolean allowed(', 'if(directedTrip(c)&&!leadAllowed(')
        self.assertIn('heatCandidateLive(w,c,m)&&intentAllows(w,g,c)', allowed)
        submit = self.between('if(collectHeat(c)){\n           var h=w.group.heat;', 'String result=NativeHeat.inspectCollect(')
        self.assertIn('parent.id().equals(w.taskMission)', submit)
        self.assertIn('heatCandidateLive(w,c,parent)', submit)

    def test_pending_batch_only_allows_emergency_or_retrieval_at_decision(self):
        body = self.between('var heatOwner=m;', 'List<Candidate> assigned=null;')
        self.assertIn('!heatCandidateLive(w,c,heatOwner)||!intentAllows', body)
        self.assertIn('pendingHeat(w,m)&&emergency.isEmpty()&&retrieval.isEmpty()', body)
        self.assertIn('IdleWorkAdvisor.Reason.HEAT_PENDING;return;', body)
        self.assertIn('emergency.isPresent()?emergency:retrieval.isPresent()?retrieval:', self.host)

if __name__ == '__main__':
    unittest.main()
