import unittest
from ar3_engineering_audit import snapshot_checks,audit
from playability_evidence import classify
class EngineeringAudit(unittest.TestCase):
    def test_native_placement(self):
        for kind,item,hit in (("ROAD","minecraft:birch_planks","shelter_placement"),("LIGHT","minecraft:torch","light_placement")):
            row={"kind":kind,"outcome":"PLACED","item":item,"reported_ok":True,
                 "before":{"site":[0,64,0],"block":"minecraft:air","stock":{item:2}},
                 "after":{"site":[0,64,0],"block":item,"stock":{item:1}}}
            self.assertIn(hit,classify(row))
            row["after"]["stock"][item]=2
            self.assertNotIn(hit,classify(row))
    def test_oa(self):
        item="minecraft:oak_planks"
        asset={"actor":"a","generation":"gen","observed_at":10,"freshness":"CURRENT",
               "holdings":{item:4},"transferable":{item:2},"slots":[{"location":"inventory:0","item":item,"count":4,"damage":0,"max_damage":0,"component_detail":"PLAIN"}]}
        row={"actors":[{"id":"a","group":"g","world_tick":10,"plain_stock":{item:4}}],"groups":[{"id":"g","oa_assets":[asset]}]}
        self.assertEqual(snapshot_checks(row)["oa_same_tick_comparisons"],1)
        asset["holdings"][item]=5
        with self.assertRaises(ValueError):snapshot_checks(row)
    def test_mine(self):
        row={"actors":[],"groups":[{"mine_route":{"completed_stands":3,"checked":2,"passable":2,"removed":2,"geometry_progress":6}}]}
        self.assertEqual(snapshot_checks(row)["mine_route_incomplete_samples"],1)
        row["groups"][0]["mine_route"]["passable"]=3
        with self.assertRaises(ValueError):snapshot_checks(row)
    def test_missing(self):
        out=audit([],True)
        self.assertEqual(out["status"],"UNMEASURED");self.assertIsNone(out["state_checks"])
if __name__=="__main__":unittest.main()
