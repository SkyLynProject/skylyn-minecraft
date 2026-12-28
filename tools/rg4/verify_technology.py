#!/usr/bin/env python3
"""RG4-A physical witness checker. No success from goal labels or timers alone."""
import argparse
import collections
import hashlib
import json
import math
import pathlib
import sys
import uuid
try:
    from .drop_provenance import DropLedger
except ImportError:
    from drop_provenance import DropLedger

PREFIX="SKYLYN_RG4_PHYSICAL "
NS="minecraft:"
AIR=NS+"air"
def key(s): return NS+s
TABLE=key("crafting_table")
WOOD=key("wooden_pickaxe")
STONE=key("stone_pickaxe")
FURNACE=key("furnace")
IRON=key("iron_pickaxe")
COAL=key("coal")
RAW=key("raw_iron")
INGOT=key("iron_ingot")
COBBLE=key("cobblestone")
STICK=key("stick")
BREAD=key("bread")
CRITICAL={TABLE,WOOD,STONE,FURNACE,IRON,COAL,RAW,INGOT,COBBLE,STICK}
def tracked(k): return k in CRITICAL or k.endswith(("_log","_stem","_planks","_wood","_hyphae"))
def require(v,msg):
    if not v: raise ValueError(msg)
def integer(n): return type(n) is int and n>=0
def uuid_ok(s):
    try: return str(uuid.UUID(s))==s
    except (ValueError,TypeError,AttributeError): return False
def point(x):
    require(isinstance(x,list) and len(x)==3 and all(type(n) is int for n in x),"bad block site")
    return tuple(x)
def stack(s):
    require(isinstance(s,dict) and isinstance(s["item"],str) and integer(s["count"]) and integer(s["damage"]) and integer(s["max_damage"]),"bad stack")
    require((s["count"]==0)==(s["item"]==AIR),"nonphysical air/count")
    require(s["damage"]<=s["max_damage"],"bad damage")
    return (s["item"],s["count"])
def snapshot(s):
    require(isinstance(s,dict),"missing physical snapshot")
    counts=collections.Counter()
    slots={}
    for st in s["inventory"]:
        k,n=stack(st); i=st["slot"]
        require(integer(i) and i<36 and i not in slots and n>0,"bad inventory slot")
        counts[k]+=n; slots[i]=st
    for slot,st in s["equipment"].items():
        require(slot in {"MAINHAND","OFFHAND","FEET","LEGS","CHEST","HEAD","BODY"},"bad equipment slot")
        k,n=stack(st); require(n>0,"empty equipment");counts[k]+=n
    require(dict(counts)==s["stock"],"snapshot stock not derived from physical slots")
    require(s["alive"] is True and type(s["health"]) in (int,float) and s["health"]>0,"actor not alive")
    require(isinstance(s["pos"],list) and len(s["pos"])==3 and all(type(n) in (int,float) and math.isfinite(n) for n in s["pos"]),"bad actor position")
    require(integer(s["hunger"]) and s["hunger"]<=20,"bad hunger")
    return counts,slots
def delta(before,after,expected):
    expected={k:v for k,v in expected.items() if v}
    got={k:after[k]-before[k] for k in before.keys()|after.keys() if after[k]!=before[k]}
    require(got==expected,f"physical stock delta mismatch expected={expected} observed={got}")
def slots3(s):
    require(isinstance(s,list) and len(s)==3,"missing furnace slot snapshot")
    return [stack(i) for i in s]
EMPTY=[(AIR,0)]*3
def slots_counts(sl,n):
    i,f,o=sl
    require(i[0] in (AIR,RAW) and f[0] in (AIR,COAL) and o[0] in (AIR,INGOT),"foreign furnace contents")
    require(i[1]+o[1]==n and f[1]<=1,"furnace conservation failure")
    return i[1],f[1],o[1]

