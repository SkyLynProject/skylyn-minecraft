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
    def test_m61_mission_progress_and_transfer(self):
        lines=[
            "SKYLYN_WORK tick=1 actor=aa task=none mission=abc event=MISSION_ASSIGNED pos=0,0,0 id=abc goal=SUPPLY:materials",
            "SKYLYN_WORK tick=2 actor=aa task=one mission=abc event=MISSION_PROGRESS pos=0,0,0 id=abc delta=0",
            "SKYLYN_WORK tick=3 actor=aa task=two mission=abc event=STOCK_DELTA pos=0,0,0 role=materials item=minecraft:oak_log delta=3",
            "SKYLYN_WORK tick=4 actor=aa task=two mission=abc event=MISSION_PROGRESS pos=0,0,0 id=abc delta=3",
            "SKYLYN_WORK tick=5 actor=aa task=two mission=none event=MISSION_ACCEPTED pos=0,0,0 id=abc progress=3/3"]
        result=evaluate(lines)
        self.assertEqual(result["missions"]["abc"]["local_intents"],["one","two"])
        self.assertEqual(result["missions"]["abc"]["events"]["MISSION_ACCEPTED"],1)
        self.assertEqual(result["stock_delta"]["materials:minecraft:oak_log"],3)
    def test_m66_stage_evidence(self):
        events=["REGISTER pos=0,0,0 profile=PRODUCTION","L0_DEPENDENCY pos=0,0,0 goal=EQUIP:pick","STOCK_RESERVED pos=0,0,0 qty=2","PLOT_PLANTED pos=0,0,0 site=1,0,0","PLOT_RENEWED pos=0,0,0 harvests=1","PLAYER_SHARED_ACCESS pos=0,0,0 role=food"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=t mission=m event={event}" for n,event in enumerate(events)])
        self.assertEqual(result["profiles"]["PRODUCTION"],1)
        self.assertEqual(result["research_events"]["PLOT_RENEWED"],1)
        self.assertEqual(result["research_events"]["PLAYER_SHARED_ACCESS"],1)
    def test_m67_heat_background_evidence(self):
        events=[
            "HEAT_LOADED pos=0,0,0 batch=h recipe=native:iron#3 qty=3",
            "HEAT_LOAD_EFFECT pos=0,0,0 kind=PRODUCE target=heat:native:iron",
            "DECISION pos=0,0,0 kind=SCOUT target=2,0,0",
            "EFFECT_OBSERVED pos=0,0,0 kind=SCOUT",
            "DECISION pos=0,0,0 kind=PRODUCE target=heat-collect:123",
            "HEAT_COLLECTED pos=0,0,0 batch=h item=minecraft:iron_ingot qty=3",
            "EFFECT_OBSERVED pos=0,0,0 kind=PRODUCE target=heat-collect:123",
            "HEAT_LOADED pos=0,0,0 batch=h2 recipe=native:iron#1 qty=1"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=t mission=m event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["heat_batches"]["h"]["state"],"COLLECTED_REPORTED")
        self.assertEqual(result["heat_batches"]["h"]["other_effects"],1)
        self.assertEqual(result["heat_batches"]["h"]["other_decisions"],1)
        self.assertEqual(result["heat_batches"]["h2"]["state"],"WAITING")
        self.assertEqual(result["actors"]["aa"]["kinds_observed"]["PRODUCE"],1)
    def test_m68_relay_evidence(self):
        base="pos=0,0,0 haul=h source=s destination=d item=minecraft:oak_log qty=16"
        events=["RELAY_RESERVED "+base,"RELAY_DELIVERED "+base,"RELAY_PICKED "+base,
                "STOCK_DELTA pos=0,0,0 role=materials store=s item=minecraft:oak_log delta=-16",
                "STOCK_DELTA pos=0,0,0 role=materials store=d item=minecraft:oak_log delta=16",
                "RELAY_DELIVERED "+base,"RELAY_DELIVERED "+base,
                "RELAY_RESERVED "+base.replace("haul=h","haul=k"),
                "RELAY_PICKED "+base.replace("haul=h","haul=k"),
                "RELAY_STOPPED pos=0,0,0 haul=k state=CARGO_HELD",
                "RELAY_DELIVERED "+base.replace("haul=h","haul=k")]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=t mission=m event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["relay_batches"]["h"]["state"],"DELIVERED_REPORTED")
        self.assertEqual(result["relay_batches"]["h"]["delivered"],16)
        self.assertEqual(result["relay_batches"]["k"]["state"],"STOPPED_REPORTED")
        self.assertEqual(result["relay_batches"]["k"]["delivered"],0)
        self.assertEqual(result["stock_delta"]["materials:minecraft:oak_log"],0)
        self.assertEqual(result["store_delta"]["s:minecraft:oak_log"],-16)
        self.assertEqual(result["store_delta"]["d:minecraft:oak_log"],16)
    def test_m68c_player_aid_evidence(self):
        req="pos=0,0,0 request=r player=p role=food item=any_food qty=4"
        a="pos=0,0,0 request=r attempt=a player=p item=minecraft:bread qty=3"
        b="pos=0,0,0 request=r attempt=b player=p item=minecraft:apple qty=1"
        events=["PLAYER_AID_REQUESTED "+req,
                "PLAYER_AID_ASSIGNED "+a+" source=s",
                "PLAYER_AID_DELIVERED "+a+" remaining=1", # missing pickup, ignored
                "PLAYER_AID_PICKED "+a,
                "PLAYER_AID_DELIVERED "+a.replace("player=p","player=q")+" remaining=1",
                "PLAYER_AID_DELIVERED "+a+" remaining=1",
                "PLAYER_AID_DELIVERED "+a+" remaining=1", # duplicate
                "PLAYER_AID_ASSIGNED "+b+" source=held",
                "PLAYER_AID_DELIVERED "+b+" remaining=0",
                "PLAYER_AID_REQUESTED "+req.replace("request=r","request=k"),
                "PLAYER_AID_ASSIGNED "+a.replace("request=r","request=k")+" source=held",
                "PLAYER_AID_CANCELLED pos=0,0,0 request=k player=p",
                "PLAYER_AID_DELIVERED "+a.replace("request=r","request=k")+" remaining=1"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=t mission=m event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["aid_requests"]["r"]["state"],"FULFILLED_REPORTED")
        self.assertEqual(result["aid_requests"]["r"]["delivered"],4)
        self.assertEqual(result["aid_requests"]["k"]["state"],"CANCELLED_REPORTED")
        self.assertEqual(result["aid_requests"]["k"]["delivered"],0)
    def test_m69a_memory_evidence(self):
        events=["MEMORY_ATTACHED pos=0,0,0 hints=20 historical_only=true",
                "MEMORY_RECHECK pos=0,0,0 kind=RESOURCE site=1,0,0 outcome=changed",
                "MEMORY_RECHECK pos=0,0,0 kind=WATER site=1,0,0 outcome=observed"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=none mission=none event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["memory_events"]["MEMORY_ATTACHED"],1)
        self.assertEqual(result["memory_rechecks"]["RESOURCE:changed"],1)
        self.assertEqual(result["memory_rechecks"]["WATER:observed"],1)
        self.assertFalse(result["stock_delta"])
        self.assertFalse(result["missions"])
        self.assertFalse(result["confirmed_facility_events"])
    def test_m69b_recovery_is_not_new_production(self):
        events=["RECOVERY_GRANTED pos=0,0,0 group=g profile=PRODUCTION fresh_lease=true",
                "RECOVERY_REVIEW pos=0,0,0 old_mission=old old_task=t expected_cargo=4 actual_count=4 disposition=COUNT_MATCH replay=false",
                "RECOVERY_FACILITY pos=0,0,0 role=minerals site=1,0,0 store=s stock=fresh",
                "RECOVERY_DEFERRED pos=0,0,0 role=furnace reason=native_contents_or_heat retained=true"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=none mission=none event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["recovery_events"]["RECOVERY_GRANTED"],1)
        self.assertEqual(result["recovery_events"]["RECOVERY_DEFERRED"],1)
        self.assertEqual(result["recovery_reviews"]["COUNT_MATCH"],1)
        self.assertFalse(result["stock_delta"])
        self.assertFalse(result["missions"])
        self.assertFalse(result["confirmed_facility_events"])
    def test_m69c_dependency_is_not_delivery(self):
        events=["PLAYER_AID_REQUESTED pos=0,0,0 request=r player=p role=equipment item=minecraft:iron_pickaxe qty=1",
                "AID_DEPENDENCY pos=0,0,0 request=r mode=SMELT item=minecraft:iron_ingot qty=3 recipe=heat",
                "AID_DEPENDENCY_RESULT pos=0,0,0 request=r mode=SMELT item=minecraft:iron_ingot outcome=HEAT_LOADED_PENDING_OUTPUT confirmed=true",
                "AID_DEPENDENCY_RESULT pos=0,0,0 request=r mode=CRAFT item=minecraft:iron_pickaxe outcome=AID_CRAFT_OBSERVED confirmed=true",
                "AID_PLAN_BLOCKED pos=0,0,0 request=r missing=station:table status=NO_PLAN"]
        result=evaluate([f"SKYLYN_WORK tick={n} actor=aa task=t mission=m event={e}" for n,e in enumerate(events)])
        self.assertEqual(result["aid_production_events"]["AID_DEPENDENCY_RESULT"],2)
        self.assertEqual(result["aid_production_results"]["CRAFT:true"],1)
        self.assertEqual(result["aid_production_events"]["AID_PLAN_BLOCKED"],1)
        self.assertEqual(result["aid_requests"]["r"]["delivered"],0)
        self.assertFalse(result["stock_delta"])
        self.assertFalse(result["missions"])
if __name__=="__main__":unittest.main()
