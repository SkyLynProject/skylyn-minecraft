import json
import tempfile
import subprocess
import sys
from pathlib import Path
import unittest
from unittest.mock import patch
from food_p0_fixture import (SITES, SPAWN_SITES, Y, FLAT, BERRY, BUSH, marker,
                             setup_plan, task_evidence, classify_result, setup_properties,
                             checked_build, spawn_command, run_case)
ACTOR="11111111-1111-1111-1111-111111111111"
GROUP="22222222-2222-2222-2222-222222222222"
TOKEN="SKYLYN_FOOD_FIXTURE_test"
GATE={"registered":[ACTOR],"start_server_tick":200,"end_server_tick":6200,
      "runtime_window_pass":True,"death_free":True}
PERF="SKYLYN_PERF tick=6200 actors=1 mod_avg_ms=1.0 mod_max_ms=1.0 move_avg_ms=0.1 production_avg_ms=0.1 settlement_avg_ms=0.1 queue=0 catalog=READY interval_ms=50.0"

def event(t,task,ev,detail):
    return f"SKYLYN_WORK tick={t} actor={ACTOR} task={task} mission=none event={ev} pos=0, 64, 0 {detail}"

def effect(task,kind,outcome,b,a):
    return "SKYLYN_EFFECT "+json.dumps({"schema":1,"actor":ACTOR,"group":GROUP,
       "task":task,"kind":kind,"outcome":outcome,"reported_ok":True,"item":BERRY,
       "before":b,"after":a})

def boundary(t,berries,hunger,site=None,age=None):
    b={"server_tick":t,"world_tick":t+5,"stock":{BERRY:berries},
       "hunger":hunger,"health":20,"pos":[0.5,64,0.5]}
    if site is not None:b.update(site=list(site),block="minecraft:sweet_berry_bush",
                                log=False,mineral=False,berry_age=age)
    return b

def lines(acquire=True,eat=True,setup=True):
    sp=setup_plan(1,TOKEN)
    a=["[Server] "+TOKEN+" "+k for k in ["LOADED"]+sp["pre_markers"]+sp["post_markers"]]
    if not setup:a.pop()
    a+=["SKYLYN_FIELD_START stage=S01-L version=0.4.0-alpha.28 requested=1 profile=FULL radius=24 origin=0, 64, 0 dimension=minecraft:overworld server_tick=105 world_tick=110 snapshot=true",
        event(110,"none","REGISTER",f"group={GROUP} profile=FULL")]
    if acquire:
        a += [event(125,"a","DECISION","kind=ACQUIRE_FOOD target=x"),
              event(145,"a","EFFECT_OBSERVED","RENEWAL_OBSERVED kind=ACQUIRE_FOOD target=x"),
              effect("a","ACQUIRE_FOOD","RENEWAL_OBSERVED",boundary(120,0,20,SITES[0],3),
                     boundary(140,3,20,SITES[0],1))]
    if eat:
        a += [event(3205,"e","DECISION","kind=EAT target=nutrition"),
              event(3237,"e","EFFECT_OBSERVED","NUTRITION_OBSERVED kind=EAT target=nutrition"),
              effect("e","EAT","NUTRITION_OBSERVED",boundary(3200,3,15),boundary(3232,2,17))]
    a.append(PERF)
    return a

