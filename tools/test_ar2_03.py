import unittest
from reach_evidence import analyze
class ReachEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.base="SKYLYN_WORK tick=1 actor=a task=t mission=m event="
        self.plan=self.base+"SUPPORT_PLAN pos=0,0,0 support_id=s item=minecraft:dirt debit_budget=2 cleanup_budget=2"
        self.placed="SKYLYN_SUPPORT actor=a event=PLACED pos=0, 64, 0 item=minecraft:dirt support_id=s world=w"
        self.removed=self.placed.replace("event=PLACED","event=REMOVED")
        self.returned=self.base+"SUPPORT_RETURNED pos=0,0,0 support_id=s remaining=0"
    def test_confirmed_cleanup(self):
        r=analyze([self.plan,self.placed,self.removed,self.returned])
        self.assertEqual(r["support_sessions"]["s"]["observed_remaining"],0)
        self.assertEqual(r["errors"],[])
        self.assertEqual(r["c2_status"],"UNTESTED")
    def test_unknown_and_unsupported(self):
        self.assertTrue(analyze([self.plan,self.placed,self.returned])["errors"])
        self.assertTrue(analyze([self.plan,self.placed.replace("minecraft:dirt","minecraft:oak_log")])["errors"])
        self.assertTrue(analyze([self.plan,self.placed.replace("PLACED","UNCERTAIN"),self.placed])["errors"])
    def test_no_observation(self):
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
