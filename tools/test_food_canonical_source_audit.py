import json
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
import zlib

import food_canonical_source_audit as audit

AIR={"Name":"minecraft:air"}
BERRY={"Name":"minecraft:sweet_berry_bush","Properties":{"age":"3"}}
WHEAT={"Name":"minecraft:wheat","Properties":{"age":"2"}}

def packed(*entries):
    data=[0]*256
    for idx,value in entries:
        data[idx//16]|=value<<((idx%16)*4)
    return tuple(x if x<2**63 else x-2**64 for x in data)

def section(y,palette=(AIR,),data=None):
    bs={"palette":list(palette)}
    if data is not None:bs["data"]=data
    return {"Y":y,"block_states":bs}

def text(s):
    b=s.encode("utf-8")
    return struct.pack(">H",len(b))+b

def payload(value):
    if isinstance(value,str):return 8,text(value)
    if isinstance(value,int):return 3,struct.pack(">i",value)
    if isinstance(value,dict):
        data=b""
        for k,v in value.items():
            t,b=payload(v);data+=bytes([t])+text(k)+b
        return 10,data+b"\x00"
    if isinstance(value,list):
        items=[payload(v) for v in value]
        t=items[0][0] if items else 0
        assert all(k==t for k,_ in items)
        return 9,bytes([t])+struct.pack(">i",len(items))+b"".join(b for _,b in items)
    if isinstance(value,tuple):
        return 12,struct.pack(">i",len(value))+b"".join(struct.pack(">q",i) for i in value)
    raise AssertionError(value)

class Tests(unittest.TestCase):
    def test_non_spanning_index_and_negative_coordinates(self):
        s=section(3,[AIR,BERRY,WHEAT],packed((4095,1),(256+2*16+7,2)))
        rows=audit.section_hits(s,-1,18)
        self.assertEqual(rows,[{"pos":[-9,49,290],"block":WHEAT["Name"],"age":2},
                               {"pos":[-1,63,303],"block":BERRY["Name"],"age":3}])

    def test_single_palette_and_bad_palette(self):
        self.assertEqual(audit.section_hits(section(0),0,0),[])
        with self.assertRaises(audit.Unknown):
            audit.section_hits(section(0,[AIR,BERRY],(0,)),0,0)
        with self.assertRaises(audit.Unknown):
            audit.section_hits(section(0,[AIR,BERRY],packed((20,3))),0,0)

    def test_region_negative_and_corrupt(self):
        with tempfile.TemporaryDirectory() as d:
            r=Path(d);cx,cz=-1,18
            c={"xPos":cx,"zPos":cz,"DataVersion":3955,"Status":"minecraft:full",
               "sections":[section(3,[AIR,BERRY],packed((123,1)))]}
            raw=b"\x0a"+text("")+payload(c)[1]
            data=zlib.compress(raw);header=bytearray(8192);idx=(cx%32)+(cz%32)*32
            header[idx*4:idx*4+4]=b"\x00\x00\x02\x01"
            body=struct.pack(">I",len(data)+1)+b"\x02"+data
            f=r/"r.-1.0.mca";f.write_bytes(header+body+b"\x00"*(4096-len(body)))
            chunk=audit.read_chunk(r,cx,cz)
            self.assertEqual(chunk,c)
            with self.assertRaises(audit.Unknown):audit.read_chunk(r,cx-1,cz)
            bad=bytearray(f.read_bytes());bad[8196]=0x82;f.write_bytes(bad)
            with self.assertRaises(audit.Unknown):audit.read_chunk(r,cx,cz)

    def test_scope_boundaries(self):
        h=(0,64,288)
        for p in [(24,76,312),(-24,-32,264)]:
            self.assertTrue(audit.inside(p,h))
        for p in [(25,64,288),(0,77,288),(0,-33,288),(0,64,313)]:
            self.assertFalse(audit.inside(p,h))

    def test_positive_partial_and_complete_zero(self):
        with tempfile.TemporaryDirectory() as d:
            r=Path(d);homes={"actor":(0,64,0)}
            def empty(region,cx,cz):
                return {"DataVersion":3955,"sections":[section(y) for y in range(-4,20)]}
            with patch.object(audit,"read_chunk",side_effect=empty):
                out=audit.scan(r,homes,(0,64,0),32,[])
                self.assertTrue(out["scope_coverage_complete"])
                self.assertEqual(out["mature_berry_in_scope_exact_count"],0)
                self.assertEqual(out["status"],"NO_MATURE_BERRY_IN_COMPLETE_SAVED_SCOPE")
            def partial(region,cx,cz):
                if (cx,cz)==(0,0):
                    return {"DataVersion":3955,"sections":[section(4,[AIR,BERRY],packed((1,1)))]}
                raise audit.Unknown("absent")
            with patch.object(audit,"read_chunk",side_effect=partial):
                out=audit.scan(r,homes,(0,64,0),32,[("actor",200,(1,64,0))])
                self.assertEqual(out["mature_berry_in_scope_observed_count"],1)
                self.assertIsNone(out["mature_berry_in_scope_exact_count"])
                self.assertEqual(out["status"],"MATURE_BERRY_PRESENT_IN_SAVED_SCOPE")
                self.assertEqual(out["source_positions"][0]["nearest_authorized_actor_sample"]["feet_distance_to_block_corner"],0)
            with patch.object(audit,"read_chunk",side_effect=audit.Unknown("absent")):
                out=audit.scan(r,homes,(0,64,0),32,[])
                self.assertEqual(out["status"],"UNKNOWN_IN_SAVED_SCOPE")
                self.assertIsNone(out["mature_berry_in_scope_exact_count"])

    def test_context_reconciles_full_population_and_clock(self):
        ids={f"{i:032x}" for i in range(16)}
        marker={"dimension":"minecraft:overworld"}
        lines=[f"SKYLYN_WORK tick=100 actor={a} task=none mission=none event=REGISTER pos={i}, 64, 288 group=g zone=24x(+12/-96) profile=FULL" for i,a in enumerate(sorted(ids))]
        for t in range(200,24201,100):
            actors=[{"id":a,"pos":[0,64,288],"dimension":"minecraft:overworld","alive":True,"lease_live":True,"world_tick":t} for a in sorted(ids)]
            lines.append("SKYLYN_STATE "+json.dumps({"server_tick":t,"actors":actors}))
        m={"server_start":200,"server_end":24200,"world_start":200,"world_end_expected":24200,
           "baseline_line":17,"final_perf_line":258,"world_clock_mismatch_count":0}
        run={"ids":ids,"marker":marker,"sha256":"x","baseline_line":17,"perf_boundaries":{24200:258},
             "server_start":200,"world_start":200,"lines":lines}
        c={"measurement":m,"sha256":"x","marker":marker,"death_free":True,"state_samples":241,"evidence_error_count":0}
        with patch.object(audit,"parse_state",side_effect=lambda line:json.loads(line.split("SKYLYN_STATE ")[1])):
            homes,points=audit.extract_context(run,c)
            self.assertEqual(len(homes),16);self.assertEqual(len(points),3856)
            c["sha256"]="wrong"
            with self.assertRaises(ValueError):audit.extract_context(run,c)

if __name__=="__main__":unittest.main()
