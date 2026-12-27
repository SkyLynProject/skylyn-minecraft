#!/usr/bin/env python3
"""Offline, read-only berry/wheat audit of a stopped Minecraft 1.21.1 Overworld.
No world loading or generation. Missing/corrupt/unsupported storage is UNKNOWN.
Saved final world is not proof of initial world or runtime visibility/reachability.
"""
import argparse
from collections import Counter
import hashlib
import json
import math
from pathlib import Path
import re
import struct
import zlib

from s01_field_review import load
from server_research import EVENT
from state_evidence import parse as parse_state

MAX_NBT=64*1024*1024
TARGETS={"minecraft:sweet_berry_bush","minecraft:wheat"}
YMIN,YMAX=-64,319
RADIUS,BELOW,ABOVE=24,96,12

class Unknown(ValueError):
    pass

# Minimal bounded Java NBT reader; block states use a non-spanning packed long array.
class NBT:
    def __init__(self,data):
        self.buf=memoryview(data);self.i=0
    def take(self,n):
        if n<0 or self.i+n>len(self.buf):raise Unknown("truncated NBT")
        v=self.buf[self.i:self.i+n];self.i+=n;return v
    def scalar(self,fmt):
        return struct.unpack(">"+fmt,self.take(struct.calcsize(">"+fmt)))[0]
    def text(self):
        return bytes(self.take(self.scalar("H"))).decode("utf-8",errors="replace")
    def count(self):
        n=self.scalar("i")
        if n<0 or n>MAX_NBT:raise Unknown("NBT array length")
        return n
    def payload(self,t,depth=0):
        if depth>64:raise Unknown("NBT depth")
        scalars={1:"b",2:"h",3:"i",4:"q",5:"f",6:"d"}
        if t in scalars:return self.scalar(scalars[t])
        if t==7:return bytes(self.take(self.count()))
        if t==8:return self.text()
        if t==9:
            k=self.scalar("B");n=self.count()
            if n and k==0:raise Unknown("nonempty END list")
            if n>1_000_000:raise Unknown("NBT list too large")
            return [self.payload(k,depth+1) for _ in range(n)]
        if t==10:
            out={}
            while (k:=self.scalar("B"))!=0:
                name=self.text()
                if name in out:raise Unknown("duplicate NBT key")
                out[name]=self.payload(k,depth+1)
            return out
        if t in (11,12):
            n=self.count();fmt="i" if t==11 else "q"
            return tuple(x[0] for x in struct.iter_unpack(">"+fmt,self.take(n*struct.calcsize(">"+fmt))))
        raise Unknown(f"unsupported NBT tag {t}")
    def root(self):
        if self.scalar("B")!=10:raise Unknown("not compound root")
        self.text()
        v=self.payload(10)
        if self.i!=len(self.buf):raise Unknown("trailing NBT bytes")
        return v

def decompress(data,kind):
    if kind==3:
        if len(data)>MAX_NBT:raise Unknown("NBT too large")
        return data
    if kind not in (1,2):raise Unknown(f"unsupported compression {kind}")
    d=zlib.decompressobj(31 if kind==1 else 15)
    raw=d.decompress(data,MAX_NBT+1)
    if len(raw)>MAX_NBT or not d.eof or d.unused_data:raise Unknown("unsupported/truncated/oversize compressed NBT")
    return raw

def read_chunk(region,cx,cz):
    file=region/f"r.{cx//32}.{cz//32}.mca"
    if not file.is_file():raise Unknown("region missing")
    with file.open("rb") as f:
        idx=(cx%32)+(cz%32)*32
        f.seek(4*idx);location=f.read(4)
        if len(location)!=4:raise Unknown("region header short")
        offset=int.from_bytes(location[:3],"big");sectors=location[3]
        if offset==0 and sectors==0:raise Unknown("chunk missing")
        if offset<2 or not sectors or (offset+sectors)*4096>file.stat().st_size:
            raise Unknown("bad region sector range")
        f.seek(offset*4096)
        size=int.from_bytes(f.read(4),"big")
        if not 1<size<=sectors*4096-4:raise Unknown("bad chunk length")
        mode=f.read(1)
        if len(mode)!=1 or mode[0]&128:raise Unknown("external chunk payload unsupported")
        data=f.read(size-1)
        if len(data)!=size-1:raise Unknown("chunk short")
    c=NBT(decompress(data,mode[0])).root()
    if c.get("xPos")!=cx or c.get("zPos")!=cz:raise Unknown("chunk coordinate mismatch")
    if c.get("Status") not in ("full","minecraft:full"):raise Unknown("chunk not full")
    if not isinstance(c.get("sections"),list):raise Unknown("missing modern sections")
    return c

