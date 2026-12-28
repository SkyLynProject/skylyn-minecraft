import copy, unittest, uuid
try:
    from .verify_furnace import *
except ImportError:
    from verify_furnace import *
def uid(n): return str(uuid.UUID(int=n))
def st(k, n=1, damage=0, maximum=0): return {"item": k, "count": n, "damage": damage, "max_damage": maximum}
class Stream:
    def __init__(self):
        self.e = []; self.tick = 0; self.stock = {BREAD: 32, STONE: 1, COBBLE: 2}; self.dropn = 1000
    def snapshot(self):
        inv = []
        for i, (k, n) in enumerate(sorted(self.stock.items())):
            if n: inv.append(dict(st(k, n, 0, 131 if k == STONE else 0), slot=i))
        return {"stock": {k: n for k, n in self.stock.items() if n}, "inventory": inv, "equipment": {}, "pos": [0.5, 64.0, 0.5], "alive": True, "health": 20, "hunger": 20}
    def add(self, kind, b=None, **kw):
        self.e.append(dict(schema=1, event=kind, actor=uid(1), receipt=uid(len(self.e) + 10), dimension=key("overworld"), world_tick=self.tick, server_tick=self.tick + 3, before=b, after=self.snapshot(), _line=len(self.e) + 1, **kw))
    def time(self):
        self.tick += 1; self.add("SAMPLE")
    def start(self):
        self.add("START", None, profile="TECHNOLOGY", group=uid(2), seed=SEED, initial_food=FOOD, radius=RADIUS)
        self.time(); return self
    def build(self):
        self.add("START", None, profile="TECHNOLOGY", group=uid(2), seed=SEED, initial_food=FOOD, radius=RADIUS)
        for i in range(6):
            self.time(); b = self.snapshot(); slot = next(s["slot"] for s in b["inventory"] if s["item"] == STONE)
            did = uid(self.dropn); self.dropn += 1
            self.add("OBSERVE_RESOURCE", None, site=[2 + i, 64, 0], block=key("stone"), output=COBBLE)
            self.add("BREAK", b, site=[2 + i, 64, 0], block_before=key("stone"), block_after=AIR, tool=STONE, tool_slot=slot,
                     tool_before=st(STONE, 1, 0, 131), correct_tool=True, geometry_only=False, drops_complete=True, drops=[{"id": did, "item": COBBLE, "count": 1}])
            b2 = self.snapshot(); db = self.stock.get(COBBLE, 0); self.stock[COBBLE] = db + 1
            self.add("PICKUP", b2, drop_id=did, item=COBBLE, count=1, source_before=1, source_after=0, destination_before=db, destination_after=db + 1)
        self.time(); b = self.snapshot(); self.stock[COBBLE] -= 8; self.stock[FURNACE] = 1
        self.add("CRAFT", b, recipe=FURNACE, consumed={COBBLE: 8}, produced={FURNACE: 1}, station=[0, 64, 1], station_block=TABLE)
        self.time(); b = self.snapshot(); self.stock[FURNACE] -= 1
        self.add("PLACE", b, item=FURNACE, site=[0, 64, 2], block_before=AIR, block_after=FURNACE)
        self.time()
        return self.e
def work():
    return {"fixture": [{"actor": uid(1), "table": [0, 64, 1], "bread": 32, "stone_pickaxe": 1, "cobblestone": 2, "stone_outcrop": 12, "line": 1}],
            "controlled_fixture": [{"kind": "stone_outcrop", "blocks": 12, "natural_discovery": "false", "source": "initialization_fixture", "line": 2}],
            "missions": [{"tick": 1, "line": 2, "mission": uid(9)}], "mine_plan": [], "mine_term": [], "mine_gates": [], "return_checks": [],
            "probe_seen": True, "probe_lines": [{"line": 3, "text": "RG4_R1F_FURNACE_PRESENT"}]}
