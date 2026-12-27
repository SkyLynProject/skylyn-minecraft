"""Offline positive/negative regression-control contracts; no server or Git changes."""
import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import rg_policy as P
import rg_evidence as E
import regression_guard as G
import food_c1_startup_audit as C1
import food_c3_continuation_audit as C3
import food_c2_establishment_audit as C2
from test_food_c1_startup_audit import diagnostic_fixture
from test_food_c3_continuation_audit import base, trip

H="a"*64
COMMIT="b"*40

def metrics(x=10):
    return {k:x for k in P.RULES}

def row_for_cohort(n):
    return {"status":"HARD_READY","slot":n,"run_id":f"run-{n}",
            "plan_sha256":H,"oracle":H,"context":{"host":"x"},"scenario":"canonical",
            "identity":{"commit":COMMIT,"tree":COMMIT,"inputs":{"sha256":H},"environment":{"seed":1}},
            "artifacts":{"measurement.log":{"sha256":str(n)*64}},
            "jar_payload_sha256":H,"fixtures":[{"actors":1,"status":"FOOD_CHAIN_OBSERVED"},
                                               {"actors":4,"status":"FOOD_CHAIN_OBSERVED"}] if n==1 else []}

def cohort():
    return [row_for_cohort(n) for n in (1,2,3)],{"oracle":H,"context":{"host":"x"},
      "lock":{"source":{"commit":COMMIT,"tree":COMMIT},"inputs":{"sha256":H}}}

class PolicyTests(unittest.TestCase):
    def test_inside_not_pass(self):
        r=P.compare(metrics(),[metrics(8),metrics(10),metrics(12)])
        self.assertEqual("SCREEN_WITHIN_ENVELOPE",r["status"])
        self.assertIsNone(r["non_regression_pass"])
    def test_lower_signal(self):
        v=metrics();v["stone_gain_lower"]=2
        self.assertIn("stone_gain_lower",P.compare(v,[metrics()]*3)["signals"])
    def test_upper_signal(self):
        v=metrics();v["mod_mean_ms"]=20
        self.assertIn("mod_mean_ms",P.compare(v,[metrics()]*3)["signals"])
    def test_unknown_not_zero(self):
        v=metrics();v["stone_gain_lower"]=None
        self.assertEqual("UNKNOWN",P.compare(v,[metrics()]*3)["metrics"]["stone_gain_lower"]["status"])
    def test_unexercised_zero(self):
        v=metrics();v["stone_gain_lower"]=0
        self.assertEqual("BASELINE_NOT_EXERCISED",P.compare(v,[v]*3)["metrics"]["stone_gain_lower"]["status"])
    def test_positive_to_zero(self):
        v=metrics(1);w=v|{"stone_gain_lower":0}
        self.assertEqual("ZERO_AFTER_POSITIVE_BASELINE",P.compare(w,[v]*3)["metrics"]["stone_gain_lower"]["status"])
    def test_bad_number(self):
        for x in (float("nan"),float("inf"),True,-1):
            with self.assertRaises(ValueError):
                P.compare(metrics(x),[metrics()]*3)
    def test_requires_three(self):
        with self.assertRaises(ValueError):
            P.compare(metrics(),[metrics()]*2)
    def test_impact_conservative(self):
        r=P.impact(["core/src/main/Foo.java","unknown.xyz","tools/s01_field_review.py"])
        self.assertEqual(set(P.DOMAINS),set(r["domains"]))
        self.assertTrue(r["unknown_change"]); self.assertTrue(r["verifier_change"])
        self.assertIn("FOOD_P0_N4",r["required"])
    def test_docs_do_not_remove_goldens(self):
        self.assertIn("S01_24K",P.impact(["README.md"])["required"])

