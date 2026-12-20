import unittest
from settlement_evidence import analyze
class MaterialEvidenceTest(unittest.TestCase):
    def test_deposit_not_requester_receipt(self):
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t{t} mission=m event={name} pos=0,0,0 {detail}"
        rows=[event(1,"MATERIAL_DEMAND","parent=p item=minecraft:iron_ingot category=minerals quantity=3 store=s expires=201"),
              event(2,"MATERIAL_WAIT","parent=p reason=bounded_shared_deposit_request"),
              event(3,"MATERIAL_DEPOSIT_OBSERVED","parent=p requester=b item=minecraft:iron_ingot quantity=2 store=s receipt_only=true")]
        r=analyze(rows)
        self.assertEqual(r["material_demand_receipts"],{"requests":1,"wait_reports":1,"deposit_receipts":1,"deposited_units":2})
        self.assertIsNone(r["autonomy_pass"])
        rows.append(event(4,"MATERIAL_DEPOSIT_OBSERVED","quantity=17 receipt_only=true"))
        self.assertEqual(analyze(rows)["diagnostic_error_count"],1)
