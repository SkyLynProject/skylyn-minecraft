import unittest
from settlement_evidence import analyze
class ExpeditionMineEvidenceTest(unittest.TestCase):
    def test_travel_not_resource_and_removal_not_route(self):
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t{t} mission=m event={name} pos=0,0,0 {detail}"
        rows=[event(1,"EXPEDITION_DEPART","lead=resource-trip:CULTIVATE:food:1:2 waypoint=0,0,0"),
              event(2,"EXPEDITION_RESULT","lead=resource-trip:CULTIVATE:food:1:2 result=ARRIVED"),
              event(3,"EXPEDITION_RESOURCE_RECHECK","kind=seed site=1,64,0 result=observed"),
              event(4,"L2_MINE_PLANNED","project=p entrance=0,64,0 sections=3 cells=6"),
              event(5,"MINE_CELL_REMOVED","project=p site=1,65,0 progress=1/6"),
              event(6,"MINE_CELL_REMOVED","project=p site=1,64,0 progress=2/6"),
              event(7,"MINE_PROJECT_TERMINAL","project=p removed=2 reason=stalled route_unverified=true")]
        r=analyze(rows)
        self.assertEqual(r["expedition_receipts"],{"legs_started":1,"arrived":1,"resource_reobserved":1})
        self.assertEqual(r["mine_project_receipts"],{"planned":1,"observed_cell_removals":2,"terminal_reports":1})
        self.assertEqual(r["diagnostic_error_count"],0)
        self.assertIsNone(r["autonomy_pass"])
        rows.append(event(8,"MINE_CELL_REMOVED","project=p site=1,64,0 progress=2/6"))
        self.assertEqual(analyze(rows)["diagnostic_error_count"],1)
