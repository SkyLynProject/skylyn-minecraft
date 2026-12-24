import pathlib,tempfile,unittest,copy
from ar4_integration_audit import analyze
from build_gate import REQUIRED_CLASSES,source_fingerprint
from playability_suite import preflight
from ar4_acceptance import assess
class IntegrationTest(unittest.TestCase):
    def event(self,e,detail,actor="aa",task="t",mission="m"):
        return f"SKYLYN_WORK tick=10 actor={actor} task={task} mission={mission} event={e} pos=0,0,0 {detail}"
    def valid(self):
        return [
         self.event("FORESTRY_PROJECT_BEGIN","project=p"),
         self.event("FORESTRY_REMOVAL_SETTLED","project=p receipt=r clearance=false"),
         self.event("FORESTRY_PICKUP_SETTLED","project=p receipt=q support=false quantity=1 native_state=CANCELLED authority_current=false"),
         self.event("FORESTRY_PROJECT_RESULT","project=p state=PAUSED removed=1 clearance=0 collected=1 drop_debts=1 terrain_debts=0 stem_verified=false unknown=false"),
         self.event("FORESTRY_PROJECT_REATTACHED","project=p",actor="bb",task="u"),
         self.event("FORESTRY_PICKUP_SETTLED","project=p receipt=s support=false quantity=1 native_state=OBSERVED",actor="bb",task="u"),
         self.event("FORESTRY_PROJECT_RESULT","project=p state=COMPLETED removed=1 clearance=0 collected=2 drop_debts=0 terrain_debts=0 stem_verified=true unknown=false",actor="bb",task="u")]
    def test_receipt_handoff(self):
        r=analyze(self.valid());self.assertEqual(r["status"],"OBSERVED");self.assertEqual(r["completed"],1);self.assertEqual(r["receipt_count"],3)
    def test_replay_and_forged_total(self):
        rows=self.valid();rows.insert(3,rows[2]);self.assertEqual(analyze(rows)["status"],"REVIEW_REQUIRED")
        rows=self.valid();rows[-1]=rows[-1].replace("collected=2","collected=3");self.assertEqual(analyze(rows)["status"],"REVIEW_REQUIRED")
    def test_unknown_and_missing(self):
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
        rows=self.valid();rows[3]=rows[3].replace("unknown=false","unknown=true");self.assertEqual(analyze(rows)["status"],"REVIEW_REQUIRED")
        self.assertEqual(analyze(self.valid()[1:])["status"],"REVIEW_REQUIRED")
    def test_unfinished_and_capacity(self):
        self.assertEqual(analyze(self.valid()[:3])["active_at_end"],1)
        self.assertEqual(analyze([self.event("FORESTRY_PROJECT_ATTACH_DEFERRED","reason=JOURNAL_CAPACITY")])["status"],"REVIEW_REQUIRED")
    def test_default_16(self):
        import os
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td);t=p/"template";lib=t/"libraries/net/neoforged/neoforge/21.1.200";lib.mkdir(parents=True)
            (lib/("win_args.txt" if os.name=="nt" else "unix_args.txt")).write_text("fixture")
            (t/"eula.txt").write_text("eula=true")
            plan=preflight(t,p/"out",71,24000,4,25575,3)
            self.assertEqual(plan["cases"],[{"actors":16,"repeat":i} for i in range(1,4)])
            self.assertEqual(plan["standard"],"AR4-14J-16")
            self.assertEqual(len(preflight(t,p/"out",71,24000,4,25575,1,actor_counts="all")["cases"]),3)
    def test_source_digest_and_removed_class(self):
        self.assertNotIn("core/ProjectActionPermit",REQUIRED_CLASSES)
        self.assertIn("core/StrategicContinuity",REQUIRED_CLASSES)
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td);host=p/"neoforge-1.21.1";host.mkdir()
            for n in ("build.gradle","settings.gradle","gradle.properties","gradlew","gradlew.bat"):(host/n).write_text(n)
            (p/"settings.gradle").write_text("root")
            (p/"core").mkdir();(p/"core/build.gradle").write_text("core")
            a=source_fingerprint(p);(host/"build.gradle").write_text("modified")
            self.assertNotEqual(a,source_fingerprint(p))
    def test_standard_gate_fail_closed(self):
        plan={"version":"test","standard":"AR4-14J-16","ticks":24000,"cases":[{"actors":16,"repeat":1}]}
        fp={"scheme":"skylyn-build-input-v1","sha256":"a"*64,"files":1}
        build={"version":"test","host_build":"PASS","jar":"PASS","rebuilt":True,"jar_sha256":"a","inputs_before":fp,"inputs_after":dict(fp)}
        row={"case":plan["cases"][0],"exit_code":0,"integration_audit":{"status":"OBSERVED","errors":[],"reviews":[]},
             "evidence":{"runtime_qualified":True,"invalid_records":0,"duplicate_records":0,"missing_task_boundaries":0,"repeated_terminal_records":0},
             "settlement_evidence":{"diagnostic_error_count":0},"sample_metrics":{"organization":{"status":"OBSERVED","group_workload_matching_samples":1,"group_workload_mismatching_samples":0,"group_workload_missing_samples":0}}}
        results={"version":"test","build_exit":0,"jar_sha256":"a","cases":[row]}
        self.assertEqual(assess(plan,results,build)["status"],"EVIDENCE_READY")
        self.assertIsNone(assess(plan,results,build)["autonomy_pass"])
        for field in ("inputs_after","rebuilt"):
            bad=copy.deepcopy(build);bad.pop(field);self.assertEqual(assess(plan,results,bad)["status"],"REVIEW_REQUIRED")
        row.pop("integration_audit");self.assertEqual(assess(plan,results,build)["status"],"REVIEW_REQUIRED")
if __name__=="__main__":unittest.main()
