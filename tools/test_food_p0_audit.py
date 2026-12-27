import json
import tempfile
from pathlib import Path
import unittest
from food_p0_audit import audit, sample_row, event_key
from s01_field_review import load, review
from test_s01_field_review import fixture


class FoodP0Test(unittest.TestCase):
    def sample(self):
        return {
            "server_tick": 200,
            "actors": [
                {"id": "a", "hunger": 0, "nutrition": 0, "alive": True, "lease_live": True,
                 "mission_goal": "SUPPLY:food", "task_kind": "SCOUT"},
                {"id": "b", "hunger": 7, "nutrition": 3, "alive": True, "lease_live": True,
                 "mission_goal": "none", "task_kind": "EAT"},
            ],
            "groups": [{"id": "g", "warehouses": [
                {"observed": False}, {"observed": True, "plain_stock": {"minecraft:bread": 2}}
            ], "plots": [{"loaded": True, "crop": "minecraft:wheat", "soil": "minecraft:farmland"},
                         {"loaded": False}], "desired_plots": 32}]
        }

    def test_urgent(self):
        r = sample_row(self.sample(), {"a", "b"}, "g")
        self.assertEqual((r["zero_hunger"], r["urgent"], r["urgent_with_held_nutrition"]), (1, 2, 1))
        self.assertEqual(r["food_mission_actors"], 1)
        self.assertEqual(r["task_kinds_urgent"], {"SCOUT": 1, "EAT": 1})

    def test_unknown(self):
        r = sample_row(self.sample(), {"a", "b"}, "g")
        self.assertIsNone(r["confirmed_shared_food"])
        self.assertEqual(r["unobserved_stores"], 1)
        self.assertEqual(r["observed_store_stock"], {"minecraft:bread": 2})
        self.assertEqual((r["planted_wheat"], r["unknown_plots"]), (1, 1))

    def test_roster(self):
        with self.assertRaises(ValueError):
            sample_row(self.sample(), {"a"}, "g")

    def test_full_log_and_mismatch(self):
        lines = fixture()
        full = []
        for line in lines:
            full.append(line)
            if not line.startswith("SKYLYN_PERF"):
                continue
            tick = int(line.split("tick=")[1].split()[0])
            actor_rows = [
                {"id": f"00000000-0000-0000-0000-{n:012d}", "group": "g",
                 "profile": "FULL", "dimension": "minecraft:overworld", "phase": "IDLE",
                 "task": "none", "mission": "none", "task_kind": "none",
                 "mission_goal": "none", "world_tick": tick, "hunger": 0,
                 "nutrition": 0, "health": 2.0, "max_health": 20.0, "alive": True,
                 "lease_live": True, "plain_stock": {}, "equipment": {}, "pos": [0,64,0]}
                for n in range(16)
            ]
            full.append("SKYLYN_STATE " + json.dumps({
                "schema": 1, "server_tick": tick, "actors": actor_rows,
                "groups": [{"id": "g", "facilities": [], "plots": [], "warehouses": []}]
            }))
            if tick == 200:
                full.append("SKYLYN_WORK tick=201 actor=00000000-0000-0000-0000-000000000000 "
                            "task=t mission=none event=DECISION pos=0, 64, 0 kind=ACQUIRE_FOOD")
        with tempfile.TemporaryDirectory() as folder:
            p = Path(folder) / "log"
            p.write_text("\n".join(full))
            run = load(p)
            c = review(run, 200)
            result = audit(run, c)
            self.assertEqual(result["state_samples"], 3)
            self.assertEqual(result["counts"]["zero_hunger"], 48)
            self.assertEqual(result["events_with_recent_urgent_actor_sample"]["DECISION:ACQUIRE_FOOD"], 1)
            with self.assertRaises(ValueError):
                audit(run, {**c, "sha256": "wrong"})

    def test_event_key(self):
        self.assertEqual(event_key("SURVEY_RESOURCE_DISCOVERY", {"topic": "FOOD"}), "SURVEY_RESOURCE_DISCOVERY:FOOD")
        self.assertEqual(event_key("DECISION", {"kind": "ACQUIRE_FOOD"}), "DECISION:ACQUIRE_FOOD")
        self.assertIsNone(event_key("L1_STOCK_STATE", {"category": "minerals"}))


if __name__ == "__main__":
    unittest.main()
