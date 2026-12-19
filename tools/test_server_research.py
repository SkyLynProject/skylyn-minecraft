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
if __name__=="__main__":unittest.main()