class IntegrityTests(unittest.TestCase):
    def test_seal_tamper(self):
        a=E.seal({"metric":3}); E.check_seal(a);a["metric"]=9
        with self.assertRaises(ValueError):E.check_seal(a)
    def test_no_overwrite(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"a.json";E.write_new(f,{"a":1})
            with self.assertRaises(FileExistsError):E.write_new(f,{"a":2})
            self.assertEqual(E.read(f),{"a":1})
    def test_hash_tamper(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"log";f.write_text("abcd");m=E.files_manifest({"log":f});E.verify_artifacts(m)
            f.write_text("abce")
            with self.assertRaises(ValueError):E.verify_artifacts(m)
    def test_jar_payload_normalized(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=(Path(d)/x for x in ("a.jar","b.jar"))
            for p,y in ((a,2020),(b,2021)):
                with zipfile.ZipFile(p,"w") as z:z.writestr(zipfile.ZipInfo("a.class",(y,1,1,0,0,0)),b"same")
            self.assertNotEqual(E.sha(a),E.sha(b));self.assertEqual(G.jar_payload(a),G.jar_payload(b))
            with zipfile.ZipFile(b,"w") as z:z.writestr("a.class",b"other")
            self.assertNotEqual(G.jar_payload(a),G.jar_payload(b))
    def test_jar_duplicate(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"a.jar"
            import warnings
            with warnings.catch_warnings():
                warnings.simplefilter("ignore")
                with zipfile.ZipFile(p,"w") as z:z.writestr("x",b"a");z.writestr("x",b"b")
            with self.assertRaises(ValueError):G.jar_payload(p)
    def test_valid_cohort(self):
        rows,p=cohort();self.assertEqual(rows[0],G.check_cohort(rows,p,H))
    def test_cohort_wrong_context(self):
        rows,p=cohort();rows[1]["context"]={"host":"other"}
        with self.assertRaises(ValueError):G.check_cohort(rows,p,H)
    def test_cohort_dup_raw(self):
        rows,p=cohort();rows[1]["artifacts"]=copy.deepcopy(rows[0]["artifacts"])
        with self.assertRaises(ValueError):G.check_cohort(rows,p,H)
    def test_cohort_missing_golden(self):
        rows,p=cohort();rows[0]["fixtures"].pop()
        with self.assertRaises(ValueError):G.check_cohort(rows,p,H)
    def test_cohort_wrong_payload(self):
        rows,p=cohort();rows[2]["jar_payload_sha256"]="c"*64
        with self.assertRaises(ValueError):G.check_cohort(rows,p,H)
    def test_cohort_wrong_commit(self):
        rows,p=cohort();rows[2]["identity"]["commit"]="c"*40
        with self.assertRaises(ValueError):G.check_cohort(rows,p,H)
    def test_prior_missing_blocks(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(FileNotFoundError):G.get_prior({"output":d},2,H)
    def test_environment_conflicting_property(self):
        with patch.dict("os.environ",{"JAVA_TOOL_OPTIONS":"-Dskylyn.research.food_startup=false"},clear=True):
            with self.assertRaises(ValueError):G.env_for_run()

class MeasurementTests(unittest.TestCase):
    def test_c1_24k_explicit(self):
        run,c,mods=diagnostic_fixture()
        # Extend the exact 100t synthetic observation cadence without altering the census.
        for t in range(6300,24201,100):
            row={"server_tick":t,"actors":[{"id":a,"world_tick":t,"alive":True,"lease_live":True} for a in run["ids"]]}
            run["lines"] += ["SKYLYN_STATE "+json.dumps(row),f"PERF {t}"]
            run["perf_boundaries"][t]=len(run["lines"])
        c.update(state_samples=241,perf_samples=241)
        c["measurement"].update(server_end=24200,world_end_expected=24200,final_perf_line=len(run["lines"]))
        with patch.dict("sys.modules",mods):
            self.assertEqual(C1.audit(run,c,expected_ticks=24000)["status"],"MEASURED")
            with self.assertRaises(ValueError):C1.audit(run,c)
    def test_window_excludes_prebaseline_and_tail(self):
        lines=base(trip());raw=("\n".join(lines)+"\n").encode()
        f={"candidate":{"sha256":hashlib.sha256(raw).hexdigest(),"evidence_error_count":0,
                        "evidence_errors":[],"death_free":True,
                        "measurement":{"baseline_line":3,"final_perf_line":len(lines)-2}}}
        self.assertFalse(C3.audit(raw,f,measurement_only=True)["G1"])
        self.assertFalse(C2.audit(raw,f,measurement_only=True)["G1"])
        self.assertTrue(C3.audit(raw,f)["G1"])
    def test_window_requires_sha(self):
        raw=b"anything\n"
        with self.assertRaises(ValueError):C3.audit(raw,{"candidate":{"sha256":"x"}},measurement_only=True)
    @staticmethod
    def effect(kind, before, after, tick):
        shared={"site":[1,62,2],"pos":[1,63,2],"log":False,"mineral":False}
        r={"schema":1,"actor":"a","group":"g","task":kind,"kind":kind,"item":"minecraft:wheat_seeds","reported_ok":True,
           "outcome":"SOIL_TILLED" if kind=="TILL" else "CROP_PLANTED",
           "before":shared|{"server_tick":tick,"world_tick":tick,"stock":{"minecraft:wheat_seeds":1}}|before,
           "after":shared|{"server_tick":tick,"world_tick":tick,"stock":{"minecraft:wheat_seeds":0}}|after}
        return "SKYLYN_EFFECT "+json.dumps(r)
    @staticmethod
    def farm_fixture():
        till=MeasurementTests.effect("TILL",{"block":"minecraft:air","soil":"minecraft:dirt"},{"block":"minecraft:air","soil":"minecraft:farmland"},120)
        plant=MeasurementTests.effect("PLANT",{"block":"minecraft:air","soil":"minecraft:farmland"},{"block":"minecraft:wheat","soil":"minecraft:farmland"},130)
        return {"ids":{"a"},"group":"g","lines":["base",till,plant,"end"]},{"measurement":{"baseline_line":1,"final_perf_line":4,"server_start":100,"server_end":200,"world_start":100}}
    def test_native_pair(self):
        r,f=self.farm_fixture()
        self.assertEqual([[1,62,2]],E.strict_farm(r,f)["till_plant_sites"])
    def test_native_requires_soil_and_seed(self):
        r,f=self.farm_fixture();r["lines"][2]=r["lines"][2].replace('"minecraft:wheat_seeds": 0','"minecraft:wheat_seeds": 1')
        self.assertEqual([],E.strict_farm(r,f)["till_plant_sites"])
    def test_native_reversed_order(self):
        r,f=self.farm_fixture();r["lines"][1],r["lines"][2]=r["lines"][2],r["lines"][1]
        self.assertEqual([],E.strict_farm(r,f)["till_plant_sites"])
    def test_native_outside_window(self):
        r,f=self.farm_fixture();f["measurement"]["baseline_line"]=2
        self.assertEqual([],E.strict_farm(r,f)["till_plant_sites"])
    def test_stall_leads_not_justification(self):
        states=[{"server_tick":i*100,"actors":[{"id":str(a),"worker_generation":"a",
                            "work_time":{"NO_LOCAL_OFFER":i*100}} for a in range(16)]} for i in range(7)]
        r=E.stall_leads(states);self.assertEqual(1,r["count"]);self.assertIsNone(r["unjustified_gate2_windows"])
    def test_active_not_effective(self):
        states=[{"server_tick":i*100,"actors":[{"id":str(a),"worker_generation":"a",
                            "work_time":{"ACTIVE_TASK":i*100}} for a in range(16)]} for i in range(7)]
        self.assertEqual(0,E.stall_leads(states)["count"])

if __name__=="__main__":
    unittest.main()