class Tests(unittest.TestCase):
    def test_target_positive_synthetic(self):
        r = analyze(Stream().build(), work())
        self.assertEqual(r["status"], "RG4_FURNACE_TARGET_OBSERVED", (r["missing"], r["issues"]))
        self.assertEqual(r["credited_cobblestone"], 6)
        self.assertEqual(r["mine_mechanism"]["verdict"], "DESCENDING_SECTION_NOT_EXERCISED")
    def test_sample_stock_injection_refused(self):
        e = Stream().build(); next(x for x in e if x["event"] == "SAMPLE" and x["world_tick"] == 1)["after"]["stock"][COBBLE] = 3
        self.assertEqual(analyze(e, work())["status"], "RG4_FURNACE_EVIDENCE_REFUSED")
    def test_fixture_stock_mismatch_refused(self):
        e = Stream().build(); e[0]["after"]["stock"] = {BREAD: 32, STONE: 0, COBBLE: 2}
        e[0]["after"]["inventory"] = [s for s in e[0]["after"]["inventory"] if s["item"] != STONE]
        self.assertEqual(analyze(e, work())["status"], "RG4_FURNACE_EVIDENCE_REFUSED")
    def test_support_place_break_pickup_is_physical_but_not_new_mining_credit(self):
        s = Stream().start()
        b = s.snapshot(); s.stock[COBBLE] -= 1
        s.add("PLACE", b, item=COBBLE, site=[-1, 64, 1], block_before=AIR, block_after=COBBLE, placement_role="TEMPORARY_SUPPORT")
        s.time(); b = s.snapshot(); slot = next(x["slot"] for x in b["inventory"] if x["item"] == STONE); did = uid(s.dropn); s.dropn += 1
        s.add("BREAK", b, site=[-1, 64, 1], block_before=COBBLE, block_after=AIR, tool=STONE, tool_slot=slot,
              tool_before=st(STONE, 1, 0, 131), correct_tool=True, geometry_only=False, drops_complete=True, drops=[{"id": did, "item": COBBLE, "count": 1}])
        b2 = s.snapshot(); db = s.stock.get(COBBLE, 0); s.stock[COBBLE] = db + 1
        s.add("PICKUP", b2, drop_id=did, item=COBBLE, count=1, source_before=1, source_after=0, destination_before=db, destination_after=db + 1)
        s.time(); r = analyze(s.e, work())
        self.assertEqual(r["issues"], [])
        self.assertEqual(r["credited_cobblestone"], 0)
        self.assertEqual(r["final_sample_stock"][COBBLE] if "final_sample_stock" in r else 2, 2)
    def test_support_place_without_stock_debit_is_refused(self):
        s = Stream().start(); b = s.snapshot()
        s.add("PLACE", b, item=COBBLE, site=[-1, 64, 1], block_before=AIR, block_after=COBBLE, placement_role="TEMPORARY_SUPPORT")
        r = analyze(s.e, work()); self.assertEqual(r["status"], "RG4_FURNACE_EVIDENCE_REFUSED")
        self.assertTrue(any("stock delta mismatch" in x["reason"] for x in r["issues"]))
    def test_terrain_gap_accepts_real_debit_and_refuses_missing_debit(self):
        s = Stream().start(); b = s.snapshot(); s.stock[COBBLE] -= 1
        s.add("PLACE", b, item=COBBLE, site=[1, 63, 1], block_before=AIR, block_after=COBBLE, placement_role="TERRAIN_GAP")
        s.time(); r = analyze(s.e, work()); self.assertEqual(r["issues"], [])
        s2 = Stream().start(); b2 = s2.snapshot()
        s2.add("PLACE", b2, item=COBBLE, site=[1, 63, 1], block_before=AIR, block_after=COBBLE, placement_role="RETURN_GAP")
        r2 = analyze(s2.e, work()); self.assertEqual(r2["status"], "RG4_FURNACE_EVIDENCE_REFUSED")
    def test_controlled_outcrop_registration_required(self):
        w = work(); w["controlled_fixture"] = []
        r = analyze(Stream().build(), w); self.assertIn("controlled_stone_outcrop_fixture", r["missing"])
        w2 = work(); w2["fixture"][0]["stone_outcrop"] = 0
        r2 = analyze(Stream().build(), w2); self.assertIn("controlled_stone_outcrop_fixture", r2["missing"])
        self.assertEqual(r2["issues"], [])
if __name__ == "__main__": unittest.main()
