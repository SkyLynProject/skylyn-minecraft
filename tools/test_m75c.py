import unittest
from settlement_evidence import analyze
class BreedingEvidenceTest(unittest.TestCase):
    def test_pair_readiness_is_not_birth(self):
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t{t} mission=m event={name} pos=0,0,0 {detail}"
        lines=[
            event(1,"ANIMAL_FEED","animal=a offspring_unverified=true"),
            event(1,"ANIMAL_PAIR_STARTED","first=a second=b expires=201"),
            event(2,"ANIMAL_FEED","animal=b offspring_unverified=true"),
            event(2,"ANIMAL_PAIR_READY","first=a second=b same_mission_first_feed=true offspring_unverified=true"),
            event(3,"ANIMAL_PAIR_READY","first=c second=d same_mission_first_feed=false offspring_unverified=true"),
            event(4,"ANIMAL_SIGHTING","animal=e juvenile=true observation_only=true"),
            event(5,"ANIMAL_PAIR_ABANDONED","first=f second=g reason=expired"),
            event(6,"PLOT_MATURE_OBSERVED","site=1,64,0 harvests=2")
        ]
        result=analyze(lines)
        self.assertEqual(result["husbandry_receipts"],{"feed_observed":2,"pair_started":1,"pair_ready":2,"pair_both_fed_same_mission":1,"sighting_events":1,"juvenile_sighting_events":1,"pair_abandoned":1})
        self.assertEqual(result["farm"]["PLOT_MATURE_OBSERVED"],1)
        self.assertIsNone(result["autonomy_pass"])
