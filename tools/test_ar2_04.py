import unittest
from dependency_evidence import analyze
class DependencyEvidenceTest(unittest.TestCase):
    def event(self,actor,lease,mission,event,detail):
        return f"SKYLYN_WORK tick=1 actor={actor} task={lease} mission={mission} event={event} pos=0,0,0 "+detail
    def test_partial_handover(self):
        e=self.event
        a=e("a","none","m","ORG_TASK_ATTACHED","org_task=t mission_ref=m")
        q=e("a","none","m","ORG_DEPENDENCY_REQUEST","dependency=d org_task=t item=plank qty=4 store=s mission_ref=m")
        d=e("donor","x","helper","ORG_DEPENDENCY_DEPOSIT","dependency=d org_task=t item=plank quantity=2 store=s debit=2 credit=2")
        detach=e("a","none","none","ORG_TASK_DETACHED","org_task=t mission_ref=m")
        b=e("b","none","n","ORG_TASK_ATTACHED","org_task=t mission_ref=n")
        r=e("b","y","n","ORG_DEPENDENCY_RECEIVED","dependency=d org_task=t item=plank quantity=1 store=s debit=1 credit=1 mission_ref=n")
        result=analyze([a,q,d,detach,b,r])
        self.assertFalse(result["errors"])
        self.assertEqual(result["dependencies"]["d"]["received"],1)
        self.assertTrue(result["dependencies"]["d"]["confirmed_cross_member_transfer"])
        self.assertFalse(result["dependencies"]["d"]["facility_accepted"])
        self.assertTrue(analyze([a,q,d,d])["errors"])
        self.assertTrue(analyze([a,q,d,detach,r])["errors"])
    def test_mismatch(self):
        a=self.event("a","none","m","ORG_TASK_ATTACHED","org_task=t mission_ref=m")
        q=self.event("a","none","m","ORG_DEPENDENCY_REQUEST","dependency=d org_task=t item=plank qty=4 store=s mission_ref=m")
        d=self.event("b","x","n","ORG_DEPENDENCY_DEPOSIT","dependency=d org_task=t item=plank quantity=4 store=s debit=4 credit=3")
        self.assertTrue(analyze([a,q,d])["errors"])
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
