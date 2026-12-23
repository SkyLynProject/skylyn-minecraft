import unittest
from state_evidence import development_observations
class CapEvidenceTest(unittest.TestCase):
    def test_missing_not_zero(self):
        r=development_observations([{"groups":[{}]}])
        self.assertIsNone(r["registered_shelter_samples"])
        self.assertIsNone(r["source_present"])
        self.assertEqual(r["irrigation_missing_samples"],1)
    def test_observed_zero_and_unknown(self):
        r=development_observations([{"groups":[{"shelter_project_present":False,"irrigation_sources":[]}]}])
        self.assertEqual(r["registered_shelter_samples"],0)
        self.assertEqual(r["registered_source_samples"],0)
        r=development_observations([{"groups":[{"irrigation_sources":[{"loaded":False},{"loaded":True,"source":False},{"loaded":True,"source":True},{"source":False}]}]}])
        self.assertEqual((r["source_present"],r["source_absent"],r["source_unknown"]),(1,1,2))
    def test_structure_evidence_requires_current_access(self):
        g={"shelter_project_present":True,"shelter":{"construction_observed":True,"intact":30,"total":30,"access_observed":True}}
        self.assertEqual(development_observations([{"groups":[g]}])["complete_intact_access_samples"],0)
        g["shelter_access_known"]=True
        self.assertEqual(development_observations([{"groups":[g]}])["complete_intact_access_samples"],1)
