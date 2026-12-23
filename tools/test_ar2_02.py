import unittest, uuid
from placement_evidence import analyze

class ContractV2EvidenceTest(unittest.TestCase):
    def test_distinct_refs_and_mismatch(self):
        from test_ar2_01 import PlacementEvidenceTest
        old=PlacementEvidenceTest();old.setUp()
        task,intent=str(uuid.uuid4()),str(uuid.uuid4())
        p=old.proposal.replace("contract=0.1.0","contract=0.2.0").replace("intent_ref="+old.op,"intent_ref="+intent+" lease_ref="+old.op+" org_task="+task)
        r=old.receipt+" org_task="+task+" intent_ref="+intent
        reg=old.registration+" org_task="+task+" intent_ref="+intent
        result=analyze([p,r,reg])
        self.assertEqual(result["registrations"],1)
        self.assertFalse(result["diagnostic_errors"])
        self.assertTrue(analyze([p,r.replace(task,str(uuid.uuid4()))])["diagnostic_errors"])
        self.assertTrue(analyze([p.replace(intent,old.op)])["diagnostic_errors"])
        self.assertTrue(analyze([p,r,old.registration])["diagnostic_errors"])
    def test_legacy_log_still_supported(self):
        from test_ar2_01 import PlacementEvidenceTest
        old=PlacementEvidenceTest();old.setUp()
        self.assertEqual(analyze([old.proposal,old.receipt,old.registration])["registrations"],1)

    def test_organization_chain(self):
        from test_ar2_01 import PlacementEvidenceTest
        from facility_task_evidence import analyze as org
        old=PlacementEvidenceTest();old.setUp()
        t,i=str(uuid.uuid4()),str(uuid.uuid4())
        base=old.base
        created=base+"ORG_TASK_CREATED pos=0,0,0 org_task="+t
        attached=base+"ORG_TASK_ATTACHED pos=0,0,0 org_task="+t+" mission_ref="+old.mission+" intent="+i
        condition=base+"INTENT_CONDITION pos=0,0,0 org_task="+t+" mission_ref="+old.mission+" intent="+i+" held=1 condition=REACH_AND_PLACE"
        accepted=base+"ORG_TASK_ACCEPTED pos=0,0,0 org_task="+t+" mission_ref="+old.mission+" operation="+old.op
        p=old.proposal.replace("contract=0.1.0","contract=0.2.0").replace("intent_ref="+old.op,"intent_ref="+i+" lease_ref="+old.op+" org_task="+t)
        r=old.receipt+" org_task="+t+" intent_ref="+i
        reg=old.registration+" org_task="+t+" intent_ref="+i
        result=org([created,attached,condition,p,r,accepted,reg])
        self.assertFalse(result["errors"])
        self.assertEqual(result["tasks"][t]["state"],"ACCEPTED")
        self.assertEqual(result["c2_status"],"UNTESTED")
        self.assertTrue(org([created,attached,accepted])["errors"])
        self.assertTrue(org([created,attached,attached])["errors"])
        self.assertEqual(org([])["status"],"NOT_OBSERVED")
