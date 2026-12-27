import hashlib
import json
import unittest
import uuid

from stone_drop_flow_audit import audit, REMOVED

ITEM="minecraft:cobblestone"
ACTORS=[str(uuid.UUID(int=i)) for i in range(1,17)]
A=ACTORS[0];M=str(uuid.UUID(int=100));D=str(uuid.UUID(int=101));T=str(uuid.UUID(int=102));P=str(uuid.UUID(int=103))
M2=str(uuid.UUID(int=104));D2=str(uuid.UUID(int=105));T2=str(uuid.UUID(int=106));P2=str(uuid.UUID(int=107))
G=str(uuid.UUID(int=200))


class Scenario:
    def __init__(self):
        self.lines=[f"SKYLYN_WORK tick=100 actor={a} task=none mission=none event=REGISTER pos=0, 64, 0 group={G}" for a in ACTORS]
        self.lines.append("SKYLYN_PERF tick=200 actors=16 test=1")
        self.lo=len(self.lines)
        self.tick=500
        self.hi=None

    def trace(self, event, **kw):
        r={"schema":1,"event":event,"actor":A,"server_tick":self.tick,"world_tick":self.tick,
            "dimension":"minecraft:overworld",**kw}
        self.lines.append("SKYLYN_STONE_FLOW "+json.dumps(r))

    def mine(self, process=M, drop=D, amount=1, status="COMPLETE_FRESH_DIFF", before=0, geometry=False,
             include_trace=True, task=T, with_binding=True, observed_item=ITEM):
        capture=status!="UNKNOWN_CAPTURE"
        self.lines.append(f"SKYLYN_MINE_RESULT actor={A} process={process} site=-1, 60, 294 block=minecraft:stone tool=minecraft:wooden_pickaxe outcome=OBSERVED detail={REMOVED} drop_observed={str(capture).lower()}")
        if include_trace:
            drops=[{"uuid":drop,"item":observed_item,"quantity":amount}] if drop is not None else []
            self.trace("MINE",process=process,site=[-1,60,294],block="minecraft:stone",expected_item=ITEM,removal_confirmed=True,
                       geometry_only=geometry,support=False,clearance=False,excavation=False,capture_status=status,
                       before_count=before,fresh_count=len(drops) if capture else None,drops=drops if capture else None,
                       explicit_loot_plan=None if geometry else {ITEM:1},pop_resource_calls_returned=None if geometry else 1)
        if with_binding:
            self.lines.append(f"SKYLYN_WORK tick={self.tick} actor={A} task={task} mission=none event=L4_PROCESS_RESULT pos=0, 64, 0 id={process} capability=skylyn:break_block state=OBSERVED confirmed=1 reason={REMOVED}")

    def recovery(self, process=M, drop=D, amount=1, task=T, reason="RECOVERY_ADDED", observed_item=ITEM, include_admission=True):
        self.trace("RECOVERY_SCAN",task=task,mining_process=process,expected_item=ITEM,has_observation=True,counts={drop:amount},task_role="MINE_PROJECT",target="mine-project:test")
        if include_admission:
            self.trace("RECOVERY_DROP",task=task,mining_process=process,drop=drop,quantity=amount,item=observed_item,
                expected_item=ITEM,reason=reason,admitted_quantity=min(16,amount) if reason=="RECOVERY_ADDED" else 0)

    def begin(self, drop=D, cap=1, requested=1, task=T, process=P, recovery=True):
        if recovery:
            self.trace("SLICE_CANDIDATE",task=task,item=ITEM,drop=drop,pending=cap,cap=cap,reason="CAP_AVAILABLE",resume=False)
        self.trace("PICKUP_BEGIN",pickup_process=process,item=ITEM,requested=requested,caps={drop:cap})
        if recovery:
            self.trace("RECOVERY_SLICE",task=task,pickup_process=process,item=ITEM,requested=requested,allowance=16,caps={drop:cap},resume=False,after_return=False,retry_count=0,phase="MINING")

    def transfer(self, drop=D, quantity=1, process=P, before=0, source_before=1, bad_credit=False):
        self.tick+=1
        self.trace("PICKUP_TRANSFER",pickup_process=process,drop=drop,item=ITEM,requested=quantity,quantity=quantity,
            source_before=source_before,source_after=source_before-quantity,destination_before=before,
            destination_after=before+quantity+(1 if bad_credit else 0))

    def end(self, drop=D, cap=1, quantity=1, process=P, state="OBSERVED", reason="COMPLETED", checks=None, bad_total=False):
        remaining={drop:cap-quantity} if cap>quantity else {}
        self.trace("PICKUP_END",pickup_process=process,item=ITEM,state=state,reason=reason,confirmed=quantity+(1 if bad_total else 0),
            transfers={drop:quantity} if quantity else {},remaining_caps=remaining,checks={drop:checks} if checks else {},general={},
            outstanding=[{"drop":drop,"cap":cap-quantity,"index_state":"LIVE","item":ITEM,"quantity":cap-quantity,"pickup_delay":False,"distance_sq":4.0}] if remaining else [])

    def effect(self, task=T, start=490, end=520, gain=1, ok=True):
        def b(t,n):return {"server_tick":t,"world_tick":t,"stock":{ITEM:n},"pos":[0,64,0]}
        self.lines.append("SKYLYN_EFFECT "+json.dumps({"schema":1,"actor":A,"group":G,"task":task,"item":ITEM,"kind":"ACQUIRE","reported_ok":ok,
                          "outcome":"PARTIAL_CONFIRMED" if ok else "PICKUP_BLOCKED NO_REACHABLE_DROP","before":b(start,0),"after":b(end,gain)}))

    def final(self):
        if self.hi is None:
            self.lines.append("SKYLYN_PERF tick=24200 actors=16 test=1");self.hi=len(self.lines)

    def result(self):
        self.final()
        raw=("\n".join(self.lines)+"\n").encode()
        c={"sha256":hashlib.sha256(raw).hexdigest(),"evidence_error_count":0,"continuous_population_samples":True,
           "state_matches_performance":True,"death_free":True,
           "measurement":{"baseline_line":self.lo,"final_perf_line":self.hi,"server_start":200,"server_end":24200,
                          "world_start":200,"world_end_expected":24200,"world_clock_mismatch_count":0},
           "mining":{"confirmed_mineral_task_inventory_gain":{ITEM:1}},
           "observed_acquisition_gain_lower_bound":{"stone_gain":1}}
        return audit(raw,c)


