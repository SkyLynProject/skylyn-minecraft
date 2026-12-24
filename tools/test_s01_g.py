import json,unittest
from server_research import experiment_gate
def scenario(respawn=True):
    actor="00000000-0000-0000-0000-000000000001"
    def e(t,event,detail):return f"SKYLYN_WORK tick={t} actor={actor} task=none mission=none event={event} pos=0, 64, 0 {detail}"
    def perf(t):return f"SKYLYN_PERF tick={t} actors=1 mod_avg_ms=1.0 mod_max_ms=2.0 move_avg_ms=0.2 production_avg_ms=0.1 settlement_avg_ms=0.5 queue=0 catalog=READY interval_ms=50.0"
    lines=[e(101,"REGISTER","group=g profile=FULL"),perf(200),e(220,"ACTOR_DEATH","cause=fall"),e(220,"REVOKED","reason=EXPERIMENTAL_RESPAWN")]
    if respawn:
        lines += [e(220,"REGISTER","group=g profile=FULL"),"SKYLYN_RESPAWN "+json.dumps(dict(actor=actor,lease_restored=True,inventory_equal=True,equipment_equal=True,expiry_unchanged=True,death_counted=True))]
    return lines+[perf(300)]
class RecoveryGateTest(unittest.TestCase):
    def test_reconciled_death_not_death_free(self):
        r=experiment_gate(scenario(),1,"full",100,"tick_budget_observed",0,True)
        self.assertTrue(r["runtime_window_pass"])
        self.assertFalse(r["death_free"])
        self.assertEqual(sum(r["confirmed_respawns"].values()),1)
    def test_unresolved_death_not_qualified(self):
        r=experiment_gate(scenario(False),1,"full",100,"tick_budget_observed",0,True)
        self.assertFalse(r["runtime_window_pass"])
        self.assertFalse(r["death_free"])
if __name__=="__main__":unittest.main()
