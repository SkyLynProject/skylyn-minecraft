from __future__ import annotations
import unittest
from unittest.mock import patch
import tempfile
from pathlib import Path
import experiment as e

H="a"*64
def cost(block,ns=1000,witness="abc"):
    ls=[]
    for i in range(len(e.WORKLOADS)):
        name=e.WORKLOADS[(i+block)%len(e.WORKLOADS)]
        warm,n=e.COUNTS[name]
        ls.append("\t".join(map(str,["COST",name,warm,n,witness]+[ns]*7)))
    return "\n".join(ls+[f"COST_COMPLETE\t{block}"])+"\n"

def blocks(main=800,boundary=1050):
    result=[]
    for i in range(7):
        a=e.parse_cost(cost(i),i);b=e.parse_cost(cost(i,main),i)
        b["boundary_1"]["median_round_ns"]=boundary
        b["dynamic_24"]["median_round_ns"]=boundary
        result.append({"original":a,"candidate":b})
    return result

def baseline():
    ls=[]
    for name in e.BASE_CASES:
        ls.append("\t".join(map(str,["VECTOR",name,1,H,2,H,3,H])))
        if name in e.WORKLOADS[:2]:ls.append("TIMING\t"+name+"\t64\t2\t1\t3")
    return "\n".join(ls+["FRONTIER_BASELINE_COMPLETE\t12"])+"\n"

def edge():
    ls=[]
    for i,n in enumerate(e.EDGE_CASES):
        status="ConcurrentModificationException" if i==3 else "NullPointerException" if i in (6,7) else "RETURN"
        ls.append("\t".join(map(str,["EDGE",n,status,H,H,1 if i<5 or i==9 else 0])))
    return "\n".join(ls+["EDGE_COMPLETE\t10"])+"\n"

class Tests(unittest.TestCase):
    def test_cost_valid(self):
        self.assertEqual(e.parse_cost(cost(3),3)["sparse_24"]["median_round_ns"],1000)
    def test_cost_rotated(self):
        self.assertEqual(list(e.parse_cost(cost(1),1)),["dense_24","boundary_1","dynamic_24","sparse_24"])
    def test_cost_wrong_block(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(1),0)
    def test_cost_bad_sample_count(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(0).replace("\t2048\t256\t","\t512\t256\t",1),0)
    def test_cost_zero_time(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(0,0),0)
    def test_cost_missing_round(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(0).replace("\t1000","",1),0)
    def test_cost_trailing_output(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(0)+"extra\n",0)
    def test_cost_invalid_witness(self):
        with self.assertRaises(ValueError):e.parse_cost(cost(0,witness="oops"),0)
    def test_gate_inclusive(self):
        self.assertTrue(e.verdict(blocks())["all_cost_gates_pass"])
    def test_gate_main_fail(self):
        self.assertFalse(e.verdict(blocks(main=801))["all_cost_gates_pass"])
    def test_gate_boundary_fail(self):
        self.assertFalse(e.verdict(blocks(boundary=1051))["all_cost_gates_pass"])
    def test_gate_direction_fail(self):
        b=blocks(main=500)
        for i in range(3):b[i]["candidate"]["dense_24"]["median_round_ns"]=1000
        v=e.verdict(b)
        self.assertEqual(v["workloads"]["dense_24"]["candidate_faster_pairs"],4)
        self.assertFalse(v["all_cost_gates_pass"])
    def test_pair_ratio_median_not_ratio_of_pooled(self):
        b=blocks(main=600)
        b[0]["original"]["sparse_24"]["median_round_ns"]=1_000_000
        b[0]["candidate"]["sparse_24"]["median_round_ns"]=10_000_000
        self.assertEqual(e.verdict(b)["workloads"]["sparse_24"]["median_paired_ratio"],.6)
    def test_wrong_witness(self):
        b=blocks();b[2]["candidate"]["dense_24"]["witness"]="def"
        with self.assertRaises(ValueError):e.verdict(b)
    def test_missing_pair(self):
        with self.assertRaises(ValueError):e.verdict(blocks()[:-1])
    def test_order(self):
        self.assertEqual([e.order(i)[0] for i in range(7)],["original","candidate","original","candidate","original","candidate","original"])
    def test_baseline_valid(self):
        self.assertRegex(e.baseline_rows(baseline()),r"^[0-9a-f]{64}$")
    def test_baseline_missing(self):
        with self.assertRaises(ValueError):e.baseline_rows(baseline().replace("FRONTIER_BASELINE_COMPLETE\t12\n",""))
    def test_baseline_vector_mismatch(self):
        self.assertNotEqual(e.baseline_rows(baseline()),e.baseline_rows(baseline().replace(H,"b"*64,1)))
    def test_edge_valid(self):
        self.assertRegex(e.edge_rows(edge()),r"^[0-9a-f]{64}$")
    def test_edge_unexercised(self):
        with self.assertRaises(ValueError):e.edge_rows(edge().replace(H+"\t1\n",H+"\t0\n",1))
    def test_edge_exception_changed(self):
        with self.assertRaises(ValueError):e.edge_rows(edge().replace("ConcurrentModificationException","RETURN"))
    def test_dirty(self):
        with patch.object(e,"git",return_value=b"M file"):
            with self.assertRaisesRegex(ValueError,"dirty"):e.source_lock()
    def test_wrong_parent(self):
        with patch.object(e,"git",side_effect=[b"",e.TREE.encode(),b"wrong"]):
            with self.assertRaisesRegex(ValueError,"direct child"):e.source_lock()
    def test_scope(self):
        with patch.object(e,"git",side_effect=[b"",e.TREE.encode(),e.BASE.encode(),b"M\0other.java\0"]):
            with self.assertRaisesRegex(ValueError,"scope"):e.source_lock()
if __name__=="__main__":unittest.main()
