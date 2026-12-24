import copy,unittest
from ar4_acceptance import assess
class AcceptanceTest(unittest.TestCase):
    def setUp(self):
        self.plan={"version":"test","cases":[{"actors":1,"repeat":1}]}
        identity={"status":"OBSERVED","commit":"test","tree":"tree","clean":True}
        self.build={"version":"test","host_build":"PASS","jar":"PASS","source_before":identity,"source_after":dict(identity),"rebuilt":True,"jar_sha256":"abc"}
        self.results={"version":"test","build_exit":0,"jar_sha256":"abc","cases":[{"case":self.plan["cases"][0],
            "exit_code":0,"evidence":{"runtime_qualified":True,"invalid_records":0,"duplicate_records":0,"missing_task_boundaries":0,
            "repeated_terminal_records":0,"uncertain_effects":[],"abilities":{"mining":"NOT_OBSERVED"}},
            "settlement_evidence":{"diagnostic_error_count":0},"sample_metrics":{"organization":{"status":"OBSERVED","group_workload_matching_samples":1,
            "group_workload_mismatching_samples":0,"group_workload_missing_samples":0}}}]}
    def assess(self):return assess(self.plan,self.results,self.build)
    def test_ready_not_autonomy(self):
        r=self.assess();self.assertEqual(r["status"],"EVIDENCE_READY")
        self.assertIsNone(r["autonomy_pass"]);self.assertIsNone(r["non_regression_pass"])
        self.assertEqual(r["cases"][0]["abilities"]["mining"],"NOT_OBSERVED")
    def test_build_or_source(self):
        self.build["rebuilt"]=False
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
        self.build["rebuilt"]=True;self.build["host_build"]="BLOCKED"
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
    def test_missing_duplicate_cases(self):
        self.results["cases"]*=2
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
        self.results["cases"]=[]
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
    def test_unknown_not_zero(self):
        e=self.results["cases"][0]["evidence"];e.pop("invalid_records")
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
        e["invalid_records"]=0;e["uncertain_effects"]=[{"outcome":"UNCONFIRMED"}]
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
    def test_jar_and_version(self):
        self.results["jar_sha256"]="bad"
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
        self.results["jar_sha256"]="abc";self.plan["version"]="older"
        self.assertEqual(self.assess()["status"],"REVIEW_REQUIRED")
if __name__=="__main__":unittest.main()
