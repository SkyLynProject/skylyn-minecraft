from __future__ import annotations
import datetime as dt
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest

from stream_json import RecordingStream
import attribution as a
from rg_evidence import seal, sha

def record(events):
    return json.dumps({"recording": {"events": events}}, ensure_ascii=False).encode()

def f(cls, name, line=42, bci=1, desc="()V"):
    return {"method":{"type":{"name":cls},"name":name,"descriptor":desc},
            "lineNumber":line,"bytecodeIndex":bci,"type":"JIT compiled"}

def event(i, local, choose_line=3518, kind="jdk.ExecutionSample", thread="Server thread",
          truncated=False, include=True):
    frames = local + [f(a.old.SETTLEMENT,"choose",choose_line,19), f(a.old.SETTLEMENT,"tick"),
                      f(a.old.MOD,"tick"), f("net.minecraft.Server","run")]
    return {"type":kind,"values":{"startTime":(dt.datetime(2026,1,1,tzinfo=dt.timezone.utc)+dt.timedelta(milliseconds=i*20)).isoformat(),
        "sampledThread":{"javaName":thread,"javaThreadId":150},
        "stackTrace":{"frames":frames,"truncated":truncated} if include else None}}

def frontier():
    return [f("java.util.HashMap","getNode"),f(a.MAP_CLASS,"unknown"),f(a.MAP_CLASS,"frontiers")]

def exp():
    return [f(a.MAP_CLASS,"stands"),f(a.old.SETTLEMENT,"expeditionOffers")]

def sample_events():
    return [event(i,frontier(),3518) for i in range(120)] + [event(i,exp(),3469) for i in range(120,240)] + [
        event(240,frontier(),3518,kind="jdk.NativeMethodSample"),
        event(241,frontier(),3518,thread="other"),
        event(242,[],include=False)]

def old_result(obj):
    return seal({**a.old.analyze(obj),"raw_jfr_sha256":a.JFR_ID["sha256"],"jfr_json_sha256":a.JSON_ID["sha256"]})

def report(events):
    obj=a.unpack(a.compact(events))
    lines=[""]*3600
    lines[3517]="map.frontiers(...);"
    return a.report(obj,old_result({"recording":{"events":events}}),{"commit":"test"},"test",{a.HOST:lines})

class StreamTests(unittest.TestCase):
    def test_multibyte_and_chunk_boundaries(self):
        rows=[{"type":"x","values":{"name":"甲𐐷\u00e9","str":"x } ], \\"}},{"type":"y"}]
        b=b"\xef\xbb\xbf"+record(rows)+b"\r\n"
        p=RecordingStream(io.BytesIO(b),chunk=1,cap=2048)
        self.assertEqual(list(p),rows)
        self.assertEqual(p.identity(),{"bytes":len(b),"sha256":hashlib.sha256(b).hexdigest(),"events":2})
    def test_empty(self):
        p=RecordingStream(io.BytesIO(record([])),chunk=4)
        self.assertEqual(list(p),[])
        self.assertEqual(p.identity()["events"],0)
    def test_trailing_data(self):
        with self.assertRaisesRegex(ValueError,"trailing"):
            list(RecordingStream(io.BytesIO(record([])+b"X"),chunk=7))
    def test_trailing_comma(self):
        with self.assertRaises(ValueError):
            list(RecordingStream(io.BytesIO(b'{"recording":{"events":[{},]}}'),chunk=5))
    def test_truncation(self):
        with self.assertRaises(ValueError):
            list(RecordingStream(io.BytesIO(record([{"hello":"world"}])[:-4]),chunk=3))
    def test_event_cap(self):
        with self.assertRaisesRegex(ValueError,"cap"):
            list(RecordingStream(io.BytesIO(record([{"value":"a"*1000}])),chunk=16,cap=128))
    def test_wrong_envelope(self):
        with self.assertRaises(ValueError):
            list(RecordingStream(io.BytesIO(b'{"events":[]}'),chunk=2))
    def test_nonfinite(self):
        with self.assertRaisesRegex(ValueError,"non-finite"):
            list(RecordingStream(io.BytesIO(b'{"recording":{"events":[{"x":NaN}]}}'),chunk=5))
    def test_identity_before_completion(self):
        with self.assertRaises(ValueError):
            RecordingStream(io.BytesIO(record([]))).identity()

