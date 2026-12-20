import unittest,json
from playability_evidence import screen,PREFIX
from test_playability import boundary,effect,perf
from longitudinal import organization_metrics
class IntegratedEvidenceTest(unittest.TestCase):
    def ranged(self, debit=1, damage=4, state="DAMAGE_OBSERVED", target="abcd", repeat=False, missing=False):
        b=boundary(101,enemy="abcd",enemy_alive=True,enemy_health=20,stock={"minecraft:arrow":2})
        a=boundary(102,enemy="abcd",enemy_alive=True,enemy_health=16,stock={"minecraft:arrow":2-debit})
        row=effect("DEFEND","COMBAT_RANGED_DAMAGE_OBSERVED",b,a)
        receipt=f"SKYLYN_WORK tick=1102 actor=aa task=t mission=none event=RANGED_REPORT pos=0 combat=c target={target} projectile=arrow-id launched=true state={state} damage={damage} status=RANGED_DAMAGE_OBSERVED"
        lines=["SKYLYN_WORK tick=1 actor=aa task=none event=REGISTER pos=0 group=g profile=FULL",perf(100),
               "SKYLYN_WORK tick=1101 actor=aa task=t mission=none event=DECISION pos=0 kind=DEFEND",
               receipt,
               "SKYLYN_WORK tick=1102 actor=aa task=t mission=none event=COMBAT_REPORT pos=0 target=abcd damageDealt=4.0 observedHits=1",
               PREFIX+json.dumps(row),"SKYLYN_WORK tick=1102 actor=aa task=t mission=none event=EFFECT_OBSERVED pos=0 COMBAT_RANGED_DAMAGE_OBSERVED kind=DEFEND",perf(200)]
        if repeat:lines.insert(4,receipt)
        if missing:lines.remove(receipt)
        return screen(lines,{"start_server_tick":100,"end_server_tick":200,"registered":["aa"]},"full",True)
    def test_ranged_damage_requires_debit_and_target(self):
        self.assertEqual(self.ranged()["abilities"]["ranged_damage"],"OBSERVED")
        for r in (self.ranged(debit=0),self.ranged(target="other")):
            self.assertEqual(r["abilities"]["ranged_damage"],"NOT_OBSERVED")
            self.assertEqual(r["abilities"]["combat_damage"],"NOT_OBSERVED")
    def test_launch_is_not_hit(self):
        r=self.ranged(damage=0,state="NO_CONFIRMED_DAMAGE")
        self.assertEqual(r["abilities"]["ranged_launch"],"OBSERVED")
        self.assertEqual(r["abilities"]["ranged_damage"],"NOT_OBSERVED")
        self.assertEqual(r["abilities"]["combat_damage"],"NOT_OBSERVED")
    def test_duplicate_receipt_is_incomplete(self):
        self.assertEqual(self.ranged(repeat=True)["abilities"]["ranged_damage"],"INCOMPLETE")
    def test_missing_ranged_receipt_is_incomplete(self):
        self.assertEqual(self.ranged(missing=True)["abilities"]["ranged_damage"],"INCOMPLETE")
    def test_missing_workload_is_not_matching(self):
        a={"id":"a","group":"g","mission_lane":"none","task_kind":"none"}
        r=organization_metrics([{"actors":[a],"groups":[{"id":"g","workload":{}}]},{"actors":[a],"groups":[{"id":"g"}]}])
        self.assertEqual(r["group_workload_matching_samples"],1)
        self.assertEqual(r["group_workload_missing_samples"],1)
        self.assertEqual(r["group_workload_mismatching_samples"],0)
