import unittest
from test_playability import boundary,effect,site
from playability_evidence import classify
class SurvivalOutcomeTest(unittest.TestCase):
    def test_shelter_debit(self):
        b=boundary(101,**site("minecraft:air"),stock={"minecraft:cobblestone":2})
        a=boundary(102,**site("minecraft:cobblestone"),stock={"minecraft:cobblestone":1})
        row=effect("ROAD","PLACED",b,a,"minecraft:cobblestone")
        self.assertEqual(classify(row),["shelter_placement"])
        a["stock"]["minecraft:cobblestone"]=2
        self.assertEqual(classify(row),[])
    def test_bucket_round_trip(self):
        empty={"minecraft:bucket":1};full={"minecraft:water_bucket":1}
        b=boundary(101,**site("minecraft:water"),stock=empty)
        a=boundary(102,**site("minecraft:air"),stock=full)
        self.assertEqual(classify(effect("ROAD","IRRIGATION_FILLED",b,a,"minecraft:bucket")),["water_pickup"])
        a["stock"]={"minecraft:bucket":1,"minecraft:water_bucket":1}
        self.assertEqual(classify(effect("ROAD","IRRIGATION_FILLED",b,a,"minecraft:bucket")),[])
        b=boundary(201,**site("minecraft:air"),stock=full)
        a=boundary(202,**site("minecraft:water"),stock=empty)
        row=effect("ROAD","IRRIGATION_PLACED",b,a,"minecraft:water_bucket")
        self.assertEqual(classify(row),["water_placement"])
        row["reported_ok"]=False;self.assertEqual(classify(row),[])
