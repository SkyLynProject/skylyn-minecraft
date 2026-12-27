import copy
import datetime as dt
import io
import json
from pathlib import Path
import tempfile
import unittest
import zipfile
import hashlib

from history import parse_log, aggregate, rho, rank, checked_bytes, LOCK, ANCHOR_SEAL, B1
from jfr_audit import classify_stack, analyze, rank_lead, SETTLEMENT, MOD
from profile import read_history, B1_INPUTS, FLAGS, TICKS, FILES
from rg_evidence import seal,write_new

ACTOR="aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
GROUP="group"
def state(t,offset=7):
    return {"schema":1,"server_tick":t,"actors":[{"id":ACTOR,"group":GROUP,"world_tick":t+offset,"alive":True,"lease_live":True,
        "profile":"full","task":"none","hunger":4}],"groups":[{"id":GROUP,"warehouses":[]}]}
def log_fixture():
    raw=[];states=[]
    for t in (200,300,400):
        if t>200:raw.append(f"SKYLYN_WORK tick={t+7} actor={ACTOR} task=none mission=none event=FARM_C2_HINT_PROBE pos=0, 64, 0 xx")
        s=state(t);states.append(s)
        raw += ["SKYLYN_STATE "+json.dumps(s),
            f"SKYLYN_COST tick={t} progress_avg_ms=0.1 observation_avg_ms=0.2 decision_avg_ms=1.2 snapshot_ms=2.0",
            f"SKYLYN_PERF tick={t} actors=1 mod_avg_ms=2.0 mod_max_ms=4.0 move_avg_ms=0.2 production_avg_ms=0.01 settlement_avg_ms=1.6 queue=0 catalog=ready interval_ms=3.0"]
    raw.append(f"SKYLYN_WORK tick=407 actor={ACTOR} task=none mission=none event=FARM_C2_HINT_PROBE pos=0, 64, 0 late")
    return ("\n".join(raw)+"\n").encode(),states
def parse(data,states):
    return parse_log(io.BytesIO(data),200,400,{ACTOR},GROUP,7,states)
def frame(t,n):return {"method":{"type":{"name":t.replace(".","/")},"name":n}}
def stack(method,reporting=False):
    return ([frame("org.apache.logging.log4j.Logger","info"),frame(SETTLEMENT,"report")] if reporting else [frame("java.util.HashMap","get")])+[
        frame(SETTLEMENT,method),frame(SETTLEMENT,"choose"),frame(SETTLEMENT,"tick"),frame(MOD,"tick"),frame("minecraft.Server","run")]
def event(i,method="farmOffers",kind="jdk.ExecutionSample",thread="Server thread",reporting=False):
    return {"type":kind,"values":{"startTime":(dt.datetime(2026,1,1,tzinfo=dt.timezone.utc)+dt.timedelta(milliseconds=i*20)).isoformat(),
        "sampledThread":{"javaName":thread,"javaThreadId":11},"stackTrace":{"truncated":False,"frames":stack(method,reporting)}}}
def obj(events):return {"recording":{"events":events}}

class HistoryTest(unittest.TestCase):
    def test_raw_and_post_boundary(self):
        b,s=log_fixture();rows,d=parse(b,s)
        self.assertEqual(d["sha256"],hashlib.sha256(b).hexdigest())
        self.assertEqual(len(rows),3)
        self.assertIsNone(rows[0]["events"])
        self.assertEqual(aggregate(rows[1:])["events"]["FARM_C2_HINT_PROBE"],2)
        self.assertAlmostEqual(rows[1]["other_mod_ms"],.19)
        self.assertAlmostEqual(rows[1]["other_settlement_ms"],.1)
    def test_sample_missing(self):
        b,s=log_fixture();b=b"\n".join(l for l in b.splitlines() if b"SKYLYN_COST tick=300" not in l)
        with self.assertRaisesRegex(ValueError,"coverage"):parse(b,s)
    def test_duplicate_cost(self):
        b,s=log_fixture();line=next(l for l in b.splitlines() if b"SKYLYN_COST tick=300" in l)
        with self.assertRaisesRegex(ValueError,"cadence"):parse(b+line+b"\n",s)
    def test_bad_state_archive(self):
        b,s=log_fixture();s[1]["actors"][0]["hunger"]=0
        with self.assertRaisesRegex(ValueError,"artifact"):parse(b,s)
    def test_clock_mismatch(self):
        b,s=log_fixture()
        with self.assertRaisesRegex(ValueError,"roster/clock"):parse_log(io.BytesIO(b),200,400,{ACTOR},GROUP,1,s)
    def test_nested_cost_mismatch(self):
        b,s=log_fixture()
        with self.assertRaisesRegex(ValueError,"nested timer"):parse(b.replace(b"decision_avg_ms=1.2",b"decision_avg_ms=99"),s)
    def test_rank_constant_is_unknown(self):
        self.assertIsNone(rho([1,1,1],[1,2,3]))
        self.assertEqual(rank([4,4,1]),[2.5,2.5,1])
        self.assertAlmostEqual(rho([1,2,3],[3,2,1]),-1)
    def test_archive_artifact_bound(self):
        b=b"hello"
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"a.zip"
            with zipfile.ZipFile(p,"w") as z:z.writestr("server.log",b)
            with zipfile.ZipFile(p) as z:
                self.assertEqual(checked_bytes(z,"server.log",{"bytes":5,"sha256":hashlib.sha256(b).hexdigest()}),b)
                with self.assertRaisesRegex(ValueError,"identity"):checked_bytes(z,"server.log",{"bytes":6,"sha256":"x"})

