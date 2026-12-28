"""Static host integration checks; actual NeoForge behavior needs a native run."""
from pathlib import Path
import unittest
HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class MineContinuationContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.s = HOST.read_text()
    def test_terminal_mine_keeps_bounded_service_opportunity(self):
        self.assertIn('g.mineSite.continuationPending(now,g.mineProgressAt))return;', self.s)
        self.assertIn('else if(mineGoal(w,goal)&&mineServicePending(w))destinations.add', self.s)
        self.assertIn('!project.continuationPending(now,w.group.mineProgressAt)', self.s)
    def test_mine_travel_identity_and_live_checks(self):
        self.assertIn('"mine-service:"+w.group.mineSite.id()+":"', self.s)
        self.assertIn('p.serviceMatches(projectId,resourceCell(dest),now,w.group.mineProgressAt)', self.s)
        self.assertIn('&&land(w,dest)&&walkStand(w,dest)&&mineRouteUsable(w,p)&&mineServiceAvailable(w)', self.s)
        self.assertIn('districtDestinationLive(w,mission.goal(),w.selected)', self.s)
        self.assertIn('districtDestinationLive(w,mission.goal(),c)', self.s)
        self.assertIn('districtDestinationLive(w,g,c)', self.s)
    def test_service_travel_is_not_facility_placement(self):
        self.assertIn('boolean facility=goal.purpose()==Purpose.FACILITY&&!mineService;', self.s)
        self.assertEqual(self.s.count('boolean facility=districtTrip(c)&&!mineDistrictTrip(c)&&goal!=null&&goal.purpose()==Purpose.FACILITY;'),2)
        self.assertIn('nextDistrictLeg(w,dest,mineService)', self.s)
        self.assertIn('q->exact?q.equals(dest):q.distSqr(dest)<=16', self.s)
    def test_preserve_lighting_and_unknown_effect_fence(self):
        self.assertIn('if(g.mineSite!=null&&(!g.mineSite.terminal()||mineServicePending(w)))anchors.add', self.s)
        self.assertIn('restrictedMutationFences.add(interactionSite(w,w.selected.pos()));', self.s)
        self.assertIn('w.selected.offer().target().equals("mine-project:"+project.id()+":"+w.selected.pos().toShortString())', self.s)
        self.assertIn('project.seal();w.group.mineProgressAt=w.level.getGameTime();', self.s)
        self.assertIn('!mineCandidateMatches(project,w.selected)||!processLive(w)', self.s)
        self.assertIn('if(w.returnJourney==null&&w.activeAidDependency==null', self.s)
