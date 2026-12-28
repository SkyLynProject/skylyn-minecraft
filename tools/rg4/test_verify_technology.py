import copy, unittest, uuid, tempfile, pathlib, json
try:
    from .verify_technology import *
except ImportError:
    from verify_technology import *
def uid(n):return str(uuid.UUID(int=n))
def st(k,n=1,damage=0,maximum=0):return {"item":k,"count":n,"damage":damage,"max_damage":maximum}
class Stream:
    def __init__(self):
        self.e=[];self.tick=0;self.stock={BREAD:32};self.hand=None;self.y=65;self.dropn=1000
    def snapshot(self):
        inv=[];eq={}
        for i,(k,n) in enumerate(sorted(self.stock.items())):
            if n:inv.append(dict(st(k,n,0,250 if k.endswith("_pickaxe") else 0),slot=i))
        c={k:n for k,n in self.stock.items() if n}
        if self.hand: eq["MAINHAND"]=st(self.hand,1,0,250);c[self.hand]=c.get(self.hand,0)+1
        return {"stock":c,"inventory":inv,"equipment":eq,"pos":[0.5,self.y,0.5],"alive":True,"health":20,"hunger":20}
    def add(self,kind,b=None,**kw):
        self.e.append(dict(schema=1,event=kind,actor=uid(1),receipt=uid(len(self.e)+10),dimension=key("overworld"),
                           world_tick=self.tick,server_tick=self.tick+3,before=b,after=self.snapshot(),_line=len(self.e)+1,**kw))
    def time(self,n=1):
        for _ in range(n):
            self.tick+=1;self.add("SAMPLE")
    def mutate(self,changes):
        b=self.snapshot()
        for k,n in changes.items():self.stock[k]=self.stock.get(k,0)+n
        return b
    def craft(self,output,count,cons,table=False):
        changes={k:-v for k,v in cons.items()};changes[output]=count
        b=self.mutate(changes)
        self.add("CRAFT",b,recipe=output,consumed=cons,produced={output:count},station=[0,65,1] if table else None,
                 station_block=TABLE if table else None,grid=[])
    def place(self,k,pos):
        b=self.mutate({k:-1});self.add("PLACE",b,item=k,site=pos,block_before=AIR,block_after=k)
    def mine(self,block,k,n,site,tool=AIR):
        self.add("OBSERVE_RESOURCE",site=site,block=block,output=k);b=self.snapshot()
        ts=next((s for s in b["inventory"] if s["item"]==tool),None)
        self.dropn+=1;did=uid(self.dropn)
        self.add("BREAK",b,site=site,block_before=block,block_after=AIR,tool=tool,tool_slot=ts["slot"] if ts else -1,
                 tool_before={j:v for j,v in ts.items() if j!="slot"} if ts else st(AIR,0),
                 correct_tool=True,geometry_only=False,drops_complete=True,drops=[{"id":did,"item":k,"count":n}])
        b=self.mutate({k:n});self.add("PICKUP",b,drop_id=did,item=k,count=n,source_before=n,source_after=0,
                                       destination_before=b["stock"].get(k,0),destination_after=self.stock[k])
    def build(self):
        self.add("START",profile="TECHNOLOGY",group=uid(2),seed=19970823,initial_food=32,radius=64)
        log=key("oak_log");plank=key("oak_planks")
        self.mine(log,log,4,[1,65,0])
        self.craft(plank,16,{log:4});self.craft(TABLE,1,{plank:4});self.place(TABLE,[0,65,1])
        self.craft(STICK,8,{plank:4});self.craft(WOOD,1,{plank:3,STICK:2},True)
        self.mine(key("stone"),COBBLE,3,[2,64,0],WOOD)
        self.craft(STONE,1,{COBBLE:3,STICK:2},True);self.mine(key("stone"),COBBLE,8,[3,64,0],STONE)
        self.craft(FURNACE,1,{COBBLE:8},True);self.place(FURNACE,[0,65,2])
        self.y=45;self.time()
        self.mine(key("coal_ore"),COAL,1,[1,44,0],STONE);self.mine(key("iron_ore"),RAW,3,[2,44,0],STONE)
        self.y=65;self.time()
        bid=uid(3);p=[0,65,2];empty=[st(AIR,0)]*3
        b=self.mutate({RAW:-3,COAL:-1})
        self.add("HEAT_LOAD",b,batch=bid,site=p,recipe="minecraft:iron_ingot_from_smelting_raw_iron#3",input=RAW,fuel=COAL,output=INGOT,quantity=3,cook_ticks=200,
                 slots_before=empty,slots_after=[st(RAW,3),st(COAL),st(AIR,0)])
        self.time(200);self.add("HEAT_SLOTS",batch=bid,site=p,slots=[st(RAW,2),st(AIR,0),st(INGOT)])
        self.time(400);self.add("HEAT_SLOTS",batch=bid,site=p,slots=[st(AIR,0),st(AIR,0),st(INGOT,3)])
        b=self.mutate({INGOT:3});self.add("HEAT_TAKE",b,batch=bid,site=p,output=INGOT,quantity=3,refund=0,
                                           slots_before=[st(AIR,0),st(AIR,0),st(INGOT,3)],slots_after=empty)
        self.craft(IRON,1,{INGOT:3,STICK:2},True)
        b=self.snapshot();source=next(s["slot"] for s in b["inventory"] if s["item"]==IRON)
        self.stock[IRON]-=1;self.hand=IRON;self.add("EQUIP_IRON",b,item=IRON,source_slot=source);self.time()
        return self.e
