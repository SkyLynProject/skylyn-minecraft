import hashlib
import unittest
from n2_i_audit import audit

ACTORS=[f"00000000-0000-0000-0000-{i:012x}" for i in range(16)]
def logrow(ev,detail,tick=300,actor=ACTORS[0]):
    return f"SKYLYN_WORK tick={tick} actor={actor} task=none event={ev} pos=0, 1, 2 {detail}"

def fixture(*rows):
    lines=[logrow("REGISTER","",0,a) for a in ACTORS]+[
        "SKYLYN_PERF tick=200 actors=16 state=baseline",*rows,
        "SKYLYN_PERF tick=24200 actors=16 state=final"]
    raw="\n".join(lines).encode()
    return raw,dict(sha256=hashlib.sha256(raw).hexdigest(),evidence_error_count=0,
       measurement=dict(baseline_line=17,final_perf_line=len(lines),world_clock_mismatch_count=0,
          server_start=200,server_end=24200))

class AuditTest(unittest.TestCase):
    def test_actual_and_legacy_remain_distinct(self):
        r=audit(*fixture(
            logrow("MINE_CONDITION_BLOCKED","project=p site=-4, 60, 294 reason=protected_surface n2i=1 actual_denial=CELL_TARGET_LAND legacy_surface_recheck=CUT_LAND"),
            logrow("MINE_OFFER_GATE","gate=cell_unsafe n2i=1 actual_denial=CUT_MOVEMENT_DESTINATION project=p site=-4, 60, 294"),
        ))
        self.assertEqual(r["status"],"MEASURED")
        self.assertEqual(r["condition"][0]["site"],[-4,60,294])
        self.assertEqual(r["condition_summary"]["by_first_denial"],{"CELL_TARGET_LAND":1})
        self.assertEqual(r["legacy_surface_recheck_counts"],{"CUT_LAND":1})
    def test_missing_actual_invalid(self):
        r=audit(*fixture(logrow("MINE_OFFER_GATE","gate=cell_unsafe")))
        self.assertEqual(r["status"],"INVALID")
    def test_stale_gate_invalid(self):
        r=audit(*fixture(logrow("MINE_OFFER_GATE","gate=mine_service_busy n2i=1 actual_denial=CUT_LAND")))
        self.assertEqual(r["status"],"INVALID")
    def test_no_samples_not_pass(self):
        r=audit(*fixture(logrow("MINE_OFFER_GATE","gate=mine_service_busy")))
        self.assertEqual(r["status"],"NO_OPPORTUNITY")
    def test_scope_error(self):
        raw,c=fixture()
        c["measurement"]["world_clock_mismatch_count"]=1
        with self.assertRaises(ValueError):
            audit(raw,c)

if __name__=="__main__":
    unittest.main()
