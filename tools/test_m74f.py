import unittest
from playability_evidence import classify,screen,PREFIX
from test_playability import boundary,effect,site,perf
from longitudinal import organization_metrics
import json

class M74fTest(unittest.TestCase):
    def test_build_effects(self):
        for kind,out,old,item,hit in [
            ("REPLANT","SAPLING_PLANTED","minecraft:air","minecraft:oak_sapling","replanting"),
            ("ROAD","PLACED","minecraft:dirt","minecraft:cobblestone","road_placement"),
            ("FACILITY","PLACED","minecraft:air","minecraft:chest","facility_placement")]:
            b=boundary(101,**site(old),stock={item:2})
            a=boundary(102,**site(item),stock={item:1})
            row=effect(kind,out,b,a,item)
            self.assertEqual(classify(row),[hit])
            a["stock"]={item:2}
            self.assertEqual(classify(row),[])
    def test_feed_is_not_birth(self):
        item="minecraft:wheat"
        b=boundary(101,enemy="cow",enemy_alive=True,enemy_health=10,animal_in_love=False,animal_juvenile=False,stock={item:2})
        a=boundary(102,enemy="cow",enemy_alive=True,enemy_health=10,animal_in_love=True,animal_juvenile=False,stock={item:1})
        row=effect("FEED_ANIMAL","ANIMAL_FEED_OBSERVED",b,a,item)
        self.assertEqual(classify(row),["animal_feed"])
        a["enemy"]="other"
        self.assertEqual(classify(row),[])
    def test_road_requires_task_receipt(self):
        item="minecraft:cobblestone"
        row=effect("ROAD","PLACED",boundary(101,**site("minecraft:dirt"),stock={item:1}),boundary(102,**site(item)),item)
        lines=["SKYLYN_WORK tick=1 actor=aa task=none event=REGISTER pos=0 group=g profile=FULL",perf(100),
        PREFIX+json.dumps(row),"SKYLYN_WORK tick=1102 actor=aa task=t mission=m event=EFFECT_OBSERVED pos=0 PLACED kind=ROAD",perf(200)]
        gate={"start_server_tick":100,"end_server_tick":200,"registered":["aa"]}
        self.assertEqual(screen(lines,gate,"full",True)["abilities"]["road_placement"],"NOT_OBSERVED")
        lines.insert(-1,"SKYLYN_WORK tick=1102 actor=aa task=t mission=m event=ENGINEERING_PLACED pos=0 project=p")
        self.assertEqual(screen(lines,gate,"full",True)["abilities"]["road_placement"],"OBSERVED")
    def test_sample_occupancy(self):
        a={"id":"a","group":"g","mission_lane":"exploration","task_kind":"SCOUT"}
        b={"id":"b","group":"g","mission_lane":"none","task_kind":"none"}
        s={"actors":[a,b],"groups":[{"id":"g","workload":{"exploration":1}}]}
        r=organization_metrics([s,s])
        self.assertEqual(r["actor_samples"],4)
        self.assertEqual(r["unassigned_fraction"],.5)
        self.assertEqual(r["group_workload_matching_samples"],2)
        s["groups"][0]["workload"]={"exploration":2}
        self.assertEqual(organization_metrics([s])["group_workload_mismatching_samples"],1)
        self.assertEqual(organization_metrics([])["status"],"NOT_OBSERVED")

class ResourceRecoveryEvidenceTest(unittest.TestCase):
    def test_recovery_cumulative(self):
        from settlement_evidence import analyze
        def event(t,name,detail):
            return f"SKYLYN_WORK tick={t} actor=aa task=t mission=m event={name} pos=0,0,0 {detail}"
        lines=[event(1,"RESOURCE_RECOVERY_BEGIN","requested=2 observed_entities=2 previously_recovered=0 resume=true"),
               event(2,"RESOURCE_RECOVERY_RESULT","confirmed=2 cumulative=2 reason=COMPLETED"),
               event(3,"RESOURCE_RECOVERY_BEGIN","requested=1 observed_entities=1 previously_recovered=2 resume=false"),
               event(4,"RESOURCE_RECOVERY_RESULT","confirmed=1 cumulative=3 reason=COMPLETED")]
        r=analyze(lines)
        self.assertEqual(r["resource_recovery_receipts"]["confirmed_units"],3)
        self.assertEqual(r["resource_recovery_receipts"]["intermediate_begins"],1)
        self.assertEqual(r["diagnostic_error_count"],0)
        lines.append(event(5,"RESOURCE_RECOVERY_RESULT","confirmed=1 cumulative=3 reason=COMPLETED"))
        self.assertEqual(analyze(lines)["diagnostic_error_count"],1)