def analyze(records,seed=19970823,initial_food=32,radius=64,max_ticks=48000,depth=8,ore_y=48):
    """Records must be raw log events ordered by line. Audit returns not observed on absent chain."""
    marks={}; issues=[]; prior=None; actor=None; start_y=None; start_tick=None; dimension=None
    prev_tick=(-1,-1); receipts=set(); observed={}; drops={}; placed={}; batches={}; collected=0
    ledger=DropLedger(); provenance_incidents=[]; unattributed={}
    deep_coal=deep_iron=0; paid_raw=paid_coal=0; samples=set(); last_eq=None; minimum_y=None
    evidence=[]
    def mark(name,e):
        if name not in marks: marks[name]={"line":e["_line"],"world_tick":e["world_tick"],"receipt":e["receipt"]}
    def has(*names): return all(n in marks for n in names)
    for e in records:
        try:
            event=e["event"]; w=e["world_tick"]; t=e["server_tick"]
            require(e["schema"]==1 and integer(w) and integer(t),"invalid clock/schema")
            require(w>=prev_tick[0] and t>=prev_tick[1],"nonmonotonic clocks")
            prev_tick=(w,t)
            require(uuid_ok(e["receipt"]) and e["receipt"] not in receipts,"duplicate or invalid receipt")
            receipts.add(e["receipt"])
            if event=="START":
                require(actor is None and uuid_ok(e["actor"]),"multiple start or invalid actor")
                actor=e["actor"];dimension=e["dimension"]
                require(dimension=="minecraft:overworld" and e["profile"]=="TECHNOLOGY" and e["seed"]==seed and e["initial_food"]==initial_food and e["radius"]==radius,"start plan mismatch")
                require(e["before"] is None,"start before must be null")
                after,_=snapshot(e["after"])
                require(dict(after)==({BREAD:initial_food} if initial_food else {}),"initial inventory not food-only")
                require(uuid_ok(e["group"]),"missing group")
                start_tick=w;start_y=e["after"]["pos"][1];minimum_y=start_y;prior=after;mark("start",e);continue
            require(actor is not None and e["actor"]==actor and e["dimension"]==dimension,"actor/dimension drift or event before START")
            require(w-start_tick<=max_ticks,"measurement budget exceeded")
            require(event!="DEATH","actor death (including respawn)")
            a,aslots=snapshot(e["after"])
            b,bslots=snapshot(e["before"]) if e["before"] is not None else (None,{})
            pre=b if b is not None else a
            # Never credit a positive tracked stock gain from snapshots alone.
            require(not any(tracked(k) and pre[k]>prior[k] for k in pre),"unattributed positive stock before event")
            minimum_y=min(minimum_y,e["after"]["pos"][1])
            if event=="OBSERVE_RESOURCE":
                pos=point(e["site"]); observed[pos]=e["block"]
                if e["block"].endswith(("_log","_stem")): mark("tree_seen",e)
            elif event=="BREAK":
                require(b is not None,"no break pre-state")
                pos=point(e["site"]); block=e["block_before"]; tool=e["tool"]
                require(e["block_after"] in (AIR,key("cave_air"),key("void_air")) and block not in (AIR,key("cave_air"),key("void_air")),"break world state unconfirmed")
                slot=e["tool_slot"]
                tool_ev=stack(e["tool_before"])
                require(tool_ev[0]==tool,"tool identity mismatch")
                if slot>=0:
                    require(slot in bslots and all(bslots[slot][k]==e["tool_before"][k] for k in ("item","count","damage","max_damage")),"tool not in actual source slot")
                    if slot in aslots and aslots[slot]["item"]==tool:
                        require(aslots[slot]["damage"]>=bslots[slot]["damage"],"tool damage decreased")
                else: require(slot==-1 and tool==AIR,"invalid empty-hand")
                require(not any(tracked(k) and a[k]>b[k] for k in a),"break directly credited backpack")
                if e["geometry_only"] is not True and e["drops_complete"] is True and e["correct_tool"] is True:
                    for d in e["drops"]:
                        require(uuid_ok(d["id"]) and d["id"] not in drops and integer(d["count"]) and d["count"]>0,"invalid/duplicate fresh drop")
                        ok,why=ledger.register_drop(d["id"],d["item"],d["count"],w,line=e["_line"],meta={"block":block,"tool":tool,"site":list(pos),"actor_y":e["after"]["pos"][1]})
                        require(ok,why)
                        drops[d["id"]]={"item":d["item"],"block":block,"tool":tool,"site":pos,"tick":w,
                                       "actor_y":e["after"]["pos"][1],"observed":observed.get(pos)==block,
                                       "line":e["_line"]}
            elif event=="DROP_MERGE":
                require(b is not None,"missing merge pre-state")
                delta(b,a,{})
                merged=ledger.merge(e)
                require(merged.get("status")=="ACCEPTED",merged.get("reason","DROP_MERGE_REJECTED"))
                prior=a; continue
            elif event=="PICKUP":
                require(b is not None and integer(e["count"]) and e["count"]>0,"bad pickup")
                k=e["item"];n=e["count"]
                require(integer(e["source_before"]) and integer(e["source_after"]) and integer(e["destination_before"]) and integer(e["destination_after"]),"bad pickup counts")
                require(e["source_before"]-e["source_after"]==n==e["destination_after"]-e["destination_before"],"pickup debit/credit mismatch")
                delta(b,a,{k:n})
                res=ledger.pickup(e["drop_id"],k,n,e["source_before"],e["source_after"],e["destination_before"],e["destination_after"],w,line=e["_line"])
                require(res["status"]!="REJECTED",res["reasons"][0] if res["reasons"] else "pickup rejected")
                for inc in ledger.incidents:
                    if inc.get("line")==e["_line"] and inc not in provenance_incidents: provenance_incidents.append(inc)
                if res["source_unknown"]>0: unattributed[k]=unattributed.get(k,0)+res["source_unknown"]
                for origin,qty in res.get("confirmed_by_origin",{}).items():
                    require(integer(qty) and qty>0,"bad confirmed origin quantity")
                    d=drops.get(origin)
                    require(d is not None and d["item"]==k and w>=d["tick"],"critical pickup not bound to native fresh drop")
                    if k.endswith(("_log","_stem")) and d["block"]==k and d["observed"] and has("tree_seen"): mark("log_picked",e)
                    if k==COBBLE and d["block"]==key("stone") and d["tool"]==WOOD and has("wood_pick"): mark("cobble_wood_pick",e)
                    deep=d["site"][1]<=ore_y and d["actor_y"]<=start_y-depth
                    if k==COAL and d["block"] in (key("coal_ore"),key("deepslate_coal_ore")) and d["tool"]==STONE and deep and has("furnace_placed"):
                        deep_coal+=qty;mark("deep_coal",e)
                    if k==RAW and d["block"] in (key("iron_ore"),key("deepslate_iron_ore")) and d["tool"]==STONE and deep and has("furnace_placed"):
                        deep_iron+=qty;mark("deep_raw_iron",e)
            elif event=="CRAFT":
                require(b is not None and isinstance(e["recipe"],str) and e["recipe"].startswith("minecraft:"),"craft not a native named recipe")
                cons=e["consumed"];prod=e["produced"]
                require(isinstance(cons,dict) and isinstance(prod,dict) and all(integer(v) and v>0 for v in list(cons.values())+list(prod.values())),"bad craft quantities")
                expected=collections.Counter(prod);expected.subtract(cons);delta(b,a,expected)
                require(all(b[k]>=n for k,n in cons.items()),"missing craft input")
                if has("log_picked") and any(k.endswith("_planks") for k in prod) and all(k.endswith(("_log","_stem","_wood","_hyphae")) for k in cons) and sum(prod.values())==4*sum(cons.values()):mark("planks_crafted",e)
                if prod.get(STICK,0)>0 and has("planks_crafted") and all(k.endswith("_planks") for k in cons) and prod[STICK]==2*sum(cons.values()):mark("sticks_crafted",e)
                if prod.get(TABLE)==1 and has("log_picked","planks_crafted") and sum(cons.values())==4 and all(k.endswith("_planks") for k in cons):mark("table_crafted",e)
                table=e["station"] is not None and placed.get(point(e["station"]))==TABLE and e["station_block"]==TABLE
                if table and prod.get(WOOD)==1 and has("table_placed","sticks_crafted") and cons.get(STICK)==2 and sum(n for k,n in cons.items() if k.endswith("_planks"))==3 and sum(cons.values())==5:mark("wood_pick",e)
                if table and prod.get(STONE)==1 and has("cobble_wood_pick") and cons=={COBBLE:3,STICK:2}:mark("stone_pick",e)
                if table and prod.get(FURNACE)==1 and has("stone_pick") and cons=={COBBLE:8}:mark("furnace_crafted",e)
                if table and prod.get(IRON)==1 and cons=={INGOT:3,STICK:2} and collected>=3 and has("deep_raw_iron","deep_coal"):mark("iron_pick_crafted",e)
            elif event=="PLACE":
                require(b is not None,"missing placement pre-state")
                k=e["item"];pos=point(e["site"])
                require(e["block_before"] in (AIR,key("cave_air"),key("void_air")) and e["block_after"]==k,"placement not confirmed")
                delta(b,a,{k:-1});placed[pos]=k
                if k==TABLE and has("table_crafted"):mark("table_placed",e)
                if k==FURNACE and has("furnace_crafted"):mark("furnace_placed",e)
            elif event=="HEAT_LOAD":
                require(b is not None and uuid_ok(e["batch"]) and e["batch"] not in batches,"bad heat identity")
                site=point(e["site"]);n=e["quantity"];ct=e["cook_ticks"]
                require(placed.get(site)==FURNACE and has("furnace_placed"),"unproven native furnace")
                if (e["input"],e["fuel"],e["output"])!=(RAW,COAL,INGOT):
                    # Other native recipes may be legitimately used to feed the actor, but no iron credit.
                    require(e["output"]!=INGOT,"iron from non-authorized source")
                    delta(b,a,{e["input"]:-n,e["fuel"]:-1} if e["input"]!=e["fuel"] else {e["input"]:-n-1})
                    batches[e["batch"]]={"other":True,"site":site};prior=a;continue
                require(integer(n) and 1<=n<=8 and integer(ct) and 1<=ct and ct*n<=2000 and e["recipe"].startswith("minecraft:") and e["recipe"].endswith("#"+str(n)),"invalid actual heat recipe")
                require(has("deep_raw_iron","deep_coal") and deep_iron-paid_raw>=n and deep_coal-paid_coal>=1,"heat not preceded by unused deep native ore/coal")
                paid_raw+=n;paid_coal+=1
                require(slots3(e["slots_before"])==EMPTY and slots3(e["slots_after"])==[(RAW,n),(COAL,1),(AIR,0)],"incorrect native load slots")
                delta(b,a,{RAW:-n,COAL:-1})
                batches[e["batch"]]={"site":site,"n":n,"cook":ct,"tick":w,"last":(n,1,0),"taken":False,"other":False}
                mark("heat_loaded",e)
            elif event in ("HEAT_SLOTS","HEAT_TAKE"):
                h=batches.get(e["batch"])
                require(h is not None and h["site"]==point(e["site"]),"unbound heat batch")
                if h["other"]:
                    require(event!="HEAT_TAKE" or e["output"]!=INGOT,"unproven iron take")
                    if event=="HEAT_TAKE":
                        require(b is not None,"missing take state");k=e["output"];expected={k:e["quantity"]}
                        # Other recipe fuel not part of target; require no unobserved critical gain.
                        require(not any(tracked(j) and a[j]>b[j] for j in a),"other heat credited critical material")
                    prior=a;continue
                require(not h["taken"],"replayed heat batch")
                cur=slots_counts(slots3(e["slots"] if event=="HEAT_SLOTS" else e["slots_before"]),h["n"])
                prev=h["last"]
                require(cur[0]<=prev[0] and cur[1]<=prev[1] and cur[2]>=prev[2],"native furnace slot state regressed")
                require(w-h["tick"]>=cur[2]*h["cook"],"output before native cooking duration")
                h["last"]=cur
                if cur[2]>0 and cur[1]==0:mark("native_output_observed",e)
                if event=="HEAT_TAKE":
                    require(b is not None and cur==(0,0,h["n"]) and e["output"]==INGOT and e["quantity"]==h["n"] and e["refund"]==0 and slots3(e["slots_after"])==EMPTY,"native furnace take not fully confirmed")
                    delta(b,a,{INGOT:h["n"]});h["taken"]=True;collected+=h["n"];mark("iron_ingots_taken",e)
            elif event=="EQUIP_IRON":
                require(b is not None and has("iron_pick_crafted") and e["item"]==IRON,"equip before real craft")
                slot=e["source_slot"]
                require(slot in bslots and bslots[slot]["item"]==IRON and a[IRON]==b[IRON],"missing real iron source")
                delta(b,a,{})
                hand=e["after"]["equipment"].get("MAINHAND",{})
                require(hand.get("item")==IRON and hand.get("count")==1 and hand.get("damage",0)<hand.get("max_damage",0),"iron not in real mainhand")
                mark("iron_pick_equipped",e);last_eq=e
            elif event=="SAMPLE":
                require(e["before"] is None,"sample has unexpected pre-state");samples.add(w)
            else: raise ValueError("unknown physical event "+event)
            prior=a
        except (KeyError,ValueError,TypeError,IndexError,AttributeError) as exc:
            issues.append({"line":e.get("_line"),"reason":str(exc)})
            break
    # Start-to-end continuous native host sample evidence; first success is not terminal unless
    # followed by an alive sampled state with physical MAINHAND iron.
    last=records[-1] if records else {}
    end=last.get("world_tick",0)
    required=["start","tree_seen","log_picked","planks_crafted","sticks_crafted","table_crafted","table_placed","wood_pick","cobble_wood_pick","stone_pick","furnace_crafted","furnace_placed","deep_coal","deep_raw_iron","heat_loaded","native_output_observed","iron_ingots_taken","iron_pick_crafted","iron_pick_equipped"]
    missing=[k for k in required if k not in marks]
    if collected<3: missing.append("three_native_ingots")
    if deep_iron<3: missing.append("three_deep_raw_iron")
    if not issues and not missing:
        if last.get("event")!="SAMPLE" or last.get("after",{}).get("equipment",{}).get("MAINHAND",{}).get("item")!=IRON:missing.append("terminal_sample_mainhand_iron")
        if start_tick is None or any(w not in samples for w in range(start_tick+1,end+1)):missing.append("continuous_alive_samples")
    return {"status":"RG4_PHYSICAL_CHAIN_OBSERVED" if not issues and not missing else "RG4_EVIDENCE_REFUSED" if issues else "RG4_CHAIN_NOT_OBSERVED",
            "issues":issues,"missing":missing,"stages":marks,"actor":actor,"initial_y":start_y,"minimum_y":minimum_y,
            "deep_coal":deep_coal,"deep_raw_iron":deep_iron,"native_iron_ingots":collected,"samples":len(samples),
            "duration_world_ticks":None if start_tick is None else end-start_tick,
            "unattributed_inventory":unattributed,"provenance_incidents":provenance_incidents,"merges":ledger.merges,
            "scope":"physical witness only; not natural survival, release, canonical or performance certification"}