class ProfileTest(unittest.TestCase):
    def test_outer_family_and_reporting_crosscut(self):
        r=classify_stack(stack("farmOffers",True))
        self.assertEqual(r["family"],"FARM_OFFER_GENERATION")
        self.assertTrue(r["reporting_stack"])
    def test_scope_requires_mod_root(self):
        self.assertEqual(classify_stack(stack("farmOffers")[:-2])["scope"],"OUTSIDE_MOD_TICK")
        self.assertEqual(classify_stack([frame(SETTLEMENT,"choose"),frame(MOD,"tick")])["scope"],"OTHER_MOD_TICK")
    def test_qualified_unique_lead(self):
        es=[event(i,"farmOffers" if i%4 else "ruleOffers",reporting=i%2==0) for i in range(240)]
        es += [event(i,"commitBest",kind="jdk.NativeMethodSample") for i in range(50)]
        es += [event(i,"commitBest",thread="cognition") for i in range(100)]
        r=analyze(obj(es));self.assertEqual(r["status"],"PROFILE_LEAD_READY");self.assertEqual(r["decision"]["lead"],"FARM_OFFER_GENERATION")
        self.assertEqual(r["decision"]["choose_samples"],240)
        self.assertEqual(r["choose_reporting_stack_count"],120)
        self.assertEqual(r["native_method_samples_separate"]["CHOOSE"],50)
    def test_low_samples(self):
        self.assertEqual(analyze(obj([event(i) for i in range(100)]))["status"],"INSUFFICIENT_CHOOSE_SAMPLES")
    def test_split_unstable(self):
        es=[event(i,"farmOffers" if i<120 else "ruleOffers") for i in range(240)]
        self.assertEqual(analyze(obj(es))["status"],"MIXED_PROFILE_NO_SINGLE_LEAD")
    def test_unclassified_lead_no_optimization(self):
        r=analyze(obj([event(i,"unknownMethod") for i in range(240)]))
        self.assertEqual(r["status"],"MIXED_PROFILE_NO_SINGLE_LEAD")
        self.assertIsNone(r["decision"]["next_optimization_target"])
    def test_multiple_threads_block(self):
        e=[event(i) for i in range(240)];e[-1]["values"]["sampledThread"]["javaThreadId"]=12
        with self.assertRaisesRegex(ValueError,"multiple"):analyze(obj(e))
    def test_bad_timestamp(self):
        e=[event(0)];e[0]["values"]["startTime"]="2026-01-01T00:00:00"
        with self.assertRaisesRegex(ValueError,"timezone"):analyze(obj(e))
    def test_truncated_missing_stack_visible(self):
        e=[event(i) for i in range(240)]
        for r in e[:30]:r["values"]["stackTrace"]=None
        self.assertEqual(analyze(obj(e))["status"],"PROFILE_COVERAGE_INCOMPLETE")
    def test_truncated_stack_gate(self):
        e=[event(i) for i in range(240)]
        for r in e[:30]:r["values"]["stackTrace"]["truncated"]=True
        self.assertEqual(analyze(obj(e))["status"],"PROFILE_COVERAGE_INCOMPLETE")
    def test_profile_plan_is_not_canonical(self):
        self.assertEqual(TICKS,18000);self.assertEqual(len(FILES),4)
        self.assertIn("filename=profile.jfr",FLAGS[1])
    def test_history_identity(self):
        cases=[{"label":k,"report_seal":s,"source":{"commit":c,"inputs":B1_INPUTS if k=="B1" else {}}}
               for k,(c,s) in LOCK.items()]
        r={"schema":"rg2p-history-v1","anchor_seal":ANCHOR_SEAL,"status":"HISTORY_MEASURED",
           "next_profile_focus":"DECISION_PHASE_PROFILE","release":"HOLD","cases":cases}
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"sealed.json";write_new(p,seal(r));self.assertEqual(read_history(p)["cases"][-1]["source"]["commit"],B1)
            r["cases"][-1]["source"]["commit"]="bad";q=Path(d)/"bad.json";write_new(q,seal(r))
            with self.assertRaisesRegex(ValueError,"identity|source"):read_history(q)

if __name__=="__main__":unittest.main()