class TestFixture(unittest.TestCase):
    def audit(self,ls):
        return task_evidence(ls,{"actors":1},GATE,TOKEN,5)
    def status(self,e):
        return classify_result(GATE,{"state_coverage_pass":True,"world_clock_continuous":True},
                               {"valid":True},{"acknowledged":True,"error":None},e,True)
    def test_setup_plan(self):
        s=setup_plan(4,TOKEN)
        self.assertEqual(len(SITES),24)
        self.assertEqual(len(set(SITES)),len(SITES))
        self.assertFalse(set(SITES)&set(SPAWN_SITES))
        self.assertEqual(sum(l["height"] for l in FLAT["layers"]),128)
        self.assertEqual(len(s["pre"]),28)
        self.assertTrue(all("minecraft:grass_block" in c and "minecraft:air" in c and
                            BUSH in c for c in s["place"]))
        self.assertIn("skylyn spawn_survival 4 full 24",s["spawn"])
        self.assertTrue(marker("[00:00:00] [Server thread/INFO]: [Server] "+TOKEN+" POST_0",TOKEN,"POST_0"))
        self.assertFalse(marker("[Server] "+TOKEN+" POST_01",TOKEN,"POST_0"))
    def test_chain_prebaseline(self):
        e=self.audit(lines())
        self.assertEqual(e["errors"],[])
        self.assertEqual(e["chain_actors"],[ACTOR])
        self.assertEqual(e["acquires"][0]["phase"],"PRE_BASELINE_OR_CROSSING")
        self.assertEqual(e["eats"][0]["hunger_gain"],2)
        self.assertEqual(self.status(e),"FOOD_CHAIN_OBSERVED")
    def test_acquire_only(self):
        e=self.audit(lines(eat=False))
        self.assertEqual(self.status(e),"FOOD_ACQUIRE_ONLY_OR_UNLINKED_EAT")
    def test_eat_without_seeded_acquire(self):
        e=self.audit(lines(acquire=False))
        self.assertFalse(e["chain_actors"])
        self.assertNotEqual(self.status(e),"FOOD_CHAIN_OBSERVED")
    def test_unverified_setup(self):
        self.assertEqual(self.status(self.audit(lines(setup=False))),"BLOCKED_SETUP")
    def test_missing_terminal(self):
        ls=[l for l in lines() if "event=EFFECT_OBSERVED" not in l or "kind=ACQUIRE_FOOD" not in l]
        e=self.audit(ls)
        self.assertTrue(e["errors"])
        self.assertEqual(self.status(e),"INCOMPLETE_EVIDENCE")
    def test_wrong_site(self):
        ls=lines();i=next(i for i,l in enumerate(ls) if l.startswith("SKYLYN_EFFECT ") and "ACQUIRE_FOOD" in l)
        r=json.loads(ls[i].split("SKYLYN_EFFECT ",1)[1])
        r["before"]["site"]=r["after"]["site"]=[999,64,999]
        ls[i]="SKYLYN_EFFECT "+json.dumps(r)
        self.assertFalse(self.audit(ls)["chain_actors"])
    def test_wrong_clock(self):
        self.assertTrue(task_evidence(lines(),{"actors":1},GATE,TOKEN,0)["errors"])
    def test_missing_end(self):
        e=self.audit(lines()[:-1]);self.assertTrue(e["setup_confirmed"])
        self.assertEqual(self.status(e),"INCOMPLETE_EVIDENCE")
    def test_properties(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"server.properties";p.write_text("level-type=minecraft:normal\n",encoding="ascii")
            setup_properties(Path(d))
            self.assertIn("level-type=minecraft:flat",p.read_text())
            self.assertEqual(sum(l["height"] for l in json.loads(p.read_text().split("generator-settings=",1)[1])["layers"]),128)
    def test_runner_mock_console(self):
        # A subprocess simulates only console I/O and receipts, not Minecraft physics.
        # Exercises actual PRE/POST acknowledgement, spawn, 61 state/perf samples,
        # sprint acknowledgement, shutdown, and classification.
        parts=lines()
        first=next(i for i,l in enumerate(parts) if "SKYLYN_FIELD_START" in l)
        spawn_lines=parts[first:first+5]
        eat_lines=parts[first+5:-1]
        # first two are FIELD_START and REGISTER; next 3 are early acquire.
        self.assertEqual(len(spawn_lines),5)
        self.assertEqual(len(eat_lines),3)
        frames={}
        for t in range(200,6201,100):
            berries=3 if t<3300 else 2
            row={"schema":1,"server_tick":t,"actors":[{
                "id":ACTOR,"group":GROUP,"profile":"FULL","world_tick":t+5,
                "dimension":"minecraft:overworld","alive":True,"lease_live":True,
                "health":20,"max_health":20,"hunger":20 if t<3300 else 17,
                "nutrition":berries*2,"plain_stock":{BERRY:berries},
                "pos":[0.5,64,0.5],"task":"none","mission":"none","phase":"IDLE","equipment":{}}],
                "groups":[{"id":GROUP,"facilities":[],"warehouses":[],"plots":[]}]}
            frames[t]=["SKYLYN_STATE "+json.dumps(row),PERF.replace("tick=6200",f"tick={t}")]
        script="""import sys
print('Done (0.1s)!',flush=True)
spawn_lines=__SPAWN__
eat_lines=__EAT__
frames=__FRAMES__
for cmd in sys.stdin:
    cmd=cmd.strip()
    if ' run say ' in cmd:print('[Server] '+cmd.split(' run say ',1)[1],flush=True)
    elif ' run skylyn spawn_survival ' in cmd:
        for l in spawn_lines+frames[200]:print(l,flush=True)
    elif cmd.startswith('tick sprint ') and cmd!='tick sprint stop':
        print('The game is sprinting',flush=True)
        for t in range(300,6201,100):
            if t==3300:
                for l in eat_lines:print(l,flush=True)
            for l in frames[t]:print(l,flush=True)
    elif cmd=='stop':break
""".replace("__SPAWN__",repr(spawn_lines)).replace("__EAT__",repr(eat_lines)).replace("__FRAMES__",repr(frames))
        with tempfile.TemporaryDirectory() as d:
            out=Path(d);server=out/"server";server.mkdir()
            fake=out/"fake.py";fake.write_text(script)
            real_popen=subprocess.Popen
            def launch(_cmd,**kwargs):
                return real_popen([sys.executable,"-u",str(fake)],**kwargs)
            fp={"mods":[],"native_args_sha256":"x","properties_sha256":"y","jvm_args_sha256":"z"}
            plan={"cases":[{"actors":1}],"native":"fake","seed":19970823}
            with patch("food_p0_fixture.fingerprint",return_value=fp),patch("food_p0_fixture.subprocess.Popen",side_effect=launch):
                result=run_case(out,server,plan,"fake",60)
            self.assertEqual(result["status"],"FOOD_CHAIN_OBSERVED",result)
            self.assertTrue(result["commands_ok"])
            self.assertEqual(result["gate"]["performance_samples"],61)

    def test_receipt_mismatch_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"receipt.json";p.write_text("{}")
            with patch("food_p0_fixture.verify_jar",return_value=Path(d)/"x"):
                with self.assertRaises(ValueError):checked_build(p)

if __name__=="__main__":
    unittest.main()
