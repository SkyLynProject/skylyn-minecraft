import unittest
from server_research import evaluate
class EvidenceTest(unittest.TestCase):
    def test_evidence_separated(self):
        text=[
            "SKYLYN_WORK tick=1 actor=aa task=none event=REGISTER pos=0,0,0",
            "SKYLYN_WORK tick=2 actor=aa task=t event=DECISION pos=0,0,0 kind=ROAD",
            "SKYLYN_WORK tick=3 actor=aa task=t event=TASK_BLOCKED pos=0,0,0 kind=ROAD",
            "SKYLYN_WORK tick=4 actor=aa task=u event=EFFECT_OBSERVED pos=0,0,0 kind=ACQUIRE"]
        result=evaluate(text)
        self.assertEqual(result["actors"]["aa"]["kinds_observed"],{"ACQUIRE":1})
        self.assertEqual(result["outcomes"]["TASK_BLOCKED:ROAD"],1)
        self.assertEqual(result["actors"]["aa"]["last_tick"],4)
    def test_movement_evidence(self):
        text=["SKYLYN_MOVE actor=aa target=2, 0, 3 result=ARRIVED continuous=5 retries=0 peer_waits=1",
              "SKYLYN_MOVE actor=aa target=4, 0, 5 result=BLOCKED_RETRY_LIMIT continuous=2 retries=4 peer_waits=3"]
        result=evaluate(text)
        self.assertEqual(result["movement"]["aa"]["continuous_transitions"],7)
        self.assertEqual(result["movement"]["aa"]["peer_waits"],4)
        self.assertEqual(result["movement"]["aa"]["results"]["ARRIVED"],1)
        self.assertEqual(result["actors"],{})
    def test_scaling_and_shared_facilities(self):
        text=[
            "SKYLYN_PERF tick=100 actors=16 mod_avg_ms=2.4 mod_max_ms=5.1 move_avg_ms=0.6 production_avg_ms=0.2 settlement_avg_ms=1.2 queue=2 catalog=builds:1,ready:true,capturing:false interval_ms=50.2",
            "SKYLYN_WORK tick=1 actor=aa task=t event=FACILITY_SHARED pos=0,0,0 group=group1 role=table site=0,0,0",
            "SKYLYN_WORK tick=2 actor=aa task=t event=DECISION pos=0,0,0 kind=PRODUCE target=tool score=30 site=16",
            "SKYLYN_WORK tick=3 actor=bb task=u event=DECISION pos=0,0,0 kind=PRODUCE target=tool score=30 site=16",
            "SKYLYN_MOVE actor=aa target=2, 0, 3 result=ARRIVED continuous=5 retries=0 peer_waits=1 drive_ticks=20 wait_ticks=2 distance=4.2"
        ]
        result=evaluate(text)
        self.assertEqual(result["performance"][0]["actors"],16)
        self.assertEqual(result["performance"][0]["mod_avg_ms"],2.4)
        self.assertEqual(result["confirmed_facility_events"]["group1"]["table"],1)
        self.assertEqual(result["production_site_decision_actors"]["16"],["aa","bb"])
        self.assertEqual(result["movement"]["aa"]["drive_ticks"],20)
        self.assertEqual(result["movement"]["aa"]["distance_blocks"],4.2)
if __name__=="__main__":unittest.main()
