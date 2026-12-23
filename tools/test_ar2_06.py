import unittest
from lifecycle_evidence import analyze
class LifecycleEvidenceTest(unittest.TestCase):
    def event(self,event,details):
        return f"SKYLYN_WORK tick=1 actor=a task=none mission=none event={event} pos=0,0,0 "+details
    def test_fresh_generation(self):
        e=self.event
        a=e("REGISTER","generation=g1 epoch=e1")
        stop=e("ACTOR_CONTROL_LOST","generation=g1 epoch=e1 reason=SERVER_STOP")
        b=e("REGISTER","generation=g2 epoch=e2")
        restored=e("ORG_ARCHIVE_RESTORED","active_claims=0 historical_only=true")
        grant=e("RECOVERY_GRANTED","fresh_lease=true")
        review=e("RECOVERY_REVIEW","disposition=COUNT_MATCH replay=false")
        result=analyze([a,stop,b,restored,grant,review])
        self.assertEqual(result["generations"],2)
        self.assertEqual(result["errors"],[])
        self.assertTrue(analyze([a,stop,a])["errors"])
        self.assertTrue(analyze([a,b])["errors"])
    def test_detached_restore(self):
        e=self.event
        a=e("REGISTER","generation=g1 epoch=e1")
        self.assertTrue(analyze([a,e("ORG_ARCHIVE_RESTORED","active_claims=1 historical_only=true")])["errors"])
        self.assertTrue(analyze([a,e("RECOVERY_REVIEW","replay=true")])["errors"])
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
        self.assertEqual(analyze([a])["c2_status"],"UNTESTED")
