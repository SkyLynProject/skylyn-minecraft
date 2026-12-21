import unittest,uuid
from placement_evidence import analyze

class PlacementEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.op=str(uuid.uuid4());self.mission=str(uuid.uuid4());self.actor=str(uuid.uuid4())
        self.base=f"SKYLYN_WORK tick=10 actor={self.actor} task={self.op} mission={self.mission} event="
        self.proposal=self.base+"HOST_PLACE_PROPOSED pos=0,0,0 "+f"operation={self.op} contract=0.1.0 adapter=mock session={uuid.uuid4()} world=test generation={uuid.uuid4()} epoch={uuid.uuid4()} mission_ref={self.mission} intent_ref={self.op} rules=r before_tick=10 before_block=minecraft:air before_item=1"
        self.receipt=self.base+"HOST_PLACE_RECEIPT pos=0,0,0 "+f"operation={self.op} admission=ADMITTED native=APPLIED effect=CONFIRMED attribution=EXACT_OPERATION reason=ok after_tick=10 after_block=minecraft:crafting_table after_item=0"
        self.registration=self.base+"HOST_PLACE_REGISTERED pos=0,0,0 "+f"operation={self.op} role=table"
    def test_complete_chain(self):
        r=analyze([self.proposal,self.receipt,self.registration])
        self.assertEqual(r["registrations"],1)
        self.assertEqual(r["diagnostic_errors"],[])
        self.assertEqual(r["c2_status"],"UNTESTED")
    def test_missing_and_unknown(self):
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
        self.assertEqual(analyze([self.proposal])["missing_receipts"],[self.op])
        self.assertEqual(analyze([self.proposal,self.receipt])["confirmed_unregistered"],[self.op])
        unknown=self.receipt.replace("native=APPLIED effect=CONFIRMED attribution=EXACT_OPERATION","native=UNKNOWN effect=UNKNOWN attribution=UNKNOWN")
        r=analyze([self.proposal,unknown,self.registration])
        self.assertEqual(r["effects"],{"UNKNOWN":1})
        self.assertEqual(r["registrations"],0)
        self.assertTrue(r["diagnostic_errors"])
    def test_wrong_delta_and_duplicate(self):
        bad=self.receipt.replace("after_item=0","after_item=1")
        self.assertTrue(analyze([self.proposal,bad])["diagnostic_errors"])
        self.assertTrue(analyze([self.proposal,self.receipt,self.receipt])["diagnostic_errors"])
    def test_cancelled_effect(self):
        nochange=self.receipt.replace("native=APPLIED effect=CONFIRMED attribution=EXACT_OPERATION","native=REJECTED effect=NO_CHANGE attribution=NONE").replace("after_block=minecraft:crafting_table after_item=0","after_block=minecraft:air after_item=1")
        self.assertEqual(analyze([self.proposal,nochange])["effects"],{"NO_CHANGE":1})
        self.assertTrue(analyze([self.proposal,nochange,self.registration])["diagnostic_errors"])
