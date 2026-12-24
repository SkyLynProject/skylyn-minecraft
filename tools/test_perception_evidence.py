import unittest
from perception_evidence import analyze
def row(t,frames,rays,rejected,samples,heard,objects="TRUNK=2",cue="none"):
    return f"SKYLYN_PERCEPTION actor=aa tick={t} frames={frames} rays={rays} rejected={rejected} samples={samples} heard={heard} objects={{{objects}}} cue={cue}"
class PerceptionEvidenceTest(unittest.TestCase):
    def test_missing_and_measured_zero(self):
        self.assertEqual(analyze([],["aa"])["status"],"INCOMPLETE")
        r=analyze([row(100,1,24,0,18,0)],["aa"])
        self.assertEqual(r["status"],"OBSERVED")
        self.assertEqual(r["actors"]["aa"]["last"]["heard"],0)
        self.assertIsNone(r["actors"]["aa"]["between_reports"])
    def test_counter_deltas(self):
        r=analyze([row(100,1,24,0,18,0),row(200,3,70,2,50,2,cue="HOSTILE:2:MIDDLE")],["aa"])
        self.assertEqual(r["actors"]["aa"]["between_reports"]["rays"],46)
        self.assertEqual(r["actors"]["aa"]["between_reports"]["heard"],2)
    def test_invalid_or_reset(self):
        self.assertEqual(analyze([row(100,1,25,0,18,0)],["aa"])["errors"],1)
        self.assertEqual(analyze([row(100,2,48,0,20,2),row(200,1,24,0,10,0)],["aa"])["status"],"INCOMPLETE")
        self.assertEqual(analyze([row(100,1,24,0,18,0,cue="HOSTILE:8:NEAR")],["aa"])["errors"],1)
