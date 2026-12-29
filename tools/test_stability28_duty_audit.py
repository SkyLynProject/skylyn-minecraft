import unittest
from stability28_duty_audit import audit


def row(tick, event, tail, actor='a'):
    return f'SKYLYN_WORK tick={tick} actor={actor} task=none mission=none event={event} pos=0, 64, 0 {tail}'


def assigned(tick, mid, goal='SUPPLY:materials'):
    return row(tick, 'MISSION_ASSIGNED', f'id={mid} goal={goal} group=g')


def bound(tick, mid, duty='d', order='o', goal='SUPPLY:materials'):
    return row(tick, 'L2_WORK_DUTY_BOUND', f'mission_ref={mid} duty={duty} order={order} goal={goal} credit=0')


def closed(tick, mid, state='ACCEPTED'):
    return row(tick, 'L2_WORK_BATCH_CLOSED', f'mission_ref={mid} duty=d order=o state={state} continuation=true')


class DutyAuditTest(unittest.TestCase):
    def test_batches_and_recovery(self):
        lines = [assigned(1,'m1'), bound(1,'m1'), closed(4,'m1'), assigned(5,'m2'), bound(5,'m2'), closed(8,'m2','PAUSED'), row(8,'L3_DUTY_RECOVERY_PENDING','closed_mission=m2 duty=d order=o credit=0'), assigned(110,'m3'), bound(110,'m3'), assigned(120,'m4','SUPPLY:food'), bound(120,'m4','e','p','SUPPLY:food')]
        result = audit(lines)
        self.assertEqual(result['counts']['reported_completed_batch_continuation'],1)
        self.assertEqual(result['counts']['reported_recovery_continuation'],1)
        self.assertEqual(result['duty_change_rate'],1/3)
        self.assertIsNone(result['autonomy_pass'])

    def test_legacy_and_missing(self):
        result = audit([assigned(1,'m1'), assigned(2,'m2','SUPPLY:food')])
        self.assertIsNone(result['duty_change_rate'])
        self.assertEqual(result['goal_change_rate'],1)
        self.assertEqual(result['counts']['unbound_transitions'],1)

    def test_unmatched_and_duplicate(self):
        result = audit([assigned(1,'m1'), bound(1,'m1'), bound(1,'m1'), bound(2,'unknown'), assigned(3,'m2'), bound(3,'m2')])
        self.assertEqual(result['issues']['duplicate_L2_WORK_DUTY_BOUND'],1)
        self.assertEqual(result['issues']['unmatched_binding'],1)
        self.assertEqual(result['counts']['unverified_same_duty_transition'],1)
        self.assertNotIn('reported_completed_batch_continuation',result['counts'])

    def test_conflicting_bind_excluded(self):
        result = audit([assigned(1,'m1'),bound(1,'m1'),bound(1,'m1','other'),closed(2,'m1'),assigned(3,'m2'),bound(3,'m2')])
        self.assertEqual(result['issues']['conflicting_L2_WORK_DUTY_BOUND'],1)
        self.assertEqual(result['binding_coverage'],0.5)
        self.assertIsNone(result['duty_change_rate'])

    def test_same_tick_excluded(self):
        result = audit([assigned(1,'m1'),bound(1,'m1'),assigned(1,'m2'),bound(1,'m2','e')])
        self.assertIsNone(result['duty_change_rate'])
        self.assertEqual(result['counts']['unclassified_transitions'],1)

if __name__ == '__main__':
    unittest.main()
