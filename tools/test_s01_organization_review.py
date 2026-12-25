import unittest
from s01_field_review import organization_summary

class OrganizationReview(unittest.TestCase):
    def test_identity_and_scope_and_censored_outcomes(self):
        def e(t,m,event,detail,actor="a"):
            return (t,t,actor,"none",m,event,detail)
        events=[
            e(1,"none","IDLE_SCOPE_DETAIL","pos=0, 64, 0 offers=[HAUL:take:materials:minecraft:oak_log scopes={} restricted=true, ACQUIRE:0, 64, 1 scopes={SUPPLY:materials=1} restricted=false] goals_available=[SUPPLY:materials, SURVEY:frontier]"),
            e(2,"m1","MISSION_ASSIGNED","id=m1 goal=DELIVER:general"),
            e(3,"m1","L2_RECONCILE","goal=DELIVER:general action=release_blocked_member replacement=SUPPLY:materials"),
            e(4,"other","MISSION_ASSIGNED","id=other goal=SURVEY:frontier",actor="b"),
            e(5,"m2","MISSION_ASSIGNED","id=m2 goal=SUPPLY:materials"),
            e(6,"m2","L2_REPLACEMENT_RESULT","goal=SUPPLY:materials status=ADMITTED"),
            e(7,"m2","MISSION_PROGRESS","id=m2 delta=1"),
            e(8,"m2","L2_RECONCILE","goal=SUPPLY:materials action=release_blocked_member"),
            e(9,"m3","MISSION_ASSIGNED","id=m3 goal=DELIVER:general"),
            e(10,"m3","L2_RECONCILE","goal=DELIVER:general action=release_blocked_member"),
        ]
        r=organization_summary(events,[])
        self.assertEqual(r["scope_detail_events"],1)
        self.assertEqual(r["sampled_empty_scope_by_kind"],{"HAUL":1})
        self.assertEqual(r["blocked_releases"],3)
        self.assertEqual(r["paired_within_100_ticks"],2)
        self.assertEqual(r["replacement_outcome_evidence"],{"mission_credit_without_strict_effect":1,"unfinished_or_missing_terminal":1,"no_next_assignment_in_window":1})
        self.assertEqual(r["short_return_cycle_leads_600_ticks"],1)
        self.assertEqual(r["short_return_cycle_examples"][0]["middle_credit"],1)
        self.assertEqual(r["proposed_matches_next_goal"],1)
        self.assertEqual(r["replacement_recheck_status"],{"ADMITTED":1})
    def test_actual_transfer_not_production(self):
        ev=[(1,1,"a","none","old","L2_RECONCILE","goal=SUPPLY:food action=release_blocked_member"),
            (2,2,"a","none","new","MISSION_ASSIGNED","goal=DELIVER:materials id=new"),
            (3,3,"a","t","none","MISSION_PAUSED","id=new")]
        row={"actor":"a","mission":"new","task":"t","kind":"HAUL","reported_ok":True,"outcome":"TRANSFER_OBSERVED","item":"wood",
             "before":{"site":[0,0,0],"stock":{"wood":2}},"after":{"site":[0,0,0],"stock":{"wood":1}}}
        rec={"actor":"a","task":"t","item":"wood","delta":1}
        r=organization_summary(ev,[(3,row)],[rec])
        self.assertEqual(r["paired_missions_with_matched_transfer"],1)
        self.assertEqual(r["paired_missions_with_matched_transfer_without_credit_or_strict_effect"],1)
        self.assertEqual(organization_summary(ev,[(3,row)],[{**rec,"delta":2}])["paired_missions_with_matched_transfer"],0)
if __name__=="__main__":unittest.main()
