import unittest
from settlement_evidence import analyze
class DistrictEvidenceTest(unittest.TestCase):
    def test_plan_and_return_are_not_building_or_deposit(self):
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t{t} mission=m event={name} pos=0,0,0 {detail}"
        rows=[event(1,"L2_FACILITY_SITE","role=table site=1, 64, 2 source=portfolio_plan district=WORKSHOP"),
              event(2,"L2_FACILITY_SITE","role=materials site=4, 64, 2 source=portfolio_plan district=STORAGE"),
              event(3,"L2_DISTRICT","kind=FOREST id=f anchor=25,64,0 source=28,64,0 evidence=observed_work_area"),
              event(4,"DISTRICT_TRIP_DEPART","lead=district-trip:DELIVER:materials:1:2 waypoint=4,64,0"),
              event(5,"DISTRICT_TRIP_RESULT","lead=district-trip:DELIVER:materials:1:2 result=ARRIVED")]
        r=analyze(rows)
        self.assertEqual(r["district_receipts"],{"planned_slots":2,"established_FOREST":1,"legs_started":1,"legs_arrived":1})
        self.assertEqual(r["diagnostic_error_count"],0)
        self.assertIsNone(r["autonomy_pass"])
        rows.append(event(6,"L2_FACILITY_SITE","role=minerals site=4, 64, 2 source=portfolio_plan district=STORAGE"))
        self.assertEqual(analyze(rows)["diagnostic_error_count"],1)