def read_records(path):
    records=[];errors=[]
    with path.open(encoding="utf-8",errors="strict") as f:
        for n,line in enumerate(f,1):
            if "SKYLYN_RG4_TRACE_ERROR" in line:errors.append(f"trace error at line {n}")
            if PREFIX in line:
                try:
                    e=json.loads(line.split(PREFIX,1)[1]);e["_line"]=n;records.append(e)
                except (ValueError,TypeError,AttributeError): errors.append(f"malformed trace line {n}")
    return records,errors

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--log",required=True,type=pathlib.Path);p.add_argument("--out",required=True,type=pathlib.Path)
    p.add_argument("--seed",type=int,default=19970823);p.add_argument("--initial-food",type=int,default=32)
    p.add_argument("--radius",type=int,default=64);p.add_argument("--max-ticks",type=int,default=48000)
    a=p.parse_args()
    if a.out.exists():p.error("output exists; never overwrite original audit")
    records,errors=read_records(a.log)
    result=analyze(records,a.seed,a.initial_food,a.radius,a.max_ticks)
    if errors:result["status"]="RG4_EVIDENCE_REFUSED";result["issues"].extend(errors)
    result["raw_sha256"]=hashlib.sha256(a.log.read_bytes()).hexdigest()
    result["event_count"]=len(records)
    result["plan"]={"seed":a.seed,"initial_food":a.initial_food,"radius":a.radius,"max_ticks":a.max_ticks,"depth":8,"ore_y":48}
    a.out.write_text(json.dumps(result,ensure_ascii=False,sort_keys=True,indent=2)+"\n",encoding="utf-8")
    print(result["status"],"missing=",result["missing"],"issues=",result["issues"])
    return 0 if result["status"]=="RG4_PHYSICAL_CHAIN_OBSERVED" else 2
if __name__=="__main__":sys.exit(main())
