import hashlib
import unittest

from stone_flow_audit import audit


def fixture(extra=()):
    actors = [f"{i:02x}" for i in range(16)]

    lines = [
        f"SKYLYN_WORK tick=100 actor={a} "
        "task=none mission=none event=REGISTER pos=0,0,0"
        for a in actors
    ]

    lines += [
        "SKYLYN_PERF tick=200 actors=16 end",

        "SKYLYN_MINE_RESULT actor=00 process=p "
        "block=minecraft:stone outcome=OBSERVED "
        "detail=BLOCK_REMOVED_LOOT_UNVERIFIED "
        "drop_observed=true",

        "SKYLYN_WORK tick=300 actor=00 task=t mission=m "
        "event=L4_PROCESS_RESULT pos=0,0,0 "
        "capability=skylyn:break_block "
        "state=OBSERVED confirmed=1 id=p",

        "SKYLYN_WORK tick=300 actor=00 task=t mission=m "
        "event=MINE_OFFER_GATE pos=0,0,0 gate=no_tool",

        *extra,
        "SKYLYN_PERF tick=24200 actors=16 end"
    ]

    raw = ("\n".join(lines) + "\n").encode()

    c = {
        "sha256": hashlib.sha256(raw).hexdigest(),
        "evidence_error_count": 0,
        "measurement": {
            "baseline_line": 17,
            "final_perf_line": len(lines),
            "server_start": 200,
            "server_end": 24200,
            "world_clock_mismatch_count": 0
        },
        "mining": {},
        "observed_acquisition_gain_lower_bound": {
            "stone_gain": 0
        }
    }

    return raw, c


class AuditTests(unittest.TestCase):

    def test_conservative(self):
        raw, c = fixture()
        r = audit(raw, c)

        self.assertIsNone(
            r["confirmed_removed_stone_lower_bound"]
        )
        self.assertIsNone(r["attributed_drops"])
        self.assertEqual(
            r["bound_stone_observed_process_rows"], 1
        )
        self.assertEqual(
            r["mine_offer_gate_events"], {"no_tool": 1}
        )

    def test_verified_contract(self):
        raw, c = fixture()
        r = audit(raw, c, True)

        self.assertEqual(
            r["confirmed_removed_stone_lower_bound"], 1
        )
        self.assertIsNone(r["attributed_drops"])

    def test_wrong_log(self):
        raw, c = fixture()

        with self.assertRaises(ValueError):
            audit(raw + b"changed", c)

    def test_duplicate(self):
        raw, c = fixture([
            "SKYLYN_MINE_RESULT actor=00 process=p "
            "block=minecraft:stone outcome=OBSERVED "
            "detail=BLOCK_REMOVED_LOOT_UNVERIFIED"
        ])

        with self.assertRaises(ValueError):
            audit(raw, c)


if __name__ == "__main__":
    unittest.main()
