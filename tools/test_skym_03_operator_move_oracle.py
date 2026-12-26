"""Unit tests for the SKYM-03-V test-only operator Move evidence oracle."""
from __future__ import annotations

import pathlib
import sys
import unittest


sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from skym_03_operator_move_oracle import (
    goal_condition,
    goal_condition_from_state,
    movement_distance,
    normal_loop_completion,
    parse_bool_value,
    parse_move_log,
    parse_pos_value,
)


class OperatorMoveOracleTest(unittest.TestCase):
    def test_parse_pos_value_accepts_vanilla_nbt_doubles(self):
        self.assertEqual(
            parse_pos_value("[0.5d, 200.0d, 0.5d]"),
            (0.5, 200.0, 0.5),
        )
        self.assertEqual(parse_pos_value("[-1.25d, 63.5d, 4.0d]"), (-1.25, 63.5, 4.0))

    def test_parse_bool_value_accepts_nbt_byte_and_boolean_rendering(self):
        self.assertTrue(parse_bool_value("1b"))
        self.assertTrue(parse_bool_value("true"))
        self.assertFalse(parse_bool_value("0b"))
        self.assertFalse(parse_bool_value("false"))
        with self.assertRaises(ValueError):
            parse_bool_value("maybe")

    def test_goal_condition_requires_ground_exact_block_and_horizontal_tolerance(self):
        target = (24, 200, 0)
        self.assertTrue(goal_condition((24.6, 200.0, 0.5), True, target))
        self.assertTrue(goal_condition((24.21, 200.0, 0.21), True, target))
        self.assertFalse(goal_condition((24.6, 200.0, 0.5), False, target))
        self.assertFalse(goal_condition((24.9, 200.0, 0.5), True, target))
        self.assertFalse(goal_condition((24.0, 200.0, 0.5), True, target))
        self.assertFalse(goal_condition((24.5, 201.0, 0.5), True, target))
        self.assertFalse(goal_condition((24.5, 200.0, 1.5), True, target))

    def test_already_at_target_is_goal_but_not_positive_fixture_movement(self):
        state = {"status": "ARRIVED", "pos": [24.5, 200.0, 0.5], "on_ground": True}
        record = {"result": "ARRIVED"}
        checks = normal_loop_completion(state, state, record, (24, 200, 0))
        self.assertTrue(checks["internal_status_arrived"])
        self.assertTrue(checks["move_log_arrived"])
        self.assertTrue(checks["independent_goal_condition"])
        self.assertFalse(checks["actual_movement_from_start"])
        self.assertFalse(checks["normal_loop_evidence"])

    def test_normal_loop_requires_both_internal_and_independent_witnesses(self):
        before = {"status": "IDLE", "pos": [0.5, 200.0, 0.5], "on_ground": True}
        after = {"status": "ARRIVED", "pos": [24.6, 200.0, 0.5], "on_ground": True}
        record = {"result": "ARRIVED"}
        checks = normal_loop_completion(before, after, record, (24, 200, 0))
        self.assertTrue(checks["normal_loop_evidence"])
        self.assertGreater(movement_distance(before["pos"], after["pos"]), 20.0)

        inconsistent = normal_loop_completion(
            before,
            {"status": "ARRIVED", "pos": [24.6, 200.0, 1.5], "on_ground": True},
            record,
            (24, 200, 0),
        )
        self.assertFalse(inconsistent["independent_goal_condition"])
        self.assertFalse(inconsistent["normal_loop_evidence"])

    def test_arrived_or_displacement_alone_is_not_normal_loop_evidence(self):
        before = {"pos": [0.5, 200.0, 0.5]}
        after = {"status": "ACTIVE", "pos": [24.6, 200.0, 0.5], "on_ground": True}
        checks = normal_loop_completion(before, after, None, (24, 200, 0))
        self.assertTrue(checks["independent_goal_condition"])
        self.assertTrue(checks["actual_movement_from_start"])
        self.assertFalse(checks["internal_status_arrived"])
        self.assertFalse(checks["move_log_arrived"])
        self.assertFalse(checks["normal_loop_evidence"])

    def test_parse_move_log_reads_existing_finish_line_and_ignores_other_lines(self):
        line = (
            "[16:10:38] [Server thread/INFO] [SkyLynMinecraft/]: "
            "SKYLYN_MOVE actor=4556186b-42cd-4624-b75a-1738197e2559 target=24, 200, 0 "
            "result=ARRIVED continuous=23 retries=0 peer_waits=0 drive_ticks=55 wait_ticks=1 "
            "distance=23.78 scan_ticks=0 search_ticks=0"
        )
        record = parse_move_log(line)
        self.assertIsNotNone(record)
        assert record is not None
        self.assertEqual(record["target"], "24, 200, 0")
        self.assertEqual(record["result"], "ARRIVED")
        self.assertEqual(record["drive_ticks"], 55)
        self.assertEqual(record["distance"], 23.78)
        self.assertIsNone(parse_move_log("[Server thread/INFO]: Move task assigned"))
        self.assertIsNone(parse_move_log("SKYLYN_MOVE actor=aa target=1, 2, 3 result=ARRIVED"))

    def test_state_helper_uses_only_read_state(self):
        state = {"pos": [24.5, 200.0, 0.5], "on_ground": 1}
        self.assertTrue(goal_condition_from_state(state, (24, 200, 0)))
        self.assertFalse(goal_condition_from_state(state, (24, 201, 0)))


if __name__ == "__main__":
    unittest.main()
