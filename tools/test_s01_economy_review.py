import unittest
from s01_field_review import logistics_summary
class EconomyReviewTest(unittest.TestCase):
    def test_real_transfer_and_reverse_leads(self):
        def rec(t,actor="a",delta=2):
            return {"task":str(t),"actor":actor,"item":"plank","store":"s","delta":delta,"line":t}
        def effect(t,b,a,actor="a",kind="HAUL"):
            return (t,{"task":str(t),"actor":actor,"kind":kind,"outcome":"TRANSFER_OBSERVED" if kind=="HAUL" else "NATIVE_CRAFT_OBSERVED",
                       "reported_ok":True,"item":"plank","before":{"stock":{"plank":b},"site":[1,2,3]},
                       "after":{"stock":{"plank":a},"site":[1,2,3],"world_tick":t}})
        receipts=[rec(10),rec(15,delta=-1),rec(20,actor="b",delta=-1)]
        rows=[effect(10,3,1),effect(15,1,2),effect(20,0,1,actor="b")]
        r=logistics_summary(receipts,rows)
        self.assertEqual(r["matched_normal_transfers"],3)
        self.assertEqual(r["reversal_leads_within_120_ticks"],1)
        self.assertEqual(r["deposited_units"],{"plank":2})
        self.assertEqual(r["withdrawn_units"],{"plank":2})
        self.assertEqual(len(r["cross_member_store_item_pairs"]),1)
        r=logistics_summary(receipts,[rows[0],effect(12,1,0,kind="PRODUCE"),rows[1],rows[2]])
        self.assertEqual(r["reversal_leads_within_120_ticks"],0)
        r=logistics_summary(receipts,[rows[0],effect(15,1,3),rows[2]])
        self.assertEqual(r["matched_normal_transfers"],2)
        self.assertEqual(r["unmatched_stock_delta_records"],1)
if __name__=="__main__":unittest.main()