class Tests(unittest.TestCase):
    def events(self):return Stream().build()
    def mutate(self,kind,func):
        e=self.events();func(next(x for x in e if x["event"]==kind));return analyze(e)
    def test_positive_synthetic_only(self):self.assertEqual(analyze(self.events())["status"],"RG4_PHYSICAL_CHAIN_OBSERVED")
    def test_empty(self):self.assertEqual(analyze([])["status"],"RG4_CHAIN_NOT_OBSERVED")
    def test_seed(self):self.assertEqual(self.mutate("START",lambda e:e.update(seed=1))["status"],"RG4_EVIDENCE_REFUSED")
    def test_bad_source(self):self.assertEqual(self.mutate("PICKUP",lambda e:e.update(drop_id=uid(98765)))["status"],"RG4_EVIDENCE_REFUSED")
    def test_fake_inventory(self):self.assertEqual(self.mutate("START",lambda e:e["after"]["stock"].update({IRON:1}))["status"],"RG4_EVIDENCE_REFUSED")
    def test_wrong_tool(self):
        e=self.events();next(x for x in e if x["event"]=="BREAK" and x["block_before"]==key("iron_ore"))["correct_tool"]=False
        self.assertEqual(analyze(e)["status"],"RG4_EVIDENCE_REFUSED")
    def test_unplaced_furnace(self):
        e=[x for x in self.events() if not (x["event"]=="PLACE" and x["item"]==FURNACE)]
        self.assertNotEqual(analyze(e)["status"],"RG4_PHYSICAL_CHAIN_OBSERVED")
    def test_early_heat(self):self.assertEqual(self.mutate("HEAT_LOAD",lambda e:e.update(cook_ticks=500))["status"],"RG4_EVIDENCE_REFUSED")
    def test_uncooked(self):self.assertEqual(self.mutate("HEAT_TAKE",lambda e:e.update(slots_before=[st(RAW,3),st(COAL),st(AIR,0)]))["status"],"RG4_EVIDENCE_REFUSED")
    def test_death(self):
        e=self.events();e[-1]["event"]="DEATH";self.assertEqual(analyze(e)["status"],"RG4_EVIDENCE_REFUSED")
    def test_no_equip(self):
        e=[x for x in self.events() if x["event"]!="EQUIP_IRON"];self.assertNotEqual(analyze(e)["status"],"RG4_PHYSICAL_CHAIN_OBSERVED")
    def test_final_sample_missing(self):
        e=self.events()[:-1];self.assertNotEqual(analyze(e)["status"],"RG4_PHYSICAL_CHAIN_OBSERVED")
    def test_continuity(self):
        e=self.events();e.remove(next(x for x in e if x["event"]=="SAMPLE" and x["world_tick"]==30))
        self.assertIn("continuous_alive_samples",analyze(e)["missing"])
    def test_duplicate(self):
        e=self.events();e.insert(2,copy.deepcopy(e[1]));self.assertEqual(analyze(e)["status"],"RG4_EVIDENCE_REFUSED")
    def run_fixture(self,folder):
        try:
            from .run_native import replay_result, save, digest
        except ImportError:
            from run_native import replay_result, save, digest
        e=self.events()
        raw="".join(PREFIX+json.dumps({k:v for k,v in row.items() if k!="_line"})+"\n" for row in e)
        (folder/"measurement.log").write_text(raw,encoding="utf-8")
        (folder/"server.log").write_text(raw+"Stopping the server\nStopping server\n",encoding="utf-8")
        receipt={"core":"PASS","python":"PASS","host_build":"PASS","jar":"PASS","rebuilt":True,"jar_sha256":"a"*64,
                 "source_before":{},"source_after":{},"inputs_before":{},"inputs_after":{}}
        save(folder/"build-receipt.json",receipt)
        plan={"seed":19970823,"ticks":48000,"initial_food":32,"work_radius":64,"profile":"technology",
              "receipt_sha256":digest(folder/"build-receipt.json"),"jar_sha256":"a"*64,"source":{},"inputs":{}}
        save(folder/"plan.json",plan)
        commands=["skylyn version","execute in minecraft:overworld run skylyn field_origin",
                  "execute in minecraft:overworld run forceload add -80 -80 80 80",
                  "execute in minecraft:overworld positioned 0.5 0 0.5 positioned over motion_blocking_no_leaves run skylyn spawn_survival 1 technology 64",
                  "execute in minecraft:overworld run forceload remove -80 -80 80 80","stop"]
        (folder/"console-commands.jsonl").write_text("".join(json.dumps({"command":c,"written":True})+"\n" for c in commands),encoding="utf-8")
        meta={"reason":"FIRST_PHYSICAL_IRON_EQUIPPED_SAMPLE","process_exited":True,"reader_joined":True,"exit_code":0,
              "start_world_tick":e[0]["world_tick"],"end_world_tick":e[-1]["world_tick"],"spawn_count":1,
              "world_spawn":[0,65,0],"stop_attempts":["stop_sent"],"commands":commands,
              "server_log_sha256":digest(folder/"server.log"),"measurement_log_sha256":digest(folder/"measurement.log"),
              "console_sha256":digest(folder/"console-commands.jsonl")}
        save(folder/"meta.json",meta)
        return replay_result,save,digest,meta
    def test_synthetic_run_replay(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=pathlib.Path(tmp)
            replay,save,digest,meta=self.run_fixture(folder)
            a=replay(folder);b=replay(folder)
            self.assertEqual(a,b);self.assertEqual(a["status"],"RG4_PHYSICAL_CHAIN_OBSERVED")
    def test_replay_raw_tamper(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=pathlib.Path(tmp)
            replay,save,digest,meta=self.run_fixture(folder)
            with (folder/"server.log").open("a") as f:f.write("tampered\n")
            self.assertEqual(replay(folder)["status"],"RG4_EVIDENCE_REFUSED")
    def test_replay_false_lifecycle_and_command(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=pathlib.Path(tmp)
            replay,save,digest,meta=self.run_fixture(folder)
            meta["reader_joined"]=False;save(folder/"meta.json",meta)
            self.assertEqual(replay(folder)["status"],"RG4_EVIDENCE_REFUSED")
            meta["reader_joined"]=True
            with (folder/"console-commands.jsonl").open("a") as f:f.write(json.dumps({"command":"give @a minecraft:iron_pickaxe","written":True})+"\n")
            meta["console_sha256"]=digest(folder/"console-commands.jsonl");save(folder/"meta.json",meta)
            self.assertEqual(replay(folder)["status"],"RG4_EVIDENCE_REFUSED")
if __name__=="__main__":unittest.main()
