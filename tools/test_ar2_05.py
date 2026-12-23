import unittest
from intent_evidence import analyze
class IntentEvidenceTest(unittest.TestCase):
    def event(self,kind,detail,task="none"):
        return f"SKYLYN_WORK tick=1 actor=a task={task} mission=m event={kind} pos=0,0,0 intent=i mission_ref=m "+detail
    def test_interruption_and_late(self):
        e=self.event
        start=e("L3_INTENT_CREATED","form=OPEN")
        a=e("L3_INTENT_EXECUTION","lease=x kind=ACQUIRE","x")
        f=e("L3_INTENT_FEEDBACK","lease=x feedback=INTERRUPTED state=INTERRUPTED","x")
        b=e("L3_INTENT_EXECUTION","lease=y kind=ACQUIRE","y")
        end=e("L3_INTENT_FEEDBACK","lease=y feedback=OBSERVED state=READY","y")
        close=e("L3_INTENT_CLOSED","state=SATISFIED")
        self.assertFalse(analyze([start,a,f,b,end,close])["errors"])
        self.assertTrue(analyze([start,a,f,b,f])["errors"])
        self.assertTrue(analyze([start,a,f,a])["errors"])
    def test_unknown_isolation(self):
        e=self.event
        start=e("L3_INTENT_CREATED","form=EXACT")
        a=e("L3_INTENT_EXECUTION","lease=x kind=FACILITY","x")
        f=e("L3_INTENT_FEEDBACK","lease=x feedback=UNKNOWN state=UNCERTAIN","x")
        b=e("L3_INTENT_EXECUTION","lease=y kind=FACILITY","y")
        self.assertTrue(analyze([start,a,f,b])["errors"])
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
        self.assertEqual(analyze([start,a,f])["c2_status"],"UNTESTED")
