import pathlib,tempfile,unittest
from unittest.mock import patch
from build_gate import wrapper_cache,build_command,HOST,WRAPPER_SHA256
from minimal_suite import setup_commands,summarize
from portfolio_evidence import analyze
class AR208aTest(unittest.TestCase):
    def test_wrapper_pinned(self):
        import hashlib
        self.assertEqual(hashlib.sha256((HOST/"gradle/wrapper/gradle-wrapper.jar").read_bytes()).hexdigest(),WRAPPER_SHA256)
        self.assertIn("https", (HOST/"gradle/wrapper/gradle-wrapper.properties").read_text())
        with tempfile.TemporaryDirectory() as d, patch.dict("os.environ",{"GRADLE_USER_HOME":d}):
            self.assertTrue(wrapper_cache(d).is_relative_to(pathlib.Path(d)))
            with self.assertRaisesRegex(ValueError,"not cached"):build_command("wrapper",True)
    def test_fixture_setup(self):
        self.assertNotIn("give", "\n".join(setup_commands("cx5")))
        self.assertTrue(any("oak_log" in x for x in setup_commands("cx5")))
        self.assertFalse(any("oak_log" in x for x in setup_commands("cx0")))
        self.assertTrue(any("chest" in x for x in setup_commands("cx4")))
    def test_missing_independent_observation(self):
        token="SKYLYN_FIXTURE_test"
        s=summarize("cx0",[],token,"startup_timeout",1)
        self.assertEqual(s["status"],"BLOCKED")
        self.assertEqual(s["c2"],"UNTESTED")
        init="SKYLYN_WORK tick=100 actor=aaaaaaaa task=none mission=none event=CX0_INITIALIZED pos=0,0,0"
        setup="[Server] "+token+" SETUP_OK"
        self.assertEqual(summarize("cx0",[setup,init],token,"wall_timeout",0)["status"],"INCOMPLETE")
        self.assertEqual(summarize("cx0",[setup,init,"[Server] "+token+" TABLE_ABSENT"],token,"wall_timeout",0)["status"],"INCOMPLETE")
        timeout=init.replace("INITIALIZED","TIMEOUT").replace("tick=100","tick=1300")
        self.assertEqual(summarize("cx0",[setup,init,timeout],token,"CX0_TIMEOUT",0)["status"],"FAIL")
    def test_causal_scope(self):
        def event(e,details):
            return "SKYLYN_WORK tick=100 actor=a task=l mission=m event="+e+" pos=0,0,0 "+details
        p=event("PORTFOLIO_PUBLISHED","group=g previous=0 revision=1 removed=EQUIP:pick added=none")
        a=event("EXECUTION_INVALIDATED","group=g revision=1 mission_ref=m goal=EQUIP:pick cause=PORTFOLIO_REMOVED")
        b=event("EXECUTION_INVALIDATED","group=g revision=1 mission_ref=m goal=FACILITY:table cause=TASK_ACCEPTED")
        r=analyze([p,a,b]);self.assertEqual(len(r["same_revision_removal_links"]),1)
        self.assertEqual(len(r["unlinked_invalidations"]),1)
        self.assertFalse(r["errors"])
        self.assertTrue(analyze([p,p])["errors"])
