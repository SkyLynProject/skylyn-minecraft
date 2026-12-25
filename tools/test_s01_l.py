import json,pathlib,tempfile,unittest,copy
from server_research import TickSprint,field_marker_check,experiment_gate,VERSION
from state_evidence import summarize
from s01_field_review import load,review,snapshot_work_time
from test_state_evidence import frame,line
from test_m70_gate import perf,register
from test_s01_field_review import fixture
from playability_suite import preflight
from ar4_acceptance import assess

class SprintTest(unittest.TestCase):
    def test_console_sprint_delayed_until_baseline(self):
        x=TickSprint("sprint",24000)
        self.assertEqual(x.cleanup(),[])
        self.assertFalse(x.acknowledged)
        self.assertEqual(x.start(200,1.0,True),["tick sprint 24200t","tick query"])
        self.assertEqual(x.start(300,2.0,True),[])
        self.assertEqual(x.finish_reason(),"sprint_unconfirmed")
        self.assertFalse(x.expired(30.9));self.assertTrue(x.expired(31))
        x.observe("[Server thread/INFO]: The game is sprinting")
        self.assertEqual(x.finish_reason(),"tick_budget_observed")
        self.assertFalse(x.expired(99))
        self.assertEqual(x.cleanup(),["tick sprint stop","tick query"])
        self.assertTrue(x.receipt()["acknowledged"])
    def test_reject_does_not_fallback(self):
        x=TickSprint("sprint",100)
        self.assertEqual(x.start(100,2,False),[])
        self.assertEqual(x.finish_reason(),"sprint_population_mismatch")
        x=TickSprint("sprint",100);x.start(100,2,True)
        x.observe("Unknown or incomplete command")
        self.assertEqual(x.finish_reason(),"sprint_command_rejected")
    def test_realtime_no_commands(self):
        x=TickSprint("realtime",100)
        self.assertEqual(x.start(100,0,True),[])
        self.assertEqual(x.cleanup(),[])
        self.assertEqual(x.finish_reason(),"tick_budget_observed")
    def test_clock_and_population_exact(self):
        lines=[register("aa",100),perf(100,1),perf(300,1)]
        r=experiment_gate(lines,1,"full",200,"tick_budget_observed",0,True)
        self.assertFalse(r["checks"]["exact_contiguous_window"])
        self.assertFalse(r["runtime_window_pass"])
        self.assertFalse(experiment_gate([register("aa"),perf(100,1),perf(100,1),perf(200,1)],1,"full",100,"tick_budget_observed",0,True)["runtime_window_pass"])
        a=frame(100);b=frame(200);b["actors"][0]["world_tick"]=a["actors"][0]["world_tick"]
        r,_=summarize([line(a),line(b)],{"runtime_window_pass":True,"registered":["aa"],"start_server_tick":100,"end_server_tick":200},"full",[100,200])
        self.assertFalse(r["state_coverage_pass"]);self.assertEqual(r["world_clock_mismatch_count"],1)
    def test_field_marker_identity_and_radius(self):
        m={"version":VERSION,"actors":16,"profile":"full","work_radius":24,"origin":[3,17]}
        s=f"SKYLYN_FIELD_START stage=S01-L version={VERSION} requested=16 profile=FULL radius=24 origin=3, 64, 17 dimension=minecraft:overworld server_tick=111 world_tick=111 snapshot=true"
        self.assertTrue(field_marker_check([s],m)["valid"])
        self.assertFalse(field_marker_check([s,s],m)["valid"])
        self.assertFalse(field_marker_check([s.replace("radius=24","radius=25")],m)["valid"])
        self.assertFalse(field_marker_check([s.replace("origin=3","origin=4")],m)["valid"])
    def test_work_time_not_interpolated_or_credited(self):
        a=frame(100);a["actors"][0].update(work_time={"IDLE":10},worker_generation="g1")
        b=frame(200);b["actors"][0].update(work_time={"IDLE":40,"ACTIVE_TASK":70},worker_generation="g1")
        c=frame(300);c["actors"][0].update(work_time={"ACTIVE_TASK":30},worker_generation="g2")
        r=snapshot_work_time({100:a,200:b,300:c},{"aa"},{"aa"},100,300)
        self.assertEqual(r["work_time"],{"IDLE":30,"ACTIVE_TASK":70})
        self.assertEqual(r["unknown_actor_ticks"],100)
        self.assertEqual(r["skipped_intervals"],{"generation_boundary":1})
        r=snapshot_work_time({100:a,300:c},{"aa"},set(),100,300)
        self.assertEqual(r["recorded_actor_ticks"],0)
        bad=copy.deepcopy(b);bad["actors"][0]["work_time"]["ACTIVE_TASK"]=101
        self.assertEqual(snapshot_work_time({100:a,200:bad},{"aa"},set(),100,200)["invalid_interval_count"],1)
    def test_post_registration_measured_prefix(self):
        with tempfile.TemporaryDirectory() as td:
            path=pathlib.Path(td)/"raw.log"
            # FIELD_START precedes first PERF by 100 ticks. Snapshot's observed
            # world clock has a different offset from server tick.
            raw=fixture();raw=[l for l in raw if "SKYLYN_PERF tick=100 " not in l]
            state=frame(200);actor=state["actors"][0]
            state["actors"]=[{**actor,"id":f"00000000-0000-0000-0000-{n:012d}","world_tick":1200,"work_time":{"ACTIVE_TASK":100},"worker_generation":f"g{n}"} for n in range(16)]
            i=next(i for i,l in enumerate(raw) if "SKYLYN_PERF tick=200 " in l);raw.insert(i,line(state))
            second=copy.deepcopy(state);second["server_tick"]=300
            for a in second["actors"]:a["world_tick"]=1300;a["work_time"]["ACTIVE_TASK"]=200
            i=next(i for i,l in enumerate(raw) if "SKYLYN_PERF tick=300 " in l);raw.insert(i,line(second))
            path.write_text("\n".join(raw))
            r=review(load(path),100)
            self.assertEqual(r["measurement"]["server_start"],200)
            self.assertEqual(r["measurement"]["world_start"],1200)
            self.assertEqual(r["elapsed_available_ticks"],100)
            self.assertEqual(r["work_time"]["ACTIVE_TASK"],1600)
            self.assertEqual(r["unknown_actor_ticks"],0)
    def test_fixed_plan_and_acceptance_require_ack_and_clock(self):
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td);t=p/"template";lib=t/"libraries/net/neoforged/neoforge/21.1.200";lib.mkdir(parents=True)
            (lib/("win_args.txt" if __import__("os").name=="nt" else "unix_args.txt")).write_text("fixture")
            (t/"eula.txt").write_text("eula=true\n")
            plan=preflight(t,p/"out",19970823,24000,4,25576,1,world_spawn=True,tick_mode="sprint")
            self.assertEqual(plan["field_contract"],"S01-L")
            alt=preflight(t,p/"out",123,24000,4,25576,1,world_spawn=True,tick_mode="sprint")
            self.assertEqual(alt["field_contract"],"diagnostic")
            fp={"scheme":"skylyn-build-input-v1","sha256":"a"*64,"files":1}
            build={"version":VERSION,"host_build":"PASS","jar":"PASS","rebuilt":True,"jar_sha256":"a","inputs_before":fp,"inputs_after":fp}
            row={"case":plan["cases"][0],"exit_code":0,"integration_audit":{"status":"OBSERVED","errors":[],"reviews":[]},"evidence":{"runtime_qualified":True,"invalid_records":0,"duplicate_records":0,"missing_task_boundaries":0,"repeated_terminal_records":0},
               "settlement_evidence":{"diagnostic_error_count":0},"sample_metrics":{"organization":{"status":"OBSERVED","group_workload_matching_samples":1,"group_workload_mismatching_samples":0,"group_workload_missing_samples":0}},
               "world_clock_continuous":True,"field_marker":{"valid":True},"tick_mode":"sprint","tick_control":{"mode":"sprint","acknowledged":True}}
            results={"version":VERSION,"build_exit":0,"jar_sha256":"a","cases":[row]}
            self.assertEqual(assess(plan,results,build)["status"],"EVIDENCE_READY")
            self.assertIsNone(assess(plan,results,build)["autonomy_pass"])
            row["tick_control"]["acknowledged"]=False
            self.assertEqual(assess(plan,results,build)["status"],"REVIEW_REQUIRED")
if __name__=="__main__":unittest.main()
