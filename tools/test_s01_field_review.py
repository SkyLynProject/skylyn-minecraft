import pathlib,tempfile,unittest,json
from s01_field_review import load,review
def fixture(count=16):
    start="SKYLYN_FIELD_START stage=AR4-14J version=0.4.0-alpha.16 requested=16 profile=FULL radius=24 origin=0,0,0 server_tick=100 snapshot=false"
    lines=[start]
    for n in range(count):
        actor=f"00000000-0000-0000-0000-{n:012d}"
        lines.append(f"SKYLYN_WORK tick=100 actor={actor} task=none mission=none event=REGISTER pos=0, 64, 0 group=g profile=FULL")
        for tick,work in [(101,1),(200,100),(300,200)]:
            lines.append(f"SKYLYN_WORK tick={tick} actor={actor} task=none mission=none event=WORK_TIME pos=0, 64, 0 group=g state=ACTIVE_TASK idle_age=0 ticks={{ACTIVE_TASK={work}}}")
    for tick in [100,200,300]:
        lines.append(f"SKYLYN_PERF tick={tick} actors=16 mod_avg_ms=1.0 mod_max_ms=2.0 move_avg_ms=0.2 production_avg_ms=0.1 settlement_avg_ms=0.5 queue=0 catalog=READY interval_ms=50.0")
    return lines
class ReviewTest(unittest.TestCase):
    def test_missing_effects_are_unknown(self):
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td)/"log";p.write_text("\n".join(fixture()))
            r=review(load(p),100)
            self.assertIsNone(r["observed_acquisition_gain_lower_bound"])
            self.assertIsNone(r["verdict"])
            self.assertEqual(r["perf_samples"],2)
            self.assertEqual(r["work_time"]["ACTIVE_TASK"],16*99)
            self.assertFalse(r["state_matches_performance"])
    def test_bad_population(self):
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td)/"log";p.write_text("\n".join(fixture(15)))
            with self.assertRaises(ValueError):load(p)
    def test_native_gain_and_repeat_exclusion(self):
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td)/"log"
            lines=fixture();row={"schema":1,"actor":"00000000-0000-0000-0000-000000000000","group":"g","task":"task","kind":"ACQUIRE","outcome":"COMPLETED","reported_ok":True,"item":"minecraft:oak_log"}
            row["before"]={"server_tick":110,"world_tick":110,"stock":{},"pos":[0,64,0],"site":[1,64,0],"block":"minecraft:oak_log","log":True,"mineral":False}
            row["after"]={**row["before"],"server_tick":120,"world_tick":120,"block":"minecraft:air","stock":{"minecraft:oak_log":3}}
            line="SKYLYN_EFFECT "+json.dumps(row)
            p.write_text("\n".join(lines+[line]))
            r=review(load(p),100);self.assertEqual(r["observed_acquisition_gain_lower_bound"]["log_gain"],3)
            p.write_text("\n".join(lines+[line,line]))
            r=review(load(p),100);self.assertIsNone(r["observed_acquisition_gain_lower_bound"])
            self.assertEqual(r["evidence_error_count"],1)
if __name__=="__main__":unittest.main()
