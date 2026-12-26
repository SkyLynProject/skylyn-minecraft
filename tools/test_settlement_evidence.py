import json,unittest
from settlement_evidence import analyze

def work(event,detail,task="t",actor="abc"):
    return f"SKYLYN_WORK tick=100 actor={actor} task={task} mission=m event={event} pos=0, 64, 0 {detail}"
def step(i,site,air=True):
    return "SKYLYN_RESOURCE_STEP "+json.dumps(dict(actor="abc",group="g",task="t",site=site,ordinal=i,air=air))
def respawn(**kw):
    row=dict(actor="abc",group="g",home=[0,64,0],site=[1,64,1],lease_restored=True,inventory_equal=True,equipment_equal=True,expiry_unchanged=True)
    row.update(kw);return "SKYLYN_RESPAWN "+json.dumps(row)
class SettlementEvidenceTest(unittest.TestCase):
    def test_integrated_receipts(self):
        lines=[work("REGISTER","group=g profile=FULL"),work("DECISION","kind=ACQUIRE"),
               step(1,[1,64,0]),step(2,[1,65,0]),work("EFFECT_OBSERVED","COMPLETED kind=ACQUIRE"),
               work("SURVEY_RESULT","focus=food relevant=0 new_facts=1"),work("SEED_YIELD","quantity=0"),
               work("SEED_YIELD","quantity=1"),work("STOCK_DELTA","store=a delta=4"),
               work("STOCK_DELTA","store=a delta=-3"),work("WAREHOUSE_CAPACITY","store=a empty=2"),
               "SKYLYN_SUPPORT actor=abc event=PLACED pos=1, 64, 1 item=dirt",
               "SKYLYN_SUPPORT actor=abc event=REMOVED pos=1, 64, 1 item=dirt",respawn()]
        r=analyze(lines)
        self.assertEqual(r["resource_steps"],2)
        self.assertEqual(r["multi_step_tasks_reported_success"],1)
        self.assertEqual(r["survey"]["no_gain"],1)
        self.assertEqual(r["seed"]["units"],1)
        self.assertEqual(r["positive_stock_delta_by_store"],{"a":4})
        self.assertEqual(r["unmatched_placed_receipts"],[])
        self.assertEqual(r["respawn_consistent_receipts"],1)
        self.assertIsNone(r["autonomy_pass"])
    def test_conservative(self):
        r=analyze([step(1,[0,64,0]),step(2,[0,64,0]),step(3,[1,64,0],False),
                   respawn(equipment_equal=False),respawn(site=[5,64,0]),
                   "SKYLYN_SUPPORT actor=abc event=PLACED pos=0, 64, 0 item=dirt"])
        self.assertEqual(r["diagnostic_error_count"],2)
        self.assertEqual(r["resource_steps"],1)
        self.assertEqual(r["multi_step_tasks_reported_success"],0)
        self.assertEqual(r["respawn_consistent_receipts"],0)
        self.assertEqual(len(r["unmatched_placed_receipts"]),1)
    def test_empty(self):
        r=analyze([])
        self.assertIsNone(r["scout_decision_fraction"])
        self.assertFalse(r["respawn_receipts"])
        self.assertIsNone(r["autonomy_pass"])

class MineCellReceiptTest(unittest.TestCase):
    def mine(self,progress,removed=None):
        detail=f"project=p site=1,64,0 progress={progress}"
        if removed is not None:detail+=f" removed={removed}"
        return work("MINE_CELL_REMOVED",detail,"mine")

    def test_variable_total_and_removed_continuity(self):
        rows=[self.mine("1/9",1),self.mine("2/9",2),self.mine("8/9",3),
              self.mine("7/9",4),self.mine("9/9",5)]
        r=analyze(rows)
        self.assertEqual(r["diagnostic_error_count"],0,r["diagnostic_errors"])
        self.assertEqual(r["mine_project_receipts"]["observed_cell_removals"],5)

    def test_progress_bounds_and_removed_sequence(self):
        r=analyze([self.mine("0/9",1),self.mine("10/9",2)])
        self.assertEqual(r["diagnostic_error_count"],2)
        self.assertEqual(r["mine_project_receipts"].get("observed_cell_removals",0),0)
        r=analyze([self.mine("1/9",1),self.mine("2/9",2),self.mine("3/9",2)])
        self.assertEqual(r["diagnostic_error_count"],1)
        self.assertEqual(r["mine_project_receipts"]["observed_cell_removals"],2)

class FacilityPlanReleaseTest(unittest.TestCase):
    @staticmethod
    def site(role, site, actor="abc"):
        return work("L2_FACILITY_SITE",f"role={role} site={site} source=portfolio_plan district=WORKSHOP",actor=actor)

    @staticmethod
    def released(role, site, actor="abc"):
        return work("L2_FACILITY_SITE_RELEASED",f"role={role} site={site} reason=actual_access_conflict physical_write=false",actor=actor)

    def test_release_then_replan_is_not_changed_stable_site(self):
        rows=[work("REGISTER","group=g"),self.site("furnace","-2, 64, 287"),
              self.released("furnace","-2, 64, 287"),self.site("furnace","2, 64, 287")]
        r=analyze(rows)
        self.assertEqual(r["diagnostic_error_count"],0,r["diagnostic_errors"])
        self.assertEqual(r["district_receipts"]["planned_slots"],2)
        self.assertEqual(r["district_receipts"]["released_slots"],1)

    def test_unreleased_change_still_fails(self):
        r=analyze([work("REGISTER","group=g"),self.site("furnace","-2, 64, 287"),self.site("furnace","2, 64, 287")])
        self.assertEqual(r["diagnostic_errors"],["changed stable facility site"])

    def test_released_site_cannot_overlap_another_active_role(self):
        rows=[work("REGISTER","group=g"),self.site("table","2, 64, 287"),self.site("furnace","-2, 64, 287"),
              self.released("furnace","-2, 64, 287"),self.site("furnace","2, 64, 287")]
        r=analyze(rows)
        self.assertEqual(r["diagnostic_errors"],["overlapping facility sites"])

    def test_release_requires_same_group_and_planned_site(self):
        rows=[work("REGISTER","group=g"),self.site("furnace","-2, 64, 287"),
              self.released("furnace","-2, 64, 287",actor="other"),self.site("furnace","2, 64, 287")]
        self.assertEqual(analyze(rows)["diagnostic_errors"],["changed stable facility site"])
        rows=[work("REGISTER","group=g"),self.site("furnace","-2, 64, 287"),
              self.released("furnace","9, 64, 287"),self.site("furnace","2, 64, 287")]
        self.assertEqual(analyze(rows)["diagnostic_errors"],["changed stable facility site"])

