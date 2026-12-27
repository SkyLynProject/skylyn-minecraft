import unittest
from copy import deepcopy
from food_c1_startup_audit import validate_source, section_cells, KEYS

def fixture(partial=False):
    homes={f"a{i}":[-1,64,0] for i in range(16)}
    marker={"origin_xyz":[-1,64,0],"server_tick":"100","world_tick":"100"}
    required=section_cells(list(homes.values()),-64,320)
    first=next(iter(required))
    sections=[]
    for k,n in required.items():
        missing=partial and k==first
        sections.append({"section":list(k),"required_cells":n,"read_cells":0 if missing else n,
                         "status":"MISSING_LOADED_CHUNK" if missing else "READ","counts":{}})
    observed={k:0 for k in KEYS}
    s={"schema":1,"stage":"POST_REGISTRATION_PRE_COMMAND_RETURN","seed":19970823,"dimension":"minecraft:overworld",
       "group":"g","homes":homes,"origin":marker["origin_xyz"],"radius":24,"below":96,"above":12,"server_tick":100,"world_tick":100,
       "min_y":-64,"max_y_exclusive":320,"sections":sections,"scope_required_cells":sum(required.values()),
       "scope_read_cells":sum(r["read_cells"] for r in sections),"scope_required_sections":len(required),
       "scope_read_sections":sum(r["status"]=="READ" for r in sections),"coverage_complete":not partial,
       "observed_block_counts":observed,"exact_block_counts":None if partial else dict(observed),
       "mature_berry_observed":0,"mature_berry_exact":None if partial else 0,"block_samples":{},
       "contained_clear_soil_observed":0,"contained_clear_wet_soil_observed":0,"contained_clear_wet_soil_exact":None if partial else 0,
       "wet_crop_site_samples":[],"held":{a:{"wheat_seeds":0,"vanilla_hoes":0,"nutrition_units":0,"edible_items":{}} for a in homes},
       "shared_food":None,"food_or_seed_drops":[],"observed_food_or_seed_drop_count":0,"food_or_seed_drop_exact_count":None,
       "animals":[],"observed_animal_count":0,"animal_exact_count":None,"entity_rows_truncated":False}
    return s,deepcopy(homes),"g",deepcopy(marker)

class StartupTest(unittest.TestCase):
    def test_union_single_and_duplicate(self):
        a=section_cells([[-1,64,0]],-64,320)
        self.assertEqual(a,section_cells([[-1,64,0]]*16,-64,320))
        self.assertEqual(sum(a.values()),49*49*109)
    def test_union_negative_and_shift(self):
        a=section_cells([[-1,64,0],[0,64,0]],-64,320)
        self.assertEqual(sum(a.values()),50*49*109)
    def test_clamp(self):
        self.assertEqual(sum(section_cells([[0,-60,0]],-64,320).values()),49*49*17)
    def test_complete_zero(self):
        self.assertEqual(validate_source(*fixture()),"COMPLETE_LOADED_SCOPE_STARTUP")
    def test_partial_null(self):
        self.assertEqual(validate_source(*fixture(True)),"PARTIAL_LOADED_SCOPE_STARTUP")
    def test_partial_false_zero(self):
        args=fixture(True);args[0]["mature_berry_exact"]=0
        with self.assertRaises(ValueError):validate_source(*args)
    def test_wrong_home(self):
        args=fixture();args[0]["homes"]["a0"]=[1,64,0]
        with self.assertRaises(ValueError):validate_source(*args)
    def test_wrong_tick(self):
        args=fixture();args[0]["server_tick"]=101
        with self.assertRaises(ValueError):validate_source(*args)
    def test_duplicate_section(self):
        args=fixture();args[0]["sections"].append(args[0]["sections"][0])
        with self.assertRaises(ValueError):validate_source(*args)
    def test_missing_row(self):
        args=fixture();args[0]["sections"].pop()
        with self.assertRaises(ValueError):validate_source(*args)
    def test_impossible_count(self):
        args=fixture();r=args[0]["sections"][0];r["counts"]={"berry_age_3":r["required_cells"]+1}
        with self.assertRaises(ValueError):validate_source(*args)
    def test_correct_nonzero_berry(self):
        args=fixture();s=args[0];r=next(r for r in s["sections"] if r["section"]==[-1,0,4])
        r["counts"]["berry_age_2"]=1
        s["observed_block_counts"]["berry_age_2"]=s["exact_block_counts"]["berry_age_2"]=1
        s["mature_berry_observed"]=s["mature_berry_exact"]=1
        s["block_samples"]["berry_age_2"]=[[-1,64,0]]
        self.assertEqual(validate_source(*args),"COMPLETE_LOADED_SCOPE_STARTUP")
    def test_entities_cannot_be_exact(self):
        args=fixture();args[0]["animal_exact_count"]=0
        with self.assertRaises(ValueError):validate_source(*args)
    def test_entity_unknown_source(self):
        args=fixture(True);s=args[0];s["observed_food_or_seed_drop_count"]=1
        s["food_or_seed_drops"]=[{"uuid":"d","site":[-100,64,0],"quantity":1,"nutrition_per_unit":2,"seed":False,"pickup_delay":False}]
        with self.assertRaises(ValueError):validate_source(*args)
    def test_bad_soil_geometry(self):
        args=fixture();args[0]["contained_clear_wet_soil_observed"]=1
        with self.assertRaises(ValueError):validate_source(*args)
    def test_held_mismatch(self):
        args=fixture();args[0]["held"].pop("a0")
        with self.assertRaises(ValueError):validate_source(*args)
    def test_count_mismatch(self):
        args=fixture();args[0]["observed_block_counts"]["short_grass"]=1
        with self.assertRaises(ValueError):validate_source(*args)
    def test_missing_section_claim(self):
        args=fixture(True);args[0]["coverage_complete"]=True
        with self.assertRaises(ValueError):validate_source(*args)


