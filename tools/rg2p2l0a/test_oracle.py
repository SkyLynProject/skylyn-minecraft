from __future__ import annotations
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import oracle as o

H="a"*64
def transcript():
    lines=[]
    for case in o.CASES:
        thrown=case.startswith("exception.")
        count,w,e=(-1,1,0) if case=="exception.within" else (-1,2,1) if thrown else (3,8,4)
        if case.startswith("seed"):count=min(count,(0,1,7,24,48,24,1,32,24,48,24,3)[int(case.split(".step")[1])])
        lines.append("\t".join(map(str,("ROW",case,"THROW" if thrown else "RETURN",count,H,w,e,H))))
    return "\n".join(lines+[f"ORACLE_COMPLETE\t{len(o.CASES)}\t2"])+"\n"

class OracleTests(unittest.TestCase):
    def test_valid(self):
        self.assertEqual(o.parse_rows(transcript())["rows"],388)
    def test_line_endings(self):
        self.assertEqual(o.parse_rows(transcript()),o.parse_rows(transcript().replace("\n","\r\n")))
    def test_missing_row(self):
        with self.assertRaises(ValueError): o.parse_rows("\n".join(transcript().splitlines()[1:]))
    def test_missing_complete(self):
        with self.assertRaises(ValueError): o.parse_rows("\n".join(transcript().splitlines()[:-1]))
    def test_duplicate_complete(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript()+"ORACLE_COMPLETE\t388\t2\n")
    def test_trailing_garbage(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript()+"junk\n")
    def test_malformed_digest(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace(H,"z"*64,1))
    def test_negative_count(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace("RETURN\t3","RETURN\t-1",1))
    def test_cap(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace("RETURN\t3","RETURN\t33",1))
    def test_negative_callback_count(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace("\t8\t4\t","\t-8\t4\t",1))
    def test_throw_must_be_observed(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace("THROW\t-1","RETURN\t0",1))
    def test_throw_callback_count(self):
        with self.assertRaises(ValueError): o.parse_rows(transcript().replace(H+"\t1\t0\t",H+"\t2\t0\t",1))
    def test_comparator(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=Path(d)/"a",Path(d)/"b";a.write_text(transcript());b.write_text(transcript())
            self.assertTrue(o.compare_transcripts(a,b)["equal"])
            b.write_text(transcript().replace(H,"b"*64,1))
            self.assertEqual(o.compare_transcripts(a,b)["mismatch_cases"],[o.CASES[0]])
    def test_cross_predicate_trace_change(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=Path(d)/"a",Path(d)/"b";a.write_text(transcript())
            b.write_text(transcript().replace("\t8\t4\t"+H,"\t8\t4\t"+"c"*64,1))
            self.assertFalse(o.compare_transcripts(a,b)["equal"])
    def test_seal_check(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"seal.json"; v=o.seal({"release":"HOLD"});o.write(p,v)
            self.assertEqual(o.read_sealed(p,v["seal_sha256"]),v)
            with self.assertRaises(ValueError):o.read_sealed(p,"wrong")
    def test_no_overwrite(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"exists";o.write(p,{})
            with self.assertRaises(FileExistsError):o.write(p,{})
    def test_dirty_source(self):
        with patch.object(o,"git",return_value=b"dirty"):
            with self.assertRaisesRegex(ValueError,"dirty"):o.source_lock()
    def test_wrong_tree(self):
        with patch.object(o,"git",side_effect=[b"",b"bad"]):
            with self.assertRaisesRegex(ValueError,"tree"):o.source_lock()
    def test_candidate_production_change_rejected(self):
        with patch.object(o,"git",side_effect=[b"",o.TREE.encode(),o.P1_TREE.encode(),o.BASE.encode(),b"M\0core/ObservedWorldMap.java\0"]):
            with self.assertRaisesRegex(ValueError,"unexpected source changes"):o.source_lock()
    def test_export_rejects_missing_sources(self):
        with tempfile.TemporaryDirectory() as d,patch.object(o,"git",return_value=b"unrelated\0"):
            with self.assertRaisesRegex(ValueError,"required sources"):o.export_sources(Path(d))
    def test_source_export_hashed(self):
        import zipfile
        fake={o.MAP:b"map\n",o.HOST:b"host\n","core/src/test/Smoke.java":b"test\n"}
        def git(*args):
            if args[0]=="ls-tree":return ("\0".join(fake)+"\0").encode()
            return fake[args[1].split(":",1)[1]]
        with tempfile.TemporaryDirectory() as d,patch.object(o,"git",side_effect=git),patch.object(o,"LOCKS",{k:o.digest(fake[k]) for k in (o.MAP,o.HOST)}):
            out=Path(d);result=o.export_sources(out)
            self.assertEqual(result["source_members"],3)
            with zipfile.ZipFile(out/"source-capsule.zip") as z:
                manifest=json.loads(z.read("SOURCE-MANIFEST.json"))
                self.assertEqual(manifest["files"][o.MAP]["sha256"],o.digest(z.read(o.MAP)))
    def test_source_export_drift(self):
        fake={o.MAP:b"map",o.HOST:b"host","core/src/test/Smoke.java":b"test"}
        def git(*args):
            if args[0]=="ls-tree":return ("\0".join(fake)+"\0").encode()
            return fake[args[1].split(":",1)[1]]
        with tempfile.TemporaryDirectory() as d,patch.object(o,"git",side_effect=git):
            with self.assertRaisesRegex(ValueError,"source drift"):o.export_sources(Path(d))
if __name__=="__main__":unittest.main()
