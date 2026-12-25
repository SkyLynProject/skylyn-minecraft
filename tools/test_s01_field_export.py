import json,pathlib,tempfile,unittest,zipfile
from s01_field_export import export_suite,run_identity
from playability_evidence import classify
class FieldExportTest(unittest.TestCase):
    def test_recorded_build_identity(self):
        receipt={"jar_sha256":"a","version":"v","rebuilt":True}
        run={"version":"v","mods":[{"skylyn":True,"sha256":"b"}]}
        self.assertEqual(run_identity(receipt,run)["status"],"MISMATCH")
        run["mods"][0]["sha256"]="a"
        self.assertEqual(run_identity(receipt,run)["status"],"MATCHED_RECORDED_HASH")
        self.assertEqual(run_identity(receipt,{})["status"],"UNVERIFIED")
    def test_partial_export(self):
        with tempfile.TemporaryDirectory() as temp:
            root=pathlib.Path(temp);(root/"suite-plan.json").write_text("{}")
            run=root/"runs/n16-r1/r";run.mkdir(parents=True)
            (run/"server.log").write_text('SKYLYN_STATE {"schema":1}\nSKYLYN_EFFECT {"schema":1}\n')
            (run/"measurement.log").write_text("duplicate")
            (run/"world").mkdir();(run/"world/level.dat").write_bytes(b"world")
            out=export_suite(root,root/"evidence.zip")
            with zipfile.ZipFile(out) as z:
                self.assertIsNone(z.testzip())
                self.assertIn("runs/n16-r1/r/effects.jsonl",z.namelist())
                self.assertIn("SHA256SUMS.txt",z.namelist())
                self.assertFalse(any("world/" in n or n.endswith(".zip") or n.endswith("measurement.log") for n in z.namelist()))
                self.assertEqual(json.loads(z.read("FIELD_MANIFEST.json"))["runs"][0]["status"],"INCOMPLETE")
    def test_food_effect_not_just_success_label(self):
        row={"kind":"EAT","outcome":"NUTRITION_OBSERVED","item":"minecraft:bread","reported_ok":True,
             "before":{"stock":{"minecraft:bread":1},"hunger":2},"after":{"stock":{},"hunger":7}}
        self.assertIn("nutrition",classify(row))
        row["after"]["hunger"]=2
        self.assertNotIn("nutrition",classify(row))
        row["after"]["hunger"]=7;row["after"]["stock"]={"minecraft:bread":1}
        self.assertNotIn("nutrition",classify(row))
if __name__=="__main__":unittest.main()
