import unittest
from ar4_collective_audit import audit
def row(event,tail,actor="a",task="t"):
    return f"SKYLYN_WORK tick=10 actor={actor} task={task} mission=m event={event} pos=0, 64, 0 {tail}"
class CollectiveAudit(unittest.TestCase):
    def test_transport(self):
        r=audit([row("DECISION","kind=SCOUT target=resource-trip:abc score=1"),
                 row("DECISION","kind=SCOUT target=0, 64, 1 score=1",task="u")])
        self.assertEqual(r["decision_counts"]["SCOUT"],2)
        self.assertEqual(r["decision_counts"]["survey"],1)
        self.assertEqual(r["decision_counts"]["resource_transit"],1)
    def test_effect_dedup_and_no_pass(self):
        x=row("TOOL_ENABLEMENT_OBSERVED","quantity=1")
        r=audit([x,x])
        self.assertEqual(r["report_counts"]["TOOL_ENABLEMENT_OBSERVED"],1)
        self.assertIsNone(r["autonomy_pass"])
        self.assertNotIn("TOOL_SUPPLY_OBSERVED",r["report_counts"])
    def test_engineering_diagnostics(self):
        r=audit([row("MINE_CONDITION_BLOCKED","project=p reason=lighting_needed credit=0"),
                 row("MINE_RETURN_GEOMETRY","project=p state=USABLE_GEOMETRY traversal_proven=false"),
                 row("L2_BASE_TEMPLATE_SELECTED","template=starter_base rotation=0")])
        self.assertEqual(r["mine_blocked_reason_reports"],{"lighting_needed":1})
        self.assertEqual(r["mine_return_geometry_reports"],{"USABLE_GEOMETRY":1})
        self.assertEqual(r["engineering_report_counts"]["L2_BASE_TEMPLATE_SELECTED"],1)
        self.assertIsNone(r["autonomy_pass"])
if __name__=="__main__":unittest.main()