class Tests(unittest.TestCase):
    def ok(self,s):
        r=s.result()
        self.assertEqual(r["coverage_errors"],[])
        self.assertEqual(r["status"],"MEASURED")
        return r

    def test_end_to_end_distinct_task_gain(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.transfer();s.end();s.effect(gain=1)
        r=self.ok(s)
        self.assertEqual(r["confirmed_removed_stone_lower_bound"],1)
        self.assertEqual(r["fresh_entity_observed_quantities_unique_uuid"],{ITEM:1})
        self.assertEqual(r["uuid_linked_transfer_quantities"],{ITEM:1})
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"UUID_LINKED_TRANSFER_CONFIRMED")
        self.assertEqual(r["task_rows"][0]["task_effect"]["gain"],1)
        self.assertIsNone(r["actual_attributed_block_loot_quantity"])

    def test_no_capture_is_null(self):
        s=Scenario();s.mine(status="UNKNOWN_CAPTURE",before=None)
        r=self.ok(s)
        self.assertIsNone(r["mineral_rows"][0]["drops"])
        self.assertIsNone(r["fresh_entity_observed_quantities_unique_uuid"])
        self.assertIsNone(r["actual_attributed_block_loot_quantity"])
        self.assertEqual(r["capture_status_counts"],{"UNKNOWN_CAPTURE":1})

    def test_complete_zero_fresh_uuid_is_not_zero_loot(self):
        s=Scenario();s.mine(drop=None,before=2)
        r=self.ok(s)
        self.assertEqual(r["mineral_rows"][0]["fresh_count"],0)
        self.assertEqual(r["stage_counts"]["COMPLETE_DIFF_ZERO_NEW_UUIDS"],1)
        self.assertIsNone(r["actual_attributed_block_loot_quantity"])

    def test_partial_and_missing_identity(self):
        s=Scenario();s.mine(status="PARTIAL_FRESH_DIFF",amount=1,observed_item=None)
        r=self.ok(s)
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"UNKNOWN_IDENTITY_OR_QUANTITY")
        self.assertIsNone(r["fresh_entity_observed_quantities_unique_uuid"])

    def test_reservation_rejected(self):
        s=Scenario();s.mine();s.recovery(reason="RESERVATION_DENIED");s.effect(gain=0,ok=False)
        r=self.ok(s)
        self.assertEqual(r["admission_reason_counts"],{"RESERVATION_DENIED":1})
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"RESERVATION_DENIED")

    def test_blocked_approach_no_fabricated_no_stand(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.end(quantity=0,state="BLOCKED",reason="NO_REACHABLE_DROP",checks={"NO_APPROACH_RETURNED":5});s.effect(gain=0,ok=False)
        r=self.ok(s)
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"PICKUP_TERMINAL_NO_LINKED_TRANSFER")
        self.assertEqual(r["pickup_rows"][0]["terminal"]["checks"][D],{"NO_APPROACH_RETURNED":5})
        self.assertIsNone(r["uuid_linked_transfer_quantities"])

    def test_right_censored_and_post_window_not_counted(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.final();s.tick=24201;s.transfer();s.end()
        r=self.ok(s)
        self.assertEqual(r["pickup_rows"][0]["status"],"RIGHT_CENSORED_OR_UNOBSERVED")
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"PICKUP_RIGHT_CENSORED_OR_UNOBSERVED")
        self.assertIsNone(r["uuid_linked_transfer_quantities"])

    def test_pickup_partial_retry_no_double_count(self):
        s=Scenario();s.mine(amount=2);s.recovery(amount=2);s.begin(cap=2,requested=2)
        s.transfer(source_before=2);s.end(cap=2,quantity=1,state="OBSERVED",reason="PARTIAL_CONFIRMED amount=1 reason=NO_REACHABLE_DROP")
        s.tick+=1;s.begin(cap=1,requested=1,process=P2);s.transfer(process=P2,before=1);s.end(process=P2)
        r=self.ok(s)
        self.assertEqual(r["uuid_linked_transfer_quantities"],{ITEM:2})
        self.assertEqual(len(r["pickup_rows"]),2)

    def test_ambiguous_uuid_is_not_attributed(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.transfer();s.end()
        s.tick+=1;s.mine(process=M2,task=T2);s.recovery(process=M2,task=T2,reason="RESERVATION_DENIED")
        r=self.ok(s)
        self.assertEqual(r["stage_counts"]["AMBIGUOUS_SOURCE_UUID"],2)
        self.assertIsNone(r["uuid_linked_transfer_quantities"])
        self.assertEqual(r["all_budgeted_stone_native_transfer_quantities_in_window"],{ITEM:1})

    def test_unbound_pickup_not_mining(self):
        s=Scenario();s.mine();s.begin(recovery=False);s.transfer();s.end()
        r=self.ok(s)
        self.assertIsNone(r["uuid_linked_transfer_quantities"])
        self.assertEqual(r["all_budgeted_stone_native_transfer_quantities_in_window"],{ITEM:1})

    def test_geometry_separate(self):
        s=Scenario();s.mine(drop=None,geometry=True)
        r=self.ok(s);self.assertEqual(r["stage_counts"]["GEOMETRY_ONLY"],1)

    def test_invalid_missing_mine_receipt(self):
        s=Scenario();s.mine(include_trace=False)
        r=s.result();self.assertEqual(r["status"],"COVERAGE_ERROR")
        self.assertTrue(any("missing MINE" in e["error"] for e in r["coverage_errors"]))

    def test_missing_admission_error(self):
        s=Scenario();s.mine();s.recovery(include_admission=False)
        r=s.result();self.assertEqual(r["status"],"COVERAGE_ERROR")
        self.assertTrue(any("scan/admission" in e["error"] for e in r["coverage_errors"]))

    def test_transfer_conservation_error(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.transfer(bad_credit=True);s.end()
        r=s.result();self.assertEqual(r["status"],"COVERAGE_ERROR")
        self.assertTrue(any("conservation" in e["error"] for e in r["coverage_errors"]))

    def test_terminal_total_error(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.transfer();s.end(bad_total=True)
        self.assertEqual(s.result()["status"],"COVERAGE_ERROR")

    def test_task_effect_cross_window(self):
        s=Scenario();s.mine();s.recovery();s.begin();s.transfer();s.end();s.effect(start=180)
        r=self.ok(s)
        self.assertEqual(r["task_rows"][0]["task_effect_status"],"CROSS_WINDOW_OR_OTHER_ITEM")
        self.assertIsNone(r["task_rows"][0]["task_effect"])

    def test_explicit_loot_plan_not_physical_quantity(self):
        s=Scenario();s.mine(drop=None,before=1)
        r=self.ok(s)
        self.assertEqual(r["explicit_loot_plan_quantities_not_actual_spawn"],{ITEM:1})
        self.assertIsNone(r["fresh_entity_observed_quantities_unique_uuid"])
        self.assertIsNone(r["actual_attributed_block_loot_quantity"])

    def test_terminal_missing_new_trace_is_coverage_error(self):
        s=Scenario();s.mine();s.recovery();s.begin()
        s.lines.append(f"SKYLYN_WORK tick=501 actor={A} task={T} mission=none event=L4_PROCESS_RESULT pos=0, 64, 0 id={P} capability=skylyn:pickup state=BLOCKED confirmed=0 reason=NO_REACHABLE_DROP")
        r=s.result()
        self.assertEqual(r["status"],"COVERAGE_ERROR")
        self.assertTrue(any("terminal coverage" in e["error"] for e in r["coverage_errors"]))

    def test_slice_rejected_no_actual_job(self):
        s=Scenario();s.mine();s.recovery()
        s.trace("SLICE_CANDIDATE",task=T,item=ITEM,drop=D,pending=1,cap=0,reason="RESERVATION_LOST",resume=False)
        s.trace("RECOVERY_SLICE",task=T,pickup_process=None,item=ITEM,requested=0,allowance=16,caps={},resume=False,after_return=True,retry_count=1,phase="RETURN")
        r=self.ok(s)
        self.assertEqual(r["after_return_slice_count"],1)
        self.assertEqual(r["mineral_rows"][0]["drops"][0]["status"],"ADMITTED_NO_PICKUP_SLICE_OBSERVED")
        self.assertEqual(r["recovery_slices"][0]["candidates"][0]["reason"],"RESERVATION_LOST")

    def test_prebaseline_pickup_transfer_kept_separate(self):
        s=Scenario()
        perf=s.lines.pop();s.tick=150;s.mine();s.recovery();s.begin()
        s.lines.append(perf);s.lo=len(s.lines)
        s.tick=220;s.transfer();s.end()
        s.tick=300;s.mine(process=M2,drop=D2,task=T2)
        r=self.ok(s)
        self.assertEqual(r["confirmed_removed_stone_lower_bound"],1)
        self.assertEqual(r["all_budgeted_stone_native_transfer_quantities_in_window"],{ITEM:1})
        self.assertIsNone(r["uuid_linked_transfer_quantities"])
        self.assertTrue(r["pickup_rows"][0]["prebaseline_begin"])

    def test_no_sample_not_pass(self):
        self.assertEqual(Scenario().result()["status"],"NO_STONE_REMOVAL_SAMPLE")

if __name__=="__main__":unittest.main()
