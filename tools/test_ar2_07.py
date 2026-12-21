import unittest,json
from async_evidence import analyze,compare,FIELDS
class AsyncEvidenceTest(unittest.TestCase):
    def test_metrics(self):
        d={k:0 for k in FIELDS}
        a="SKYLYN_ADVICE_METRICS tick=100 "+json.dumps(d)
        d["submitted"]=2;d["completed"]=1
        b="SKYLYN_ADVICE_METRICS tick=200 "+json.dumps(d)
        q="event=L0_QUERY_RESULT request=r nodes=120 candidates=2 complete=false elapsed_us=1500"
        r=analyze([a,b,q]);self.assertEqual(r["advice_counter_delta"]["submitted"],2)
        self.assertEqual(r["partial_or_incomplete_queries"],1)
        self.assertEqual(r["e1_status"],"UNTESTED")
        self.assertTrue(analyze([b,a])["errors"])
        self.assertTrue(analyze([q.replace("120","9601")])["errors"])
    def test_compare(self):
        p=lambda t: f"SKYLYN_PERF tick={t} actors=4 mod_avg_ms=3.0 mod_max_ms=5.0 interval_ms=50.0"
        r=analyze([p(100),p(200)])
        with self.assertRaises(ValueError):compare(r,r,{})
        m={k:"same" for k in ("world_sha256","seed","policy","radius","ticks","host_version","hardware","scenario")};m["actor_count"]=4
        self.assertEqual(compare(r,r,m)["e1_status"],"UNTESTED")
        self.assertEqual(analyze([])["status"],"NOT_OBSERVED")
