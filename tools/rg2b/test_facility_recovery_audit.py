import unittest
from facility_recovery_audit import adjudicate, historical, xyz

class RecoveryAuditTest(unittest.TestCase):
    def scenario(self, *, bad=False, stale=False, failure=False, missing_share=False, missing_deposit=False):
        group="g";role="materials";actor="a";gen="gen"
        rows=[]
        def row(t,mission,event,detail,task="none",who=actor):
            rows.append((t,who,task,mission,event,detail))
        for t,m in [(500,"m1"),(800,"m2"),(1000,"m3")]:
            row(t,m,"RG2B_SITE_DENIAL",f"group=g role=materials site=1,2,3 generation=gen mission_ref={m} absence_observed=true reason=FACILITY_SCORE_REJECTED credit=0")
        tick=4000 if stale else 1000
        ids="m1,m2,m2" if bad else "m1,m2,m3"
        row(tick,"m3","RG2B_SITE_RELOCATED",f"group=g role=materials old=1,2,3 new=4,5,6 generation=gen mission_ref=m3 witnesses=3 first=500 last=1000 missions={ids} attempt=1 physical_write=false credit=0")
        if not missing_share:
            row(tick+5,"m3","FACILITY_SHARED","group=g role=materials site=4, 5, 6","t1")
        if not missing_deposit:
            row(tick+30,"m4","STOCK_DELTA","role=materials store=s item=minecraft:oak_log delta=2","t2","b")
        states={tick+20:{"id":"g","warehouses":[{"id":"s","role":"materials","pos":[4,5,6],"observed":True}]}}
        e={"actor":"a","task":"t1","mission":"m3","group":"g","kind":"FACILITY","outcome":"PLACED","reported_ok":True,
           "item":"minecraft:chest","before":{"block":"minecraft:air","site":[4,5,6],"stock":{"minecraft:chest":1},"world_tick":tick},
           "after":{"block":"minecraft:chest","site":[4,5,6],"stock":{"minecraft:chest":1 if failure else 0},"server_tick":tick+5,"world_tick":tick+5}}
        ha={"actor":"b","task":"t2","mission":"m4","group":"g","kind":"HAUL","outcome":"TRANSFER_OBSERVED","reported_ok":True,
            "item":"minecraft:oak_log","before":{"site":[4,5,6],"stock":{"minecraft:oak_log":4},"world_tick":tick+10},
            "after":{"site":[4,5,6],"stock":{"minecraft:oak_log":2},"world_tick":tick+30}}
        return rows,states,{("a","t1"):e,("b","t2"):ha}
    def test_direct_chain(self):
        got=adjudicate(*self.scenario())
        self.assertEqual(got["confirmed_placement_chains"],1)
        self.assertEqual(got["confirmed_deposit_chains"],1)
    def test_duplicate_mission(self):
        with self.assertRaises(ValueError):adjudicate(*self.scenario(bad=True))
    def test_stale(self):
        with self.assertRaises(ValueError):adjudicate(*self.scenario(stale=True))
    def test_no_native_debit(self):
        self.assertEqual(adjudicate(*self.scenario(failure=True))["confirmed_placement_chains"],0)
    def test_no_share(self):
        self.assertEqual(adjudicate(*self.scenario(missing_share=True))["confirmed_placement_chains"],0)
    def test_no_deposit(self):
        r=adjudicate(*self.scenario(missing_deposit=True))
        self.assertEqual(r["confirmed_placement_chains"],1);self.assertEqual(r["confirmed_deposit_chains"],0)
    def test_missing_state(self):
        rows,states,effects=self.scenario();states[1020]["warehouses"]=[]
        self.assertEqual(adjudicate(rows,states,effects)["confirmed_placement_chains"],0)
    def test_wrong_site(self):
        rows,states,effects=self.scenario();effects[("a","t1")]["after"]["site"]=[1,2,3]
        self.assertEqual(adjudicate(rows,states,effects)["confirmed_placement_chains"],0)
    def test_bad_role(self):
        rows,states,effects=self.scenario();row=rows[0];rows[0]=(*row[:-1],row[-1].replace("role=materials","role=table"))
        with self.assertRaises(ValueError):adjudicate(rows,states,effects)
    def test_xyz(self):
        self.assertEqual(xyz("site=-4, 63, 291","site"),(-4,63,291))
    def test_historical_distinct(self):
        rows=[(1,"a","none","m1","FACILITY_CONDITION_BLOCKED","role=materials held=1"),
              (2,"a","none","m1","FACILITY_CONDITION_BLOCKED","role=materials held=1")]
        self.assertEqual(historical(rows,{},"materials")["blocked_distinct_missions"],1)
if __name__=="__main__":unittest.main()
