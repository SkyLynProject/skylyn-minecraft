"""Static integration contracts, not native movement tests."""
from pathlib import Path
import unittest
HOST=Path(__file__).resolve().parents[1]/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host'
class MineRouteIntegrityContract(unittest.TestCase):
    def test_cut_uses_current_native_job(self):
        s=(HOST/'SettlementSession.java').read_text(); m=(HOST/'MoveSession.java').read_text()
        self.assertIn('if(move.cutConflicts(w.level,p))return "CUT_MOVEMENT_DESTINATION";',s)
        self.assertNotIn('p.above().equals(x.movementDestination)',s)
        self.assertIn('live(j)&&j.process.running()',m)
        self.assertIn('j.step==null?null:cell(j.step)',m)
        self.assertIn('return "CUT_ACTOR_FLOOR"',s)
    def test_ordered_routes_and_no_unplanned_travel_excavation(self):
        s=(HOST/'SettlementSession.java').read_text()
        self.assertIn('nextServiceStand(resourceCell(origin))',s)
        self.assertIn('previous.isPresent()&&mineRouteUsable(w,project)&&beginReturnMove',s)
        self.assertIn('!escapeTrip(w.selected)&&!mineTask(w.selected)&&!mineDistrictTrip(w.selected)',s)
        self.assertIn('if(mineTask(c)){finish(w,false,"MINE_SERVICE_APPROACH_"+failure);return;}',s)
    def test_traversal_is_native_evidence_not_geometry_or_credit(self):
        s=(HOST/'SettlementSession.java').read_text(); m=(HOST/'MoveSession.java').read_text()
        self.assertIn('if(reached){\n         confirmTraversalStep(j);',m)
        self.assertIn('if(j.target.equals(j.step))confirmTraversalStep(j);',m)
        self.assertIn('w.group.mineSite!=project||w.movementProcess!=process||w.returnJourney!=journey||!route.equals(project.completedStands())',s)
        self.assertIn('project.returnTraversed(trace.snapshot())',s)
        self.assertIn('traversal_proven=true credit=0',s)
        self.assertIn('" traversal_proven=false"',s)