class AttributionTests(unittest.TestCase):
    def test_projection_exact_original_replay(self):
        e=sample_events()
        proj=a.compact(e)
        self.assertEqual(old_result(a.unpack(proj))["seal_sha256"],old_result({"recording":{"events":e}})["seal_sha256"])
        self.assertLess(len(proj["frames"]),20)
        self.assertEqual(len(proj["events"]),len(e))
    def test_wrong_provenance(self):
        p=a.compact(sample_events())
        p["original_jfr"]={}
        with self.assertRaisesRegex(ValueError,"identity"):
            a.unpack(p)
    def test_wrong_frame_index(self):
        p=a.compact(sample_events())
        p["events"][0][-1][0]=-1
        with self.assertRaisesRegex(ValueError,"index"):
            a.unpack(p)
    def test_report_seal_stable_after_compact_replay(self):
        events=sample_events()
        p=a.compact(events)
        with tempfile.TemporaryDirectory() as d:
            path=Path(d)/"project.gz"
            a.write_projection(path,p)
            lines=[""]*3600; lines[3517]="map.frontiers(...);"
            expected=old_result({"recording":{"events":events}})
            first=a.report(a.unpack(p),expected,{"commit":"test"},sha(path),{a.HOST:lines})
            second=a.report(a.unpack(a.read_projection(path)),expected,{"commit":"test"},sha(path),{a.HOST:lines})
            self.assertEqual(first["seal_sha256"],second["seal_sha256"])
    def test_gzip_roundtrip(self):
        p=a.compact(sample_events())
        with tempfile.TemporaryDirectory() as d:
            file=Path(d)/"projection.gz"
            a.write_projection(file,p)
            self.assertEqual(a.read_projection(file),p)
            with self.assertRaises(FileExistsError):
                a.write_projection(file,p)
    def test_old_and_new_axes_conserved(self):
        r=report(sample_events())
        self.assertEqual(r["choose_n"],240)
        self.assertEqual(r["unclassified_n"],120)
        self.assertEqual(r["unclassified_regions"],{"FRONTIER_QUERY":120})
        self.assertEqual(r["old_families"],{"UNCLASSIFIED_CHOOSE":120,"DISTRICT_AND_EXPEDITION_OFFERS":120})
        self.assertEqual(sum(x["n"] for x in r["exact_callsites"]),240)
        self.assertEqual(r["original_p1_decision_unchanged"]["status"],"MIXED_PROFILE_NO_SINGLE_LEAD")
        self.assertIsNone(r["optimization_target"])
        self.assertFalse(r["production_change_authorized"])
    def test_inclusive_not_exclusive(self):
        r=report(sample_events())
        lenses=r["exact_method_lenses_overlapping"]
        self.assertEqual(lenses[a.FRONTIER]["inclusive_n"],120)
        self.assertEqual(lenses[a.MAP_CLASS+".unknown"]["inclusive_n"],120)
        self.assertEqual(lenses[a.MAP_CLASS+".unknown"]["direct_n"],0)
        self.assertEqual(lenses[a.FRONTIER]["unclassified_direct_n"],120)
        self.assertEqual(r["frontier_source_path"]["source_anchored_count"],120)
    def test_frontier_nested_in_exp(self):
        es=[event(i,frontier()+[f(a.old.SETTLEMENT,"expeditionOffers")],3469) for i in range(240)]
        r=report(es)
        lens=r["exact_method_lenses_overlapping"][a.FRONTIER]
        self.assertEqual(lens["inclusive_n"],240)
        self.assertEqual(lens["direct_n"],0)
        self.assertEqual(r["frontier_source_path"]["status"],"NOT_OBSERVED")
    def test_callsite_conflict(self):
        es=[event(i,frontier(),3518 if i<239 else 3523) for i in range(240)]
        r=report(es)
        self.assertEqual(r["frontier_source_path"]["direct_conflicting_line_count"],1)
        self.assertEqual(r["frontier_source_path"]["status"],"CALLSITE_CONFLICT_OR_UNRESOLVED")
    def test_missing_line_not_filled(self):
        es=[event(i,frontier(),None) for i in range(240)]
        r=report(es)
        self.assertEqual(r["source_line_missing_n"],240)
        self.assertEqual(r["frontier_source_path"]["source_anchored_count"],0)
        self.assertEqual(r["frontier_source_path"]["status"],"CALLSITE_CONFLICT_OR_UNRESOLVED")
    def test_exact_old_seal_mandatory(self):
        obj=a.unpack(a.compact(sample_events()))
        with self.assertRaisesRegex(ValueError,"reproduction"):
            a.report(obj,{"seal_sha256":"bad"},{"commit":"test"},"x",{})
    def test_nearly_similar_method_not_match(self):
        e=event(1,[f(a.MAP_CLASS+"Shim","frontiers")])
        r=a.extract_row(e)
        self.assertNotIn(a.FRONTIER,r["lenses"])
    def test_no_lookahead_from_other_threads(self):
        e=event(1,frontier(),thread="worker")
        self.assertIsNone(a.extract_row(e))
    def test_baseline_missing_rows_fail_closed(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"vectors.tsv"
            p.write_text("FRONTIER_BASELINE_COMPLETE\t12\n")
            with self.assertRaisesRegex(ValueError,"coverage"):
                a.parse_baseline(p)
    def test_baseline_unrecognized_row(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"vectors.tsv"
            p.write_text("oops\n")
            with self.assertRaisesRegex(ValueError,"unexpected"):
                a.parse_baseline(p)
    def test_no_overlapping_regions(self):
        covered=[]
        for lo,hi,_ in a.REGIONS:
            covered.extend(range(lo,hi+1))
        self.assertEqual(covered,list(range(3280,3578)))
    def test_truncated_direct_not_source_witness(self):
        es=[event(i,frontier(),3518 if i==0 else None,truncated=i==0) for i in range(240)]
        r=report(es)
        self.assertEqual(r["frontier_source_path"]["source_anchored_count"],0)
        self.assertEqual(r["frontier_source_path"]["status"],"CALLSITE_CONFLICT_OR_UNRESOLVED")
    def test_duplicate_method_frame_not_double_count(self):
        es=[event(i,frontier()+[f(a.MAP_CLASS,"frontiers")]) for i in range(240)]
        self.assertEqual(report(es)["exact_method_lenses_overlapping"][a.FRONTIER]["inclusive_n"],240)
    def test_native_and_outside_not_in_choose(self):
        r=report(sample_events())
        self.assertEqual(r["choose_n"],240)
        self.assertEqual(r["original_p1_decision_unchanged"]["half_sizes"],[120,120])

if __name__ == "__main__":
    unittest.main()
