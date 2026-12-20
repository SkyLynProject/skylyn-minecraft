import unittest
from settlement_evidence import analyze
def event(t,event,detail,actor="aa",task="t"):
    return f"SKYLYN_WORK tick={t} actor={actor} task={task} mission=m event={event} pos=0,0,0 {detail}"
class IntegrationTest(unittest.TestCase):
    def test_workload_receipts_and_attribution(self):
        receipt="id=p capability=skylyn:pickup state=OBSERVED confirmed=3 reason=COMPLETED"
        lines=[event(1,"REGISTER","group=g profile=FULL"),event(2,"L2_WORKLOAD","group=g lanes={exploration=2, cultivation=1}"),
               event(3,"L2_WORK_ASSIGNED","lane=exploration score=90 workload={}"),
               event(4,"L4_PROCESS_RESULT",receipt),event(4,"L4_PROCESS_RESULT",receipt),
               event(5,"L3_PLAN_ADVANCED","step=CRAFT"),
               event(6,"BASE_LAYOUT","connected=20 access=7 warehouse=2 workshop=1"),
               event(7,"SURVEY_RESULT","relevant=0 map_gain=5 actor_sector_entries=2 shared_sector_delta=-1"),event(8,"FOREST_REPLANTED","site=0,0,0 item=minecraft:oak_sapling"),event(9,"ANIMAL_FEED","animal=x species=minecraft:cow item=minecraft:wheat offspring_unverified=true")]
        r=analyze(lines)
        self.assertEqual(r["latest_workload_by_group"]["g"]["lanes"],{"exploration":2,"cultivation":1})
        self.assertEqual(r["assignment_events"],{"exploration":1})
        self.assertEqual(r["unique_process_receipts"],{"skylyn:pickup:OBSERVED":1})
        self.assertEqual(r["plan_events"],{"L3_PLAN_ADVANCED":1})
        self.assertEqual(r["latest_layout_by_group"]["g"]["access"],7)
        self.assertEqual(r["survey_cache_events"]["shared_sector_delta"],-1)
        self.assertEqual(r["forest_receipts"],{"FOREST_REPLANTED":1})
        self.assertEqual(r["husbandry_receipts"],{"feed_observed":1})
        self.assertEqual(r["diagnostic_error_count"],0)
        self.assertIsNone(r["autonomy_pass"])
    def test_conflicting_and_unknown_receipts(self):
        lines=[event(1,"L4_PROCESS_RESULT","id=p capability=move state=BLOCKED confirmed=0 reason=stale"),
               event(2,"L4_PROCESS_RESULT","id=p capability=move state=OBSERVED confirmed=1 reason=ARRIVED"),
               event(3,"L4_PROCESS_RESULT","id=q capability=move state=RUNNING confirmed=0 reason=waiting")]
        r=analyze(lines)
        self.assertEqual(r["diagnostic_error_count"],2)
        self.assertEqual(r["unique_process_receipts"],{"move:BLOCKED":1})
    def test_engineering_receipts(self):
        placed=event(2,"ENGINEERING_PLACED","project=e site=1, 63, 0 material=minecraft:cobblestone remaining=1")
        lines=[event(1,"ENGINEERING_PLANNED","project=e kind=access cells=2"),placed,placed,
               event(3,"ENGINEERING_INVALIDATED","project=e site=2, 63, 0"),
               event(4,"ENGINEERING_TERMINAL","project=e accepted=false placed=1 total=2")]
        r=analyze(lines)
        self.assertEqual(r["engineering_receipts"],{"ENGINEERING_PLANNED":1,"ENGINEERING_PLACED":1,"ENGINEERING_INVALIDATED":1,"ENGINEERING_TERMINAL":1})
        self.assertIsNone(r["autonomy_pass"])
    def test_defense_receipts(self):
        lines=[event(1,"DEFENSE_ADVICE","target=e engage=false slot=false strong=true additional=0 projectiles=0"),
               event(2,"DEFENSE_ADVICE","target=e engage=true slot=true strong=true additional=0 projectiles=0"),
               event(3,"EQUIPMENT_READY","count=2 mainhand=empty"),
               event(4,"COMBAT_REPORT","Snapshot[status=TARGET_DEFEATED_OR_LOST] status=TARGET_DEFEATED_OR_LOST")]
        r=analyze(lines)
        self.assertEqual(r["defense_receipts"],{"advice_evade":1,"capacity_limited":1,"advice_engage":1,"reported_TARGET_DEFEATED_OR_LOST":1})
        self.assertEqual(r["equipment_receipts"],{"reported_changes":2,"maintenance_events":1})
        self.assertIsNone(r["autonomy_pass"])
    def test_missing_evidence(self):
        r=analyze([])
        self.assertEqual(r["latest_workload_by_group"],{})
        self.assertEqual(r["survey_cache_events"],{})
        self.assertIsNone(r["autonomy_pass"])
if __name__=="__main__":unittest.main()
