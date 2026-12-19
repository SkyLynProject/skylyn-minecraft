import unittest
from movement_evidence import analyze
def record(d=5,w=10,dist=2,result="ARRIVED",suffix=""):
    return f"SKYLYN_MOVE actor=aa target=1, 2, 3 result={result} continuous=1 retries=0 peer_waits=0 drive_ticks={d} wait_ticks={w} distance={dist} {suffix}"
class MovementEvidenceTest(unittest.TestCase):
    def test_old_log_and_noop(self):
        r=analyze([record(),record(0,1,0),record(0,1,0)])
        self.assertEqual(r["zero_displacement_arrivals"],2)
        self.assertEqual(r["wait_fraction"],2/3)
        self.assertIsNone(r["wait_breakdown"])
    def test_complete_new_log(self):
        s="scan_ticks=4 search_ticks=3 peer_wait_ticks=2 other_wait_ticks=1 scanned_cells=128 cache_plans=1 lookahead_plans=1 lookahead_accepted=1"
        r=analyze([record(suffix=s)])
        self.assertEqual(r["wait_breakdown"]["scan_ticks"],4)
        self.assertEqual(r["diagnostic_records"],1)
    def test_mismatch_and_mixed(self):
        s="scan_ticks=0 search_ticks=0 peer_wait_ticks=0 other_wait_ticks=0 scanned_cells=1 cache_plans=0 lookahead_plans=0 lookahead_accepted=0"
        self.assertEqual(analyze([record(suffix=s)])["invalid_diagnostics"],1)
        self.assertIsNone(analyze([record(suffix=s),record()])["wait_breakdown"])
