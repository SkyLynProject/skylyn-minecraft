import copy,json,unittest
from state_evidence import parse,summarize
def frame(t=100,stock=3,known=True):
    store={"id":"s","role":"materials","pos":[1,2,3],"observed":known}
    if known:store["plain_stock"]={"minecraft:oak_log":stock}
    return {"schema":1,"server_tick":t,"actors":[{"id":"aa","group":"g","profile":"FULL","world_tick":10000+t,"dimension":"minecraft:overworld","alive":True,"lease_live":True,"health":20,"max_health":20,"hunger":18,"pos":[0,2,0],"phase":"IDLE","task":"none","mission":"none","nutrition":4,"plain_stock":{"minecraft:apple":2},"equipment":{}}],"groups":[{"id":"g","facilities":[{"role":"table","pos":[0,0,0],"loaded":True,"block":"minecraft:crafting_table"}],"warehouses":[store],"plots":[{"pos":[0,1,0],"loaded":True,"soil":"minecraft:farmland","crop":"minecraft:wheat"}]}]}
def line(s):return "SKYLYN_STATE "+json.dumps(s)
class StateTest(unittest.TestCase):
    def check(self,*frames):
        return summarize([line(f) for f in frames],{"runtime_window_pass":True,"registered":["aa"],"start_server_tick":100,"end_server_tick":200},"full",[100,200])[0]
    def test_complete_not_autonomy(self):
        r=self.check(frame(),frame(200,5))
        self.assertTrue(r["state_coverage_pass"])
        self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(r["warehouses"]["g:s"]["plain_stock_delta"],{"minecraft:oak_log":2})
        self.assertEqual(r["plots_with_observed_wheat_and_farmland"],1)
    def test_missing_sample(self):
        r=self.check(frame())
        self.assertFalse(r["state_coverage_pass"]);self.assertEqual(r["missing_ticks"],[200])
    def test_duplicate(self):
        self.assertFalse(self.check(frame(),frame(),frame(200))["state_coverage_pass"])
    def test_unknown_not_zero(self):
        r=self.check(frame(),frame(200,known=False))
        self.assertIsNone(r["warehouses"]["g:s"]["plain_stock_delta"])
        self.assertEqual(r["warehouses"]["g:s"]["unknown_or_absent_samples"],1)
    def test_absent_store(self):
        f=frame(200);f["groups"][0]["warehouses"]=[]
        self.assertIsNone(self.check(frame(),f)["warehouses"]["g:s"]["plain_stock_delta"])
    def test_dead_actor(self):
        f=frame(200);f["actors"][0]["alive"]=False
        self.assertFalse(self.check(frame(),f)["state_coverage_pass"])
    def test_group_switch(self):
        f=frame(200);f["actors"][0]["group"]="h";f["groups"][0]["id"]="h"
        self.assertFalse(self.check(frame(),f)["state_coverage_pass"])
    def test_negative_stock(self):
        f=frame(200,-1)
        self.assertFalse(self.check(frame(),f)["state_coverage_pass"])
    def test_malformed(self):
        with self.assertRaises(ValueError):parse("SKYLYN_STATE {")
    def test_unknown_stock_forbidden(self):
        f=frame(200,known=False);f["groups"][0]["warehouses"][0]["plain_stock"]={}
        self.assertFalse(self.check(frame(),f)["state_coverage_pass"])
    def test_reordered(self):
        self.assertFalse(self.check(frame(200),frame())["state_coverage_pass"])
