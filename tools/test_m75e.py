import unittest
from settlement_evidence import analyze
class RangedEvidenceTest(unittest.TestCase):
    def test_exact_ranged_reports(self):
        def event(t,task,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task={task} mission=none event=RANGED_REPORT pos=0,0,0 {detail}"
        hit=event(1,"t1","combat=c1 target=e projectile=a launched=true state=DAMAGE_OBSERVED damage=3.5 status=RANGED_DAMAGE_OBSERVED")
        miss=event(2,"t2","combat=c2 target=e projectile=b launched=true state=NO_CONFIRMED_DAMAGE damage=0 status=RANGED_NO_CONFIRMED_DAMAGE")
        r=analyze([hit,miss])
        self.assertEqual(r["ranged_receipts"],{"reports":2,"launches":2,"confirmed_damage_events":1,"no_confirmed_damage":1})
        self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(analyze([hit,hit])["diagnostic_error_count"],1)
        bad=event(3,"t3","combat=c3 target=e projectile=none launched=false state=DAMAGE_OBSERVED damage=4 status=x")
        self.assertEqual(analyze([bad])["diagnostic_error_count"],1)