# Synthetic full-window contract test; mock only the project's log/state parser
# interfaces to exercise audit ordering, coverage and cutoff logic offline.
import json
import re
import sys
import types
from unittest.mock import patch
from food_c1_startup_audit import audit, PREFIX

def diagnostic_fixture():
    s,homes,group,marker=fixture()
    marker.update(snapshot="true",radius="24")
    lines=["SKYLYN_FIELD_START simulated"]
    for actor,pos in homes.items():
        lines.append(f"SKYLYN_WORK tick=100 actor={actor} task=none mission=none event=REGISTER pos={pos[0]}, {pos[1]}, {pos[2]} group=g zone=24x(+12/-96) profile=FULL")
    lines.append(PREFIX+json.dumps(s))
    perf={}
    for t in range(200,6201,100):
        row={"server_tick":t,"actors":[{"id":a,"world_tick":t,"alive":True,"lease_live":True} for a in homes]}
        lines.append("SKYLYN_STATE "+json.dumps(row))
        lines.append(f"PERF {t}");perf[t]=len(lines)
        if t==200:
            lines.append("SKYLYN_WORK tick=201 actor=a0 task=t mission=m event=DECISION pos=-1, 64, 0 kind=ACQUIRE_FOOD")
    lo,hi=perf[200],perf[6200]
    run={"sha256":"abc","marker":marker,"ids":set(homes),"group":group,"lines":lines,"timing_mode":"sprint",
         "server_start":200,"world_start":200,"baseline_line":lo,"perf_boundaries":perf}
    c={"sha256":"abc","marker":marker,"evidence_error_count":0,"state_samples":61,"perf_samples":61,"death_free":True,
       "measurement":{"server_start":200,"server_end":6200,"world_start":200,"world_end_expected":6200,
                      "baseline_line":lo,"final_perf_line":hi,"world_clock_mismatch_count":0},
       "native_effect_class_counts":{},"survival":{"last_by_actor":{},"zero_hunger_samples":{},"confirmed_eat_hunger_gain":{}}}
    modules={"server_research":types.SimpleNamespace(EVENT=re.compile(r"SKYLYN_WORK tick=(\d+) actor=(\S+) task=(\S+) mission=(\S+) event=(\S+) pos=([^\n]*)")),
             "s01_field_review":types.SimpleNamespace(fields=lambda s:dict(re.findall(r"\b(\w+)=([^\s]+)",s))),
             "state_evidence":types.SimpleNamespace(parse=lambda s:json.loads(s.split("SKYLYN_STATE ",1)[1]))}
    return run,c,modules

class WindowTest(unittest.TestCase):
    def test_window_and_decision(self):
        run,c,mods=diagnostic_fixture()
        with patch.dict(sys.modules,mods):
            a=audit(run,c)
        self.assertEqual(a["event_counts"]["DECISION:ACQUIRE_FOOD"],1)
        self.assertIsNone(a["gate2_pass"])
    def test_bad_window(self):
        run,c,mods=diagnostic_fixture()
        c["measurement"]["server_end"]=6300
        with patch.dict(sys.modules,mods),self.assertRaises(ValueError):audit(run,c)
    def test_missing_census(self):
        run,c,mods=diagnostic_fixture()
        run["lines"][17]="missing"
        with patch.dict(sys.modules,mods),self.assertRaises(ValueError):audit(run,c)
    def test_decision_before_census(self):
        run,c,mods=diagnostic_fixture()
        run["lines"][0]+=" SKYLYN_WORK tick=100 actor=a0 task=t mission=m event=DECISION pos=-1, 64, 0 kind=EAT"
        with patch.dict(sys.modules,mods),self.assertRaises(ValueError):audit(run,c)
    def test_source_hash_mismatch(self):
        run,c,mods=diagnostic_fixture();c["sha256"]="other"
        with patch.dict(sys.modules,mods),self.assertRaises(ValueError):audit(run,c)
    def test_after_window_effect_not_counted(self):
        run,c,mods=diagnostic_fixture()
        run["lines"].append("SKYLYN_WORK tick=6201 actor=a0 task=t mission=m event=EFFECT_OBSERVED pos=-1, 64, 0 kind=ACQUIRE_FOOD")
        with patch.dict(sys.modules,mods):a=audit(run,c)
        self.assertNotIn("EFFECT_OBSERVED:ACQUIRE_FOOD",a["event_counts"])

if __name__=="__main__":unittest.main()