def section_hits(s,cx,cz):
    sy=s["Y"];bs=s.get("block_states")
    if not isinstance(bs,dict):raise Unknown("section block_states absent")
    pal=bs.get("palette")
    if not isinstance(pal,list) or not 1<=len(pal)<=4096:
        raise Unknown("bad block palette")
    if any(not isinstance(p,dict) or not isinstance(p.get("Name"),str) for p in pal):
        raise Unknown("bad palette entry")
    wants={i:p for i,p in enumerate(pal) if p["Name"] in TARGETS}
    data=bs.get("data")
    if len(pal)==1:
        if data not in (None,()):raise Unknown("unexpected single-palette payload")
        if not wants:return []
        indices=(0 for _ in range(4096))
    else:
        bits=max(4,(len(pal)-1).bit_length())
        per=64//bits;mask=(1<<bits)-1
        if not isinstance(data,tuple) or len(data)!=(4096+per-1)//per:
            raise Unknown("bad non-spanning palette payload length")
        indices=((data[i//per]>>((i%per)*bits))&mask for i in range(4096))
    out=[]
    for i,key in enumerate(indices):
        if not 0<=key<len(pal):raise Unknown("palette index outside palette")
        if key not in wants:continue
        p=wants[key];age=p.get("Properties",{}).get("age")
        if age not in tuple(str(x) for x in range(4 if p["Name"].endswith("berry_bush") else 8)):
            raise Unknown("target crop age missing/invalid")
        out.append({"pos":[cx*16+i%16,sy*16+i//256,cz*16+(i//16)%16],
                    "block":p["Name"],"age":int(age)})
    return out

def inside(pos,home):
    x,y,z=pos;hx,hy,hz=home
    return abs(x-hx)<=RADIUS and abs(z-hz)<=RADIUS and hy-BELOW<=y<=hy+ABOVE

def sections_for_home(home):
    x,y,z=home
    return {(cx,cz,sy) for cx in range((x-RADIUS)//16,(x+RADIUS)//16+1)
            for cz in range((z-RADIUS)//16,(z+RADIUS)//16+1)
            for sy in range(max(YMIN,y-BELOW)//16,min(YMAX,y+ABOVE)//16+1)}

def geometry(h):
    return set().union(*(sections_for_home(p) for p in h.values()))

def extract_context(run,candidate):
    m=candidate["measurement"]
    if (candidate["sha256"]!=run["sha256"] or candidate["evidence_error_count"]!=0
            or m["world_clock_mismatch_count"]!=0 or not candidate["death_free"]
            or m["baseline_line"]!=run["baseline_line"]
            or run["perf_boundaries"].get(m["server_end"])!=m["final_perf_line"]
            or m["server_start"]!=run["server_start"]
            or m["world_start"]!=run["world_start"]
            or m["server_end"]-m["server_start"]!=24000
            or m["world_end_expected"]-m["world_start"]!=24000
            or candidate["marker"]!=run["marker"]
            or run["marker"].get("dimension")!="minecraft:overworld"):
        raise ValueError("field review does not qualify this exact log")
    homes={};snapshots={}
    for n,line in enumerate(run["lines"],1):
        if n<=m["baseline_line"]:
            h=EVENT.search(line)
            if h and h[2] in run["ids"] and h[5]=="REGISTER":
                p=re.match(r"(-?\d+),\s*(-?\d+),\s*(-?\d+)\s+",h[6])
                if (not p or "zone=24x(+12/-96)" not in h[6] or h[2] in homes):
                    raise ValueError("registration/home contract differs")
                homes[h[2]]=tuple(map(int,p.groups()))
        if "SKYLYN_STATE " in line:
            s=parse_state(line);t=s["server_tick"]
            if m["server_start"]<=t<=m["server_end"]:
                if (t in snapshots or {a["id"] for a in s["actors"]}!=run["ids"]
                        or any(a["dimension"]!="minecraft:overworld" or not a["alive"] or not a["lease_live"]
                               or a["world_tick"]!=m["world_start"]+t-m["server_start"] for a in s["actors"])):
                    raise ValueError("incomplete snapshot identity")
                snapshots[t]=s
    if set(homes)!=run["ids"] or len(homes)!=16 or len(snapshots)!=candidate["state_samples"] or set(snapshots)!=set(range(m["server_start"],m["server_end"]+1,100)):
        raise ValueError("registration or sample coverage incomplete")
    points=[(a["id"],t,a["pos"]) for t,s in sorted(snapshots.items()) for a in s["actors"]]
    return homes,points

def scan(region,homes,origin,halo,points):
    required=geometry(homes)
    x,_,z=origin
    chunks={(a,b) for a in range((x-halo)//16,(x+halo)//16+1)
                 for b in range((z-halo)//16,(z+halo)//16+1)}
    chunks|={(cx,cz) for cx,cz,sy in required}
    good=set();unknown=[];hits=[];versions=set();files={}
    for cx,cz in sorted(chunks):
        path=region/f"r.{cx//32}.{cz//32}.mca"
        if path not in files:
            files[path]=(path.stat().st_size,path.stat().st_mtime_ns) if path.is_file() else None
        try:
            c=read_chunk(region,cx,cz);versions.add(c.get("DataVersion"))
            ss={}
            for s in c["sections"]:
                sy=s["Y"]
                if not isinstance(sy,int) or sy in ss:raise Unknown("bad/duplicate section Y")
                ss[sy]=s
        except (OSError,ValueError,KeyError,TypeError,OverflowError,zlib.error) as ex:
            unknown.append({"chunk":[cx,cz],"reason":str(ex)});continue
        for sy in range(YMIN//16,YMAX//16+1):
            if sy not in ss:
                if (cx,cz,sy) in required:
                    unknown.append({"section":[cx,cz,sy],"reason":"section missing"})
                continue
            try:
                rows=section_hits(ss[sy],cx,cz);good.add((cx,cz,sy))
            except (ValueError,KeyError,TypeError,OverflowError) as ex:
                unknown.append({"section":[cx,cz,sy],"reason":str(ex)});continue
            for r in rows:
                p=r["pos"];ids=sorted(a for a,h in homes.items() if inside(p,h))
                if not ids and (abs(p[0]-x)>halo or abs(p[2]-z)>halo):continue
                r["authorized_actor_ids"]=ids
                r["scope"]="IN_HOME_BOX_UNION" if ids else "SAVED_HALO_OUTSIDE_HOME_BOX_UNION"
                r["mature"]=r["age"]>=(2 if r["block"].endswith("berry_bush") else 7)
                # Snapshot proximity is just a lead: no claim of eye LOS or reachable stand.
                near=[(sum((v-f)**2 for v,f in zip(p,a)),actor,t) for actor,t,a in points if actor in ids]
                if near:
                    d,actor,t=min(near)
                    r["nearest_authorized_actor_sample"]={"feet_distance_to_block_corner":round(math.sqrt(d),3),
                        "actor":actor,"server_tick":t}
                else:r["nearest_authorized_actor_sample"]=None
                hits.append(r)
    for p,s in files.items():
        now=(p.stat().st_size,p.stat().st_mtime_ns) if p.is_file() else None
        if now!=s:raise ValueError(f"region changed during read: {p}")
    counts=Counter((r["scope"],r["block"],"mature" if r["mature"] else "immature") for r in hits)
    in_mature=sum(1 for r in hits if r["scope"]=="IN_HOME_BOX_UNION" and r["block"].endswith("berry_bush") and r["mature"])
    complete=required<=good
    label=("MATURE_BERRY_PRESENT_IN_SAVED_SCOPE" if in_mature else
           "NO_MATURE_BERRY_IN_COMPLETE_SAVED_SCOPE" if complete else "UNKNOWN_IN_SAVED_SCOPE")
    return {"mode":"POST_RUN_SAVED_WORLD_DIAGNOSTIC_NOT_ACCEPTANCE",
            "status":label,"scope_required_sections":len(required),"scope_read_sections":len(required&good),
            "scope_coverage_complete":complete,
            "scope_missing_sections":[list(s) for s in sorted(required-good)],
            "saved_halo_chunks_requested":len(chunks),"read_sections_all":len(good),
            "data_versions":sorted(versions,key=str),
            "mature_berry_in_scope_observed_count":in_mature,
            "mature_berry_in_scope_exact_count":in_mature if complete else None,
            "counts":[{"scope":k[0],"block":k[1],"maturity":k[2],"observed_count":v} for k,v in sorted(counts.items())],
            "source_positions":hits,"unknown_storage":unknown,
            "limitations":["Post-run saved world, not initial world. No runtime chunk-loading/visibility/reach proof.",
                "Home boxes are authorization upper bound, not legal or reachable cell proof.",
                "Halo coverage can be partial; unobserved chunks never count as zero.",
                "Berry bushes and wheat only; no inference on edible drops, livestock, apples or external resources.",
                "Missing block states, unsupported compression and partial chunks remain unknown.",
                "Feet-to-corner sample distance does not establish line of sight."]}

def settings(rows):
    return dict(x.split("=",1) for x in rows if "=" in x)

def main(argv=None):
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--run-dir",type=Path,required=True)
    ap.add_argument("--field-review",type=Path,required=True)
    ap.add_argument("--halo",type=int,default=64,choices=range(32,129))
    ap.add_argument("--output",type=Path,required=True)
    ap.add_argument("--stopped-world",action="store_true",required=True,
                    help="Assert the original world has been stopped and not restarted")
    a=ap.parse_args(argv)
    try:
        if a.output.exists():raise ValueError("output already exists")
        manifest=json.loads((a.run_dir/"manifest.json").read_text(encoding="utf-8"))
        c=json.loads(a.field_review.read_text(encoding="utf-8"))["candidate"]
        if (manifest.get("actors")!=16 or manifest.get("profile")!="full" or manifest.get("work_radius")!=24
                or manifest.get("origin_mode")!="world_spawn" or manifest.get("planned_ticks")!=24000):
            raise ValueError("not prior canonical 16x24k full run")
        world_settings=settings(manifest["world_settings"])
        level=world_settings.get("level-name","world")
        if not re.fullmatch(r"[A-Za-z0-9_-]+",level):raise ValueError("unsafe level name")
        world=Path(manifest["server"])/level
        # Do not materialize or start a missing saved world.
        if not (world/"region").is_dir():raise ValueError(f"original stopped world not accessible: {world}")
        if a.output.resolve().is_relative_to(world.resolve()):raise ValueError("output must be outside world")
        level_file=world/"level.dat";meta=level_file.read_bytes()
        w=NBT(decompress(meta,1)).root()["Data"]
        seed=w["WorldGenSettings"]["seed"]
        if str(seed)!=world_settings.get("level-seed") or seed!=19970823:
            raise ValueError("saved world seed/manifest mismatch")
        end=c["measurement"]["world_end_expected"]
        if not end<=w["Time"]<=end+1000:
            raise ValueError("saved world time not near experiment end; possible unrelated/restarted save")
        run=load(a.run_dir/"measurement.log");homes,points=extract_context(run,c)
        origin=c["marker"]["origin_xyz"]
        if list(manifest["origin"])!=[origin[0],origin[2]]:raise ValueError("origin mismatch")
        result=scan(world/"region",homes,origin,a.halo,points)
        if level_file.read_bytes()!=meta:raise ValueError("level.dat changed during read")
        result.update({"source_sha256":run["sha256"],"world":str(world),"seed":seed,
                       "saved_world_time":w["Time"],"measured_world_end_expected":end,
                       "world_origin":origin,"halo":a.halo,"actor_homes":homes,
                       "actor_state_samples":len(points),"level_dat_sha256":hashlib.sha256(meta).hexdigest()})
        a.output.parent.mkdir(parents=True,exist_ok=True)
        with a.output.open("x",encoding="utf-8") as f:
            json.dump(result,f,ensure_ascii=False,indent=2);f.write("\n")
        print(json.dumps({k:result[k] for k in ("status","scope_required_sections","scope_read_sections","scope_coverage_complete",
                                               "mature_berry_in_scope_observed_count","mature_berry_in_scope_exact_count","counts")},ensure_ascii=False))
        return 0 if result["scope_coverage_complete"] else 2
    except (OSError,ValueError,KeyError,TypeError,OverflowError,zlib.error) as ex:
        print("SOURCE AUDIT BLOCKED:",ex);return 2

if __name__=="__main__":
    raise SystemExit(main())
