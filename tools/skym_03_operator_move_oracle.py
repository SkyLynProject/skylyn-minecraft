"""Test-only parsing/oracle helpers for SKYM-03-V operator Move evidence.

This module is used by the external dedicated-server evidence driver.  It does not
call the game, schedule work, or define production semantics.  It keeps the two
independent completion witnesses apart: MoveSession's local status/log and the
vanilla entity state read by the test.
"""
from __future__ import annotations

import math
import re


MOVE_LOG = re.compile(
    r"SKYLYN_MOVE actor=(\S+) target=(.*?) result=(\S+) continuous=(\d+) retries=(\d+) "
    r"peer_waits=(\d+) drive_ticks=(\d+) wait_ticks=(\d+) distance=([0-9.]+)"
)
NUMBER = re.compile(r"-?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?")


def parse_move_log(line: str) -> dict | None:
    """Parse one SKYLYN_MOVE completion line, or return None for other lines."""
    match = MOVE_LOG.search(line)
    if match is None:
        return None
    return {
        "actor": match.group(1),
        "target": match.group(2),
        "result": match.group(3),
        "continuous": int(match.group(4)),
        "retries": int(match.group(5)),
        "peer_waits": int(match.group(6)),
        "drive_ticks": int(match.group(7)),
        "wait_ticks": int(match.group(8)),
        "distance": float(match.group(9)),
    }


def parse_pos_value(raw: str) -> tuple[float, float, float]:
    """Parse the value shown after 'has the following entity data:' for Pos."""
    values = [float(value) for value in NUMBER.findall(raw)]
    if len(values) != 3:
        raise ValueError(f"expected three Pos numbers, got {raw!r}")
    return values[0], values[1], values[2]


def parse_bool_value(raw: str) -> bool:
    """Parse the byte/bool rendering of an entity data path such as OnGround."""
    text = raw.strip().lower()
    if text in {"1b", "true", "1"}:
        return True
    if text in {"0b", "false", "0"}:
        return False
    raise ValueError(f"expected a bool-like NBT value, got {raw!r}")


def goal_condition(pos, on_ground: bool, target) -> bool:
    """Mirror the already-reported MoveSession arrival predicate at the target.

    This is an independent calculation from the vanilla data the test reads.
    Being at the goal does not by itself prove a move occurred: an Actor may
    legitimately begin at its target and have zero displacement.
    """
    if not on_ground:
        return False
    if [math.floor(float(value)) for value in pos] != list(target):
        return False
    return abs(float(pos[0]) - (target[0] + 0.5)) < 0.3 and abs(float(pos[2]) - (target[2] + 0.5)) < 0.3


def goal_condition_from_state(state, target) -> bool:
    return goal_condition(state["pos"], bool(state["on_ground"]), target)


def movement_distance(before, after) -> float:
    return math.sqrt(sum((float(x) - float(y)) ** 2 for x, y in zip(before, after)))


def normal_loop_completion(before, after, record, target, movement_epsilon: float = 0.2) -> dict:
    """Classify the witnesses required of this baseline's normal-loop fixture.

    The zero-displacement case is intentionally not made universally illegal:
    the goal check is independent of whether a move was needed.  It simply cannot
    serve as evidence of actual movement for this positive fixture.
    """
    internal_status = after.get("status") == "ARRIVED"
    move_log = record is not None and record.get("result") == "ARRIVED"
    independent_goal = goal_condition_from_state(after, target)
    moved = movement_distance(before["pos"], after["pos"]) > movement_epsilon
    return {
        "internal_status_arrived": internal_status,
        "move_log_arrived": move_log,
        "independent_goal_condition": independent_goal,
        "actual_movement_from_start": moved,
        "normal_loop_evidence": internal_status and move_log and independent_goal and moved,
    }
