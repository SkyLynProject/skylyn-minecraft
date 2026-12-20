import unittest
from settlement_evidence import analyze

class ReturnEvidenceTest(unittest.TestCase):
    def test_return_separate_from_resource_credit(self):
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t mission=m event={name} pos=0,0,0 {detail}"
        lines=[event(1,"RESOURCE_RETURN_BEGIN","anchor=0,64,0 depth=6 recovered=3"),
               event(2,"RESOURCE_RETURN_LEG","from=0,58,0 to=1,58,0 leg=1 hint_steps=8"),
               event(3,"RESOURCE_RETURN_RESULT","status=BLOCKED reason=WAYPOINT_CHANGED legs=1")]
        r=analyze(lines)
        self.assertEqual(r["resource_return_receipts"],{"begins":1,"attempted_legs":1,"blocked":1})
        self.assertEqual(r["resource_recovery_receipts"],{})
        self.assertIsNone(r["autonomy_pass"])
