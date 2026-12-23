import unittest,copy
from purpose_regression import compare,historical,MATCH_FIELDS,INTEGRITY
class RegressionScreenTest(unittest.TestCase):
    def row(self,version,sha,craft,move):
        m={k:"fixture" for k in MATCH_FIELDS}
        m.update(actors=4,profile="full",planned_ticks=24000,origin=[0,0],sample_interval_ticks=100,
                 version=version,mods=[{"skylyn":True,"correct_version":True,"sha256":sha*64}])
        l={"manifest":m,"qualified_for_comparison":True,"observed_ticks":24000}
        e={"runtime_qualified":True,**dict.fromkeys(INTEGRITY,0),
           "abilities":{"crafting":"OBSERVED" if craft else "NOT_OBSERVED","movement":"OBSERVED" if move else "NOT_OBSERVED"},
           "counts":{"crafting":craft,"movement":move}}
        return {"version":version,"actors":4,"manifest":m,"longitudinal":l,"evidence":e}
    def test_reduced_movement_not_improvement(self):
        r=compare(self.row("old","a",8,100),self.row("new","b",2,10))
        self.assertLess(r["effects_per_1000_actor_ticks"]["crafting"]["delta"],0)
        self.assertIn("crafting",r["decreased_observed_effect_rates"])
        self.assertIsNone(r["effects_per_1000_actor_ticks"]["mining"]["delta"])
        self.assertIsNone(r["autonomy_pass"])
    def test_nonmatching_or_missing_evidence_rejected(self):
        b=self.row("old","a",1,1);c=self.row("new","b",1,1)
        c["manifest"]["origin"]=[1,0]
        with self.assertRaises(ValueError):compare(b,c)
        c=self.row("new","b",1,1);c["evidence"]["missing_task_boundaries"]=1
        with self.assertRaises(ValueError):compare(b,c)
    def test_historical_not_pair(self):
        lines=["SKYLYN_WORK tick=1 actor=aa task=t mission=m event=DECISION pos=0 kind=SCOUT target=resource-trip:x",
               "SKYLYN_WORK tick=2 actor=aa task=t mission=m event=DECISION pos=0 kind=SCOUT target=resource-trip:x"]
        r=historical(lines)
        self.assertEqual(r["decisions"],{"SCOUT":1});self.assertEqual(r["duplicate_decisions"],1)
        self.assertFalse(r["qualified_for_pair"])
        self.assertIsNone(historical([])["scout_fraction"])
