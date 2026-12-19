import copy,json,pathlib,tempfile,unittest
from longitudinal import analyze_run,sample_metrics
from research_matrix import preflight,cohort,properties,fingerprint
from test_state_evidence import frame,line
from test_m70_gate import perf,register
from server_research import VERSION
def plan():
    return {"ticks":72000,"repeats":2,"profile":"full","origin":[0,0],
      "cases":[{"actors":n,"repeat":r,"server_dir":f"n{n}-r{r}"} for r in (1,2) for n in (1,4,16)]}
def cost(t):return f"SKYLYN_COST tick={t} progress_avg_ms=0.1 observation_avg_ms=1e-3 decision_avg_ms=0.02 snapshot_ms=2.0"
class MatrixTest(unittest.TestCase):
    def test_preflight_and_rotation(self):
        v=preflight(plan(),pathlib.Path("/tmp"),lambda _:{"seed":"42"})
        self.assertEqual([c["actors"] for c in v["cases"]],[1,4,16,4,16,1])
    def test_missing_repetition(self):
        p=plan();p["cases"].pop()
        with self.assertRaises(ValueError):preflight(p,pathlib.Path("/tmp"),lambda _: {})
    def test_duplicate_fixture(self):
        p=plan();p["cases"][1]["server_dir"]=p["cases"][0]["server_dir"]
        with self.assertRaises(ValueError):preflight(p,pathlib.Path("/tmp"),lambda _: {})
    def test_mismatched_config(self):
        with self.assertRaises(ValueError):preflight(plan(),pathlib.Path("/tmp"),lambda p:{"hash":p.name})
    def test_nested_fixture(self):
        p=plan();p["cases"][1]["server_dir"]=p["cases"][0]["server_dir"]+"/nested"
        with self.assertRaises(ValueError):preflight(p,pathlib.Path("/tmp"),lambda _: {})
    def test_incomplete_cohort(self):
        c=cohort([],plan())
        self.assertFalse(c["complete_comparison"]);self.assertIsNone(c["by_members"]["1"]["cost_across_run_means"])
    def test_existing_world_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);(p/"server.properties").write_text("level-seed=42\nlevel-name=world\n");(p/"world").mkdir()
            with self.assertRaisesRegex(ValueError,"existing world"):fingerprint(p)
    def test_duplicate_properties(self):
        with tempfile.TemporaryDirectory() as d:
            f=pathlib.Path(d)/"server.properties";f.write_text("level-seed=42\nlevel-seed=43\n")
            with self.assertRaises(ValueError):properties(f)
class LongitudinalTest(unittest.TestCase):
    def test_stationary_proxy_and_inventory(self):
        a=frame(100);b=frame(200);c=frame(300)
        c["actors"][0]["pos"]=[3,2,4]
        c["actors"][0]["plain_stock"]["minecraft:apple"]=3
        r=sample_metrics([a,b,c])
        self.assertEqual(r["members"]["aa"]["longest_unchanged_endpoint_span_ticks"],100)
        self.assertEqual(r["members"]["aa"]["sampled_path_lower_bound_blocks"],5)
        self.assertEqual(r["personal_plain_stock_delta"],{"minecraft:apple":1})
    def test_unknown_warehouse_not_zero(self):
        a=frame();b=frame(200,known=False)
        r=sample_metrics([a,b])
        self.assertEqual(r["stable_warehouse_count"],0)
        self.assertEqual(r["stable_warehouse_plain_stock_delta"],{})
    def test_new_warehouse_not_initial_zero(self):
        a=frame();a["groups"][0]["warehouses"]=[]
        r=sample_metrics([a,frame(200)])
        self.assertEqual(r["newly_registered_warehouses"],1)
        self.assertEqual(r["stable_warehouse_count"],0)
    def fixture(self,path,missing_cost=False,skip_tick=False):
        ticks=[100,300] if skip_tick else [100,200,300]
        lines=[register("aa",10000)]
        for t in ticks:
            lines += [line(frame(t))]
            if not(missing_cost and t==200):lines += [cost(t)]
            lines += [perf(t,1)]
        (path/"measurement.log").write_text("\n".join(lines))
        (path/"manifest.json").write_text(json.dumps({"actors":1,"profile":"full","planned_ticks":200,"sample_interval_ticks":100,"version":VERSION}))
        (path/"summary.json").write_text(json.dumps({"reason":"tick_budget_observed","exit_code":0,"startup_observed":True}))
    def test_reconstruct(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);self.fixture(p)
            r=analyze_run(p)
            self.assertTrue(r["qualified_for_comparison"])
            self.assertEqual(r["cost"]["snapshot_ms"]["n"],2)
            self.assertIsNone(r["autonomy_pass"])
            good={"analysis":r,"exit_code":0}
            rows=[]
            for n in (1,4,16):
                for k in (1,2):
                    rr=copy.deepcopy(r);rr["manifest"]["actors"]=n
                    rows.append({"analysis":rr,"exit_code":0,"case":{"actors":n,"repeat":k}})
            c=cohort(rows,plan())
            self.assertTrue(c["complete_comparison"])
    def test_missing_cost(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);self.fixture(p,missing_cost=True)
            self.assertFalse(analyze_run(p)["qualified_for_comparison"])
    def test_missing_perf_tick(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);self.fixture(p,skip_tick=True)
            self.assertFalse(analyze_run(p)["qualified_for_comparison"])
