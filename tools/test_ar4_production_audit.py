import unittest,json
from ar4_production_audit import audit
def work(tick,event,tail,task="t",actor="a"):
    return f"SKYLYN_WORK tick={tick} actor={actor} task={task} mission=m event={event} pos=0, 64, 0 {tail}"
def boundary(t,stock,site=False,block="minecraft:air"):
    r={"server_tick":t,"world_tick":t,"stock":stock,"pos":[0,64,0]}
    if site:r.update(site=[1,64,0],block=block,log=False,mineral=False)
    return r
class ProductionAuditTest(unittest.TestCase):
    def test_reports_only(self):
        r=audit([work(10,"DECISION","kind=SCOUT target=x score=2"),work(20,"TASK_BLOCKED","SURVEY_MAP_ONLY kind=SCOUT target=x")])
        self.assertIsNone(r["observed_production"])
        self.assertEqual(r["closed_task_actor_ticks"]["survey"],10)
        self.assertIsNone(r["autonomy_pass"])
    def test_actual_effect_and_duplicate(self):
        craft={"schema":1,"actor":"a","group":"g","task":"t","kind":"PRODUCE","item":"minecraft:oak_planks","outcome":"NATIVE_CRAFT_OBSERVED","reported_ok":True,
            "before":boundary(10,{"minecraft:oak_log":1}),"after":boundary(11,{"minecraft:oak_planks":4})}
        lines=[work(10,"DECISION","kind=PRODUCE target=rule score=90"),work(11,"EFFECT_OBSERVED","NATIVE_CRAFT_OBSERVED kind=PRODUCE target=rule"),"SKYLYN_EFFECT "+json.dumps(craft)]
        r=audit(lines)
        self.assertEqual(r["observed_production"]["absolute_item_deltas"]["crafting:minecraft:oak_planks"],4)
        dup=audit(lines+[lines[-1]])
        self.assertEqual(dup["observed_production"]["effect_counts"],{})
        self.assertGreater(dup["invalid_or_duplicate_records"],0)
    def test_false_facility_without_receipt(self):
        row={"schema":1,"actor":"a","group":"g","task":"t","kind":"FACILITY","item":"minecraft:crafting_table","outcome":"PLACED","reported_ok":True,
            "before":boundary(10,{"minecraft:crafting_table":1},True),"after":boundary(11,{},True,"minecraft:crafting_table")}
        lines=[work(10,"DECISION","kind=FACILITY target=table score=90"),work(11,"EFFECT_OBSERVED","PLACED kind=FACILITY target=table"),"SKYLYN_EFFECT "+json.dumps(row)]
        self.assertEqual(audit(lines)["observed_production"]["effect_counts"],{})
        self.assertEqual(audit(lines+[work(11,"FACILITY_SHARED","role=table")])["observed_production"]["effect_counts"],{"facility_placement":1})
    def test_unclosed_not_actor_time(self):
        r=audit([work(10,"DECISION","kind=SCOUT target=x score=2")])
        self.assertIsNone(r["closed_task_survey_tick_share"])
if __name__=="__main__":unittest.main()
