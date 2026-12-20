import pathlib, tempfile, unittest, zipfile
from build_gate import check_versions, verify_jar, VERSION, REQUIRED_CLASSES
from server_research import experiment_gate, evaluate
def register(a,t=1,profile="FULL"):
    return f"SKYLYN_WORK tick={t} actor={a} task=none event=REGISTER pos=0,0,0 group=g profile={profile}"
def perf(t,n):
    return f"SKYLYN_PERF tick={t} actors={n} mod_avg_ms=1 mod_max_ms=2 move_avg_ms=0 production_avg_ms=0 settlement_avg_ms=1 queue=0 catalog=ready interval_ms=50"
def revoke(a,t):
    return f"SKYLYN_WORK tick={t} actor={a} task=none event=REVOKED pos=0,0,0"
class GateTest(unittest.TestCase):
    def gate(self,lines):
        return experiment_gate(lines,2,"full",100,"tick_budget_observed",0,True)
    def test_full_window_not_autonomy(self):
        x=self.gate([register("aa",100000),register("bb",100001),perf(50,2),perf(150,2),revoke("aa",100200)])
        self.assertTrue(x["runtime_window_pass"])
        self.assertIsNone(x["autonomy_pass"])
    def test_partial_window(self):
        self.assertFalse(self.gate([register("aa"),register("bb",10),perf(101,2)])["runtime_window_pass"])
    def test_member_loss(self):
        self.assertFalse(self.gate([register("aa"),register("bb"),perf(1,2),revoke("aa",2),perf(101,2)])["runtime_window_pass"])
        self.assertFalse(self.gate([register("aa"),register("bb"),perf(1,1),perf(101,2)])["runtime_window_pass"])
    def test_wrong_profile_and_duplicate(self):
        self.assertFalse(self.gate([register("aa"),register("bb",profile="GUARD"),perf(1,2),perf(101,2)])["runtime_window_pass"])
        self.assertFalse(self.gate([register("aa"),register("aa"),register("bb"),perf(1,2),perf(101,2)])["runtime_window_pass"])
    def test_non_register_logs(self):
        self.assertFalse(self.gate([register("aa"),revoke("bb",10),perf(101,2)])["runtime_window_pass"])
    def test_failed_shutdown(self):
        self.assertFalse(experiment_gate([register("aa"),register("bb"),perf(1,2),perf(101,2)],2,"full",100,"tick_budget_observed",1,True)["runtime_window_pass"])
    def test_heat_duplicate_terminal(self):
        def event(t,e):return f"SKYLYN_WORK tick={t} actor=aa task=t event={e} pos=0,0,0 batch=h"
        result=evaluate([event(1,"HEAT_LOADED"),event(2,"HEAT_COLLECTED"),event(3,"HEAT_LOADED"),event(4,"HEAT_ABANDONED")])
        self.assertEqual(result["heat_batches"]["h"]["state"],"COLLECTED_REPORTED")
    def test_versions(self):
        check_versions()
    def test_jar_gate(self):
        with tempfile.TemporaryDirectory() as d:
            d=pathlib.Path(d)
            def jar(name,v,core=True):
                with zipfile.ZipFile(d/name,"w") as z:
                    z.writestr("META-INF/neoforge.mods.toml",f'modId="skylyn_minecraft"\nversion="{v}"')
                    z.writestr("skylyn/minecraft/host/SkyLynMod.class",b"fixture")
                    if core:
                        for cls in REQUIRED_CLASSES:z.writestr("skylyn/minecraft/"+cls+".class",b"fixture")
            jar("test.jar",VERSION)
            self.assertEqual(verify_jar(d).name,"test.jar")
            jar("stale.jar","0.1.0-alpha.67.0")
            with self.assertRaises(ValueError):verify_jar(d)
            (d/"stale.jar").unlink()
            jar("test.jar",VERSION,False)
            with self.assertRaises(ValueError):verify_jar(d)
if __name__=="__main__":unittest.main()
