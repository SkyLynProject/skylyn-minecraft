import unittest
from s01_field_review import mining_summary
class MiningReviewTest(unittest.TestCase):
    def test_receipts_not_inventory(self):
        def effect(task,b,a,ok=True,kind="ACQUIRE"):
            return (10,{"actor":"a","task":task,"kind":kind,"reported_ok":ok,"item":"minecraft:cobblestone","before":{"stock":{"minecraft:cobblestone":b}},"after":{"stock":{"minecraft:cobblestone":a}},"outcome":"observed"})
        def native(p,block="stone"):
            return {"actor":"a","process":p,"outcome":"OBSERVED","block":"minecraft:"+block}
        rows=[native("a"),native("b"),native("b"),native("c","dirt"),native("unbound")]
        refs={("a","a"):("a","t1"),("a","b"):("a","t2"),("a","c"):("a","soil")}
        result=mining_summary([{"event":"L2_MINE_PLANNED","mode":"descending"},{"event":"MINE_PROJECT_TERMINAL","reason":"stalled"}],rows,refs,
          [effect("t1",0,0,False),effect("t2",0,1),effect("p",1,2,kind="PICKUP")])
        self.assertEqual(result["bound_mineral_cuts"],2)
        self.assertEqual(result["bound_soil_cuts"],1)
        self.assertEqual(result["duplicate_native_process_records"],1)
        self.assertEqual(result["unbound_observed_results"],1)
        self.assertEqual(result["confirmed_mineral_task_inventory_gain"],{"minecraft:cobblestone":1})
        self.assertEqual(result["ordinary_pickup_gain_provenance_unknown"],{"minecraft:cobblestone":1})
        self.assertEqual(result["zero_gain_mineral_task_examples"][0]["task"],"t1")
        self.assertEqual(result["terminal_reasons"],{"stalled":1})
if __name__=="__main__":unittest.main()
