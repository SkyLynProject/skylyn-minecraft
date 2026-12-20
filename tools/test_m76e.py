import unittest
from settlement_evidence import analyze
class WorkTimeEvidenceTest(unittest.TestCase):
    def event(self,t,name,detail):
        return f"SKYLYN_WORK tick={t} actor=aa task=none mission=none event={name} pos=0,0,0 {detail}"
    def test_latest_counters_and_admission(self):
        e=self.event
        rows=[e(1,"REGISTER","group=g profile=FULL"),
              e(100,"WORK_TIME","group=g state=ACTIVE_TASK idle_age=0 ticks={ACTIVE_TASK=60, NO_LOCAL_OFFER=40}"),
              e(200,"WORK_TIME","group=g state=RECIPE_PENDING idle_age=15 ticks={ACTIVE_TASK=140, NO_LOCAL_OFFER=45, RECIPE_PENDING=15}"),
              e(201,"ADMISSION_RETRY","kind=HAUL target=x reason=STOCK_RESERVATION cooldown=30"),
              e(202,"L2_RECONCILE","goal=SUPPLY:materials action=release_blocked_member alternate_ready=true blocked_ticks=10")]
        r=analyze(rows)
        self.assertEqual(r["work_time"]["total_actor_ticks"],200)
        self.assertAlmostEqual(r["work_time"]["task_occupancy_fraction"],.7)
        self.assertEqual(r["admission_retries"],{"STOCK_RESERVATION":1})
        self.assertEqual(r["blocked_releases"],{"alternate_ready":1})
        self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(analyze(rows+[e(300,"WORK_TIME","group=g state=ACTIVE_TASK idle_age=0 ticks={ACTIVE_TASK=1}")])["diagnostic_error_count"],1)
    def test_missing_is_not_zero_and_registration_reset(self):
        e=self.event
        self.assertEqual(analyze([])["work_time"]["status"],"NOT_OBSERVED")
        rows=[e(1,"REGISTER","group=g"),e(100,"WORK_TIME","group=g state=ACTIVE_TASK idle_age=0 ticks={ACTIVE_TASK=100}"),
              e(101,"REGISTER","group=g"),e(120,"WORK_TIME","group=g state=NO_LOCAL_OFFER idle_age=19 ticks={NO_LOCAL_OFFER=20}")]
        r=analyze(rows)
        self.assertEqual(r["work_time"]["total_actor_ticks"],120)
        self.assertEqual(r["diagnostic_error_count"],0)
