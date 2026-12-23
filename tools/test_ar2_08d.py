import unittest
from minimal_suite import setup_commands,summarize
class SurvivalFixtureTest(unittest.TestCase):
    def test_cx5_natural_canopy(self):
        commands=setup_commands("cx5")
        self.assertTrue(any("oak_log" in x for x in commands))
        self.assertTrue(any("oak_leaves[persistent=false" in x for x in commands))
        self.assertFalse(any("persistent=true" in x for x in commands))
        self.assertFalse(any("give " in x for x in commands))
    def test_incomplete_fixture_never_passes(self):
        token="SKYLYN_FIXTURE_test"
        lines=["[Server] "+token+" SETUP_OK",
          "SKYLYN_WORK tick=100 actor=aa task=none mission=none event=CX5_INITIALIZED pos=0,0,0",
          "SKYLYN_WORK tick=150 actor=aa task=none mission=none event=CX5_FINAL_OBSERVATION pos=0,0,0 block=minecraft:crafting_table held=0 registered=true",
          "[Server] "+token+" TABLE_PRESENT"]
        r=summarize("cx5",lines,token,"terminal",0)
        self.assertNotEqual(r["status"],"OBSERVED_MATCH_REVIEW_REQUIRED")
        self.assertEqual(r["c2"],"UNTESTED")
