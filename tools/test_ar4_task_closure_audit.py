import json, unittest
from ar4_task_closure_audit import audit

def w(t,event,tail,actor="a",task="t",mission="m",pos="0, 64, 0"):
    return f"SKYLYN_WORK tick={t} actor={actor} task={task} mission={mission} event={event} pos={pos} {tail}"

class TaskClosureTest(unittest.TestCase):
    def test_partial_snapshot_and_handoff(self):
        rows=[
          w(1,"ORG_TASK_CREATED","org_task=o role=table site=1, 64, 0"),
          w(2,"ORG_TASK_ATTACHED","org_task=o mission_ref=m"),
          w(3,"INTENT_CONDITION","org_task=o condition=REACH_AND_PLACE held=1"),
          w(4,"DISTRICT_TRIP_RESULT","lead=district-trip:FACILITY:table:1:1 result=ARRIVED",pos="1, 64, 0"),
          w(5,"ORG_TASK_ATTACHED","org_task=o mission_ref=n",actor="b",mission="n"),
          w(6,"INTENT_CONDITION","org_task=o condition=ACQUIRE_ITEM held=0",actor="b",mission="n"),
          w(10,"WORK_TIME","group=g ticks={ACTIVE_TASK=5, NO_LOCAL_OFFER=5}"),
          w(10,"WORK_TIME","group=g ticks={ACTIVE_TASK=2, NO_LOCAL_OFFER=8}",actor="b"),
          w(20,"WORK_TIME","group=g ticks={ACTIVE_TASK=10, NO_LOCAL_OFFER=10}"),
          w(3,"MISSION_ATTENTION","mission_ref=m lead=resource-trip:table:1"),
          w(4,"MISSION_ATTENTION","mission_ref=m lead=resource-trip:table:2"),
        ]
        report=audit(rows,2)
        self.assertIsNone(report["verified_facility_closures"])
        self.assertEqual(report["lead_switches"],1)
        self.assertEqual(len(report["reacquire_after_prior_held"]),1)
        self.assertEqual(len(report["effect_cell_arrivals"]),1)
        self.assertEqual(report["latest_complete_work_time"][0]["tick"],10)
        self.assertEqual(report["latest_complete_work_time"][0]["total_actor_ticks"],20)
        self.assertFalse(audit(rows,16)["latest_complete_work_time"])
    def test_join_requires_raw_and_organization_identity(self):
        item="minecraft:crafting_table"
        before={"server_tick":10,"world_tick":10,"stock":{item:1},"pos":[0,64,0],"site":[1,64,0],"block":"minecraft:air","log":False,"mineral":False}
        after=dict(before,server_tick=11,world_tick=11,stock={},block=item)
        raw={"schema":1,"actor":"a","group":"g","task":"t","kind":"FACILITY","item":item,"outcome":"PLACED","reported_ok":True,"before":before,"after":after}
        rows=[w(1,"ORG_TASK_CREATED","org_task=o role=table site=1, 64, 0"),
              w(2,"ORG_TASK_ATTACHED","org_task=o mission_ref=m"),
              w(10,"DECISION","kind=FACILITY target=table score=70"),
              w(11,"ORG_TASK_ACCEPTED","org_task=o mission_ref=m operation=t"),
              w(11,"FACILITY_SHARED","group=g role=table site=1, 64, 0"),
              w(11,"EFFECT_OBSERVED","PLACED kind=FACILITY target=table"),
              w(11,"MISSION_PROGRESS","id=m goal=FACILITY:table delta=1 outcome=PLACED"),
              w(11,"MISSION_ACCEPTED","id=m goal=FACILITY:table progress=1/1"),
              "SKYLYN_EFFECT "+json.dumps(raw)]
        result=audit(rows,1)
        self.assertEqual(len(result["verified_facility_closures"]),1)
        self.assertIsNone(result["autonomy_pass"])
        self.assertEqual(audit(rows[:3]+rows[4:],1)["verified_facility_closures"],[])
        self.assertEqual(audit(rows+[rows[-1]],1)["verified_facility_closures"],[])
        self.assertIsNone(audit(rows[:-1],1)["verified_facility_closures"])
if __name__=="__main__":unittest.main()
