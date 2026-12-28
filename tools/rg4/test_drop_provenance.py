import unittest
try:
    from .drop_provenance import DropLedger
except ImportError:
    from drop_provenance import DropLedger

COBBLE = "minecraft:cobblestone"
DEEP = "minecraft:deepslate_iron_ore"
SHALLOW = "minecraft:iron_ore"
def uid(n):
    return "00000000-0000-0000-0000-%012d" % n

class Tests(unittest.TestCase):
    def ledger_with(self, *drops):
        l = DropLedger()
        for did, item, count in drops:
            ok, why = l.register_drop(did, item, count, tick=1)
            self.assertTrue(ok, why)
        return l

    def merge_event(self, source, target, item, moved, sb, sa, tb, ta, **extra):
        return {"source": source, "target": target, "item": item, "moved": moved,
                "source_before": sb, "source_after": sa, "target_before": tb, "target_after": ta,
                "tick": 5, "line": 6, **extra}

    def test_normal_single_pickup_passes(self):
        l = self.ledger_with((uid(1), COBBLE, 1))
        r = l.pickup(uid(1), COBBLE, 1, 1, 0, 0, 1, tick=10)
        self.assertEqual(r["status"], "CONFIRMED")
        self.assertEqual(r["source_credit"], 1)
        self.assertEqual(r["source_unknown"], 0)
        self.assertEqual(r["confirmed_by_origin"], {uid(1): 1})
        self.assertEqual(r["inventory_credit"], 1)
        self.assertTrue(r["inventory_confirmed"])
        self.assertEqual(l.incidents, [])

    def test_same_entity_partial_pickups_within_count(self):
        l = self.ledger_with((uid(2), COBBLE, 3))
        a = l.pickup(uid(2), COBBLE, 1, 3, 2, 0, 1, tick=10)
        b = l.pickup(uid(2), COBBLE, 1, 2, 1, 1, 2, tick=20)
        self.assertEqual((a["status"], b["status"]), ("CONFIRMED", "CONFIRMED"))
        self.assertEqual(a["confirmed_by_origin"], {uid(2): 1})
        self.assertEqual(b["confirmed_by_origin"], {uid(2): 1})
        self.assertEqual(a["source_credit"] + b["source_credit"], 2)
        self.assertEqual(l.entities[uid(2)]["credited_remaining"], 1)
        self.assertEqual(l.entities[uid(2)]["batches"], {uid(2): 1})
        self.assertEqual(l.incidents, [])

    def test_two_provenanced_entities_merge_then_full_pickup(self):
        l = self.ledger_with((uid(3), COBBLE, 1), (uid(4), COBBLE, 1))
        m = l.merge(self.merge_event(uid(3), uid(4), COBBLE, 1, 1, 0, 1, 2))
        self.assertEqual(m["status"], "ACCEPTED")
        self.assertEqual(m["credited_origins"], {uid(3): 1})
        self.assertEqual(l.entities[uid(4)]["batches"], {uid(4): 1, uid(3): 1})
        r = l.pickup(uid(4), COBBLE, 2, 2, 0, 0, 2, tick=10)
        self.assertEqual(r["status"], "CONFIRMED")
        self.assertEqual(r["source_credit"], 2)
        self.assertEqual(r["confirmed_by_origin"], {uid(4): 1, uid(3): 1})
        self.assertEqual(r["inventory_credit"], 2)
        self.assertTrue(l.entities[uid(3)]["depleted"])
        self.assertEqual(l.incidents, [])

    def test_quantity_increase_without_merge_only_credits_inventory(self):
        l = self.ledger_with((uid(5), COBBLE, 1))
        a = l.pickup(uid(5), COBBLE, 1, 2, 1, 0, 1, tick=10)
        self.assertEqual(a["status"], "PARTIAL_UNKNOWN")
        self.assertEqual(a["source_credit"], 0)
        self.assertEqual(a["source_unknown"], 1)
        self.assertEqual(a["confirmed_by_origin"], {})
        self.assertEqual(a["quantity_increase_unattributed"], 1)
        self.assertEqual(a["inventory_credit"], 1)
        self.assertTrue(a["inventory_confirmed"])
        b = l.pickup(uid(5), COBBLE, 1, 1, 0, 1, 2, tick=20)
        self.assertEqual(b["status"], "PARTIAL_UNKNOWN")
        self.assertEqual(b["source_credit"], 0)
        self.assertEqual(b["source_unknown"], 1)
        self.assertTrue(b["inventory_confirmed"])
        self.assertTrue(any(i["kind"] == "quantity_increase_unattributed" and i["increase"] == 1 for i in l.incidents))
        self.assertEqual(l.entities[uid(5)]["credited_remaining"], 0)
        self.assertEqual(l.entities[uid(5)]["unknown_remaining"], 0)
        self.assertEqual(l.entities[uid(5)]["observed_remaining"], 0)
        # With 2 credited units and one unknown growth unit, picking 2 of 3
        # conservatively proves exactly one unit from the origin batch.
        l2 = self.ledger_with((uid(6), COBBLE, 2))
        r = l2.pickup(uid(6), COBBLE, 2, 3, 1, 0, 2, tick=10)
        self.assertEqual(r["source_credit"], 1)
        self.assertEqual(r["source_unknown"], 1)
        self.assertEqual(r["confirmed_by_origin"], {uid(6): 1})
        self.assertEqual(r["quantity_increase_unattributed"], 1)

    def test_repeated_consumption_rejected(self):
        l = self.ledger_with((uid(7), COBBLE, 1))
        first = l.pickup(uid(7), COBBLE, 1, 1, 0, 0, 1, tick=10)
        self.assertEqual(first["status"], "CONFIRMED")
        second = l.pickup(uid(7), COBBLE, 1, 1, 0, 1, 2, tick=20)
        self.assertEqual(second["status"], "REJECTED")
        self.assertEqual(second["source_credit"], 0)
        self.assertIn("repeated consumption of depleted drop entity", second["reasons"])
        l2 = self.ledger_with((uid(8), COBBLE, 2))
        self.assertEqual(l2.pickup(uid(8), COBBLE, 2, 2, 0, 0, 2, tick=10)["status"], "CONFIRMED")
        self.assertEqual(l2.pickup(uid(8), COBBLE, 2, 2, 0, 2, 4, tick=20)["status"], "REJECTED")
        l3 = self.ledger_with((uid(9), COBBLE, 2))
        self.assertEqual(l3.pickup(uid(9), COBBLE, 3, 2, -1, 0, 3, tick=10)["status"], "REJECTED")
        self.assertEqual(l3.pickup(uid(9), COBBLE, 2, 2, 1, 0, 2, tick=10)["status"], "REJECTED")

    def test_wrong_item_or_component_merge_rejected(self):
        l = self.ledger_with((uid(10), COBBLE, 1), (uid(11), COBBLE, 1))
        base = self.merge_event(uid(10), uid(11), COBBLE, 1, 1, 0, 1, 2)
        self.assertEqual(l.merge({**base, "source_item": "minecraft:dirt", "target_item": "minecraft:dirt"})["status"], "REJECTED")
        self.assertEqual(l.merge({**base, "source_components": "{a}", "target_components": "{b}"})["status"], "REJECTED")
        self.assertEqual(l.merge({**base, "target_before": 2, "target_after": 3})["status"], "REJECTED")
        self.assertEqual(l.entities[uid(10)]["credited_remaining"], 1)
        self.assertEqual(l.entities[uid(11)]["credited_remaining"], 1)
        self.assertEqual(l.entities[uid(10)]["observed_remaining"], 1)
        self.assertEqual(l.entities[uid(11)]["observed_remaining"], 1)
        self.assertEqual(l.merge({**base, "source_components": "{}", "target_components": "{}"})["status"], "ACCEPTED")

    def test_mixed_deep_shallow_full_pickup_preserves_origins(self):
        l = self.ledger_with((uid(12), "minecraft:raw_iron", 1), (uid(13), "minecraft:raw_iron", 2))
        m = l.merge(self.merge_event(uid(12), uid(13), "minecraft:raw_iron", 1, 1, 0, 2, 3))
        self.assertEqual(m["status"], "ACCEPTED")
        self.assertEqual(l.entities[uid(13)]["batches"], {uid(13): 2, uid(12): 1})
        r = l.pickup(uid(13), "minecraft:raw_iron", 3, 3, 0, 0, 3, tick=10)
        self.assertEqual(r["status"], "CONFIRMED")
        self.assertEqual(r["confirmed_by_origin"], {uid(12): 1, uid(13): 2})
        self.assertEqual(r["source_credit"], 3)
        self.assertEqual(r["source_unknown"], 0)

    def test_mixed_origins_partial_pickup_withholds_source_and_retires_provenance(self):
        l = self.ledger_with((uid(14), "minecraft:raw_iron", 1), (uid(15), "minecraft:raw_iron", 2))
        self.assertEqual(l.merge(self.merge_event(uid(14), uid(15), "minecraft:raw_iron", 1, 1, 0, 2, 3))["status"], "ACCEPTED")
        a = l.pickup(uid(15), "minecraft:raw_iron", 1, 3, 2, 0, 1, tick=10)
        self.assertEqual(a["status"], "PARTIAL_UNKNOWN")
        self.assertEqual(a["source_credit"], 0)
        self.assertEqual(a["source_unknown"], 1)
        self.assertEqual(a["confirmed_by_origin"], {})
        self.assertEqual(a["inventory_credit"], 1)
        self.assertEqual(l.entities[uid(15)]["batches"], {})
        self.assertEqual(l.entities[uid(15)]["unknown_remaining"], 2)
        # Remaining provenance was retired conservatively; the second pickup cannot credit an origin.
        b = l.pickup(uid(15), "minecraft:raw_iron", 2, 2, 0, 1, 3, tick=20)
        self.assertEqual(b["status"], "PARTIAL_UNKNOWN")
        self.assertEqual(b["source_credit"], 0)
        self.assertEqual(b["source_unknown"], 2)

    def test_mixed_tool_origins_full_pickup_keeps_origins(self):
        l = self.ledger_with((uid(16), COBBLE, 1), (uid(17), COBBLE, 1))
        self.assertEqual(l.merge(self.merge_event(uid(16), uid(17), COBBLE, 1, 1, 0, 1, 2))["status"], "ACCEPTED")
        r = l.pickup(uid(17), COBBLE, 2, 2, 0, 0, 2, tick=10)
        self.assertEqual(r["confirmed_by_origin"], {uid(16): 1, uid(17): 1})
        self.assertEqual(r["status"], "CONFIRMED")

    def test_unknown_growth_then_decrease_withholds_source(self):
        l = self.ledger_with((uid(18), COBBLE, 2))
        a = l.pickup(uid(18), COBBLE, 2, 4, 2, 0, 2, tick=10)
        self.assertEqual(a["status"], "PARTIAL_UNKNOWN")
        self.assertEqual(a["source_credit"], 0)
        self.assertEqual(a["source_unknown"], 2)
        self.assertEqual(a["quantity_increase_unattributed"], 2)
        self.assertEqual(l.entities[uid(18)]["unknown_remaining"], 2)
        b = l.pickup(uid(18), COBBLE, 1, 2, 1, 2, 3, tick=20)
        self.assertEqual(b["source_credit"], 0)
        self.assertEqual(b["source_unknown"], 1)
        # An unexplained decrease retires provenance instead of guessing which origin vanished.
        l2 = self.ledger_with((uid(19), COBBLE, 2))
        c = l2.pickup(uid(19), COBBLE, 1, 1, 0, 0, 1, tick=10)
        self.assertEqual(c["source_credit"], 0)
        self.assertEqual(c["source_unknown"], 1)
        self.assertEqual(c["quantity_decrease_unattributed"], 1)
        self.assertEqual(l2.entities[uid(19)]["batches"], {})
        self.assertEqual(l2.entities[uid(19)]["unknown_remaining"], 0)
        self.assertTrue(any(i["kind"] == "quantity_decrease_unattributed" for i in l2.incidents))

    def test_partial_donor_merge_rejected(self):
        l = self.ledger_with((uid(20), COBBLE, 2), (uid(21), COBBLE, 1))
        m = l.merge(self.merge_event(uid(20), uid(21), COBBLE, 1, 2, 1, 1, 2))
        self.assertEqual(m["status"], "REJECTED")
        self.assertIn("partial merge donor not exhausted; provenance ambiguous", m["reason"])
        self.assertEqual(l.entities[uid(20)]["batches"], {uid(20): 2})
        self.assertEqual(l.entities[uid(21)]["batches"], {uid(21): 1})

    def test_unknown_drop_and_wrong_item_pickup_rejected(self):
        l = self.ledger_with((uid(22), COBBLE, 1))
        self.assertEqual(l.pickup(uid(99), COBBLE, 1, 1, 0, 0, 1, tick=10)["status"], "REJECTED")
        self.assertEqual(l.pickup(uid(22), "minecraft:dirt", 1, 1, 0, 0, 1, tick=10)["status"], "REJECTED")

if __name__ == "__main__":
    unittest.main()
