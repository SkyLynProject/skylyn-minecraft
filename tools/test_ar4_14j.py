import unittest, tempfile, pathlib, zipfile
from ar4_14j_observe import observe
from build_gate import verify_jar, REQUIRED_CLASSES, VERSION
class ReleaseTest(unittest.TestCase):
    def test_no_manual_false_pass(self):
        r=observe([])
        self.assertEqual(r["status"],"REVIEW_REQUIRED")
        self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(r["longest_matched_ticks"],0)
    def test_marker_without_population(self):
        r=observe([f"SKYLYN_FIELD_START stage=AR4-14J version={VERSION} requested=16 profile=FULL radius=24 origin=0,0,0 snapshot=true"])
        self.assertEqual(r["status"],"REVIEW_REQUIRED")
        self.assertEqual(r["registered"],0)
        self.assertTrue(any("16 distinct" in x for x in r["review"]))
    def test_obsolete_class_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            with zipfile.ZipFile(root/"mod.jar","w") as z:
                z.writestr("META-INF/neoforge.mods.toml",f'modId="skylyn_minecraft"\nversion="{VERSION}"')
                z.writestr("skylyn/minecraft/host/SkyLynMod.class",b"fixture")
                for c in REQUIRED_CLASSES:z.writestr("skylyn/minecraft/"+c+".class",b"fixture")
                z.writestr("skylyn/minecraft/core/ProjectActionPermit.class",b"fixture")
            with self.assertRaisesRegex(ValueError,"Obsolete"):verify_jar(root)
if __name__=="__main__":unittest.main()
