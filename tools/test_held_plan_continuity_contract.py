"""Keep material-only planning recovery separate from native effect accounting."""
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"


class HeldPlanContinuityContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text(encoding="utf-8")

    def test_current_demand_retained_inside_bounded_root_selection(self):
        body = self.host.split("private List<RecipeNeedAdvisor.Root> roots(", 1)[1].split("private AdviceRuntime.Scope adviceScope", 1)[0]
        self.assertIn("RecipeNeedAdvisor.balancedRoots(roots,8)", body)
        self.assertIn("ProductionContinuity.currentRoot(roots,w.localPlan.suffix().root())", body)
        self.assertIn("if(root!=null&&!balanced.contains(root))", body)
        self.assertIn("if(balanced.size()>=8)balanced.remove(balanced.size()-1)", body)
        self.assertIn("balanced.add(0,root)", body)

    def test_live_current_root_and_revision_gate_selected_suffix(self):
        body = self.host.split("private boolean ruleOffers(", 1)[1].split("private void rememberPlanOffer(", 1)[0]
        self.assertIn("incumbent!=null&&pendingHeat(w,incumbent)", body)
        self.assertIn("!w.localPlan.suffix().revision().equals(index.revision())", body)
        self.assertIn("currentRoot==null||!w.localPlan.rebindRoot(mission.id(),currentRoot,now)", body)
        self.assertIn("w.localPlan.continuation(index,stock,sources,w.station!=null,furnace,now)", body)
        self.assertIn("if(w.localPlan.suffix().steps().isEmpty())w.localPlan=null;", body)
        self.assertIn("validation.check(proposal)", body)
        self.assertNotIn("w.verifiedPlanAdvance=", body)
        self.assertNotIn("w.group.commitments.observe(", body)

    def test_interruption_and_unknown_effects_still_do_not_credit_mission(self):
        accounting = self.host.split("private void observeMission(", 1)[1].split("if(disposition!=MissionActionAccounting.Disposition.MISSION_ACTION)", 1)[0]
        self.assertIn("Disposition.INTERRUPTED", accounting)
        self.assertIn("w.interruptedMission=m.id()", accounting)
        self.assertIn("replan=true", accounting)
        self.assertNotIn("w.group.commitments.observe(", accounting)
        terminal = self.host.split("private void finish(Worker w,boolean ok,String outcome)", 1)[1].split("private boolean freeHand(", 1)[0]
        self.assertIn("boolean advanced=ok&&!outcome.equals(\"HEAT_LOADED_PENDING_OUTPUT\")", terminal)
        self.assertIn("boolean partial=!advanced&&ok&&!outcome.equals(\"HEAT_LOADED_PENDING_OUTPUT\")", terminal)
        self.assertIn("if(feedback==MissionIntent.Feedback.UNKNOWN||outcome.contains(\"UNCONFIRMED\")||outcome.contains(\"UNKNOWN\"))w.localPlan=null", terminal)
        self.assertIn("revoke(w.actor,\"NATIVE_EFFECT_UNCERTAIN:\"+outcome)", terminal)


if __name__ == "__main__":
    unittest.main()
