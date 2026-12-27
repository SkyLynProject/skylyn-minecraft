#!/usr/bin/env python3
"""Read-only 16-actor Food P0 funnel. Counts are observations, not causal proof."""
import argparse
from collections import Counter
import json
from pathlib import Path

from s01_field_review import load, fields
from server_research import EVENT
from state_evidence import parse as parse_state


def sample_row(state, ids, group):
    actors = state["actors"]
    if {a["id"] for a in actors} != ids or len(actors) != len(ids):
        raise ValueError("incomplete actor roster")
    if len(state["groups"]) != 1 or state["groups"][0]["id"] != group:
        raise ValueError("group identity mismatch")
    g = state["groups"][0]
    urgent = [a for a in actors if a["hunger"] <= 7]
    stock = Counter()
    for store in g["warehouses"]:
        if store["observed"]:
            stock.update(store["plain_stock"])
    return {
        "tick": state["server_tick"],
        "zero_hunger": sum(a["hunger"] == 0 for a in actors),
        "urgent": len(urgent),
        "urgent_with_held_nutrition": sum(a["nutrition"] > 0 for a in urgent),
        "urgent_without_held_nutrition": sum(a["nutrition"] == 0 for a in urgent),
        "all_alive": all(a["alive"] and a["lease_live"] for a in actors),
        "food_mission_actors": sum(a.get("mission_goal") == "SUPPLY:food" for a in actors),
        "unknown_mission_actor_samples": sum("mission_goal" not in a for a in actors),
        "task_kinds_urgent": dict(Counter(a.get("task_kind", "unknown") for a in urgent)),
        "confirmed_shared_food": g.get("confirmed_shared", {}).get("food"),
        "observed_stores": sum(s["observed"] for s in g["warehouses"]),
        "unobserved_stores": sum(not s["observed"] for s in g["warehouses"]),
        "observed_store_stock": dict(stock),
        "planted_wheat": sum(p["loaded"] and p.get("crop") == "minecraft:wheat"
                             and p.get("soil") == "minecraft:farmland" for p in g["plots"]),
        "unknown_plots": sum(not p["loaded"] for p in g["plots"]),
        "desired_plots": g.get("desired_plots"),
        "seed_held": g.get("seed_held"),
        "seed_shared_available": g.get("seed_shared_available"),
    }


def event_key(event, f):
    if event in {"DECISION", "TASK_BLOCKED", "EFFECT_OBSERVED"}:
        return event + ":" + f.get("kind", "unparsed")
    if event in {"TRAVEL_PURPOSE", "SURVEY_RESULT"}:
        return event + ":" + f.get("focus", "unparsed")
    if event == "SURVEY_RESOURCE_DISCOVERY":
        return event + ":" + f.get("topic", "unparsed")
    if event == "EXPEDITION_RESOURCE_RECHECK":
        return event + ":" + f.get("kind", "unparsed") + ":" + f.get("result", "unparsed")
    if event == "OPPORTUNITY_OBSERVED":
        return event + ":" + f.get("role", "unparsed")
    if event in {"SHARED_RESOURCE_ADMITTED", "RESOURCE_SOURCE_ADOPTED"}:
        return event + ":" + f.get("item", "unparsed")
    if event == "L1_STOCK_STATE" and f.get("category") == "food":
        return event + ":food:" + f.get("state", "unparsed")
    if event in {"L1_GOALS", "PORTFOLIO_PUBLISHED", "FARM_BLOCKED", "FARM_SEED_SUPPLY", "FARM_DEVELOPMENT"}:
        return event
    return None


def audit(run, c):
    m = c["measurement"]
    start, end = m["server_start"], m["server_end"]
    lo, hi = m["baseline_line"], m["final_perf_line"]
    if (run["sha256"] != c["sha256"] or c["evidence_error_count"] != 0
            or m["world_clock_mismatch_count"] != 0):
        raise ValueError("unqualified or mismatched field review")
    if (run["server_start"] != start or run["world_start"] != m["world_start"]
            or run["baseline_line"] != lo or run["perf_boundaries"].get(end) != hi
            or not (1 <= lo < hi <= len(run["lines"]))):
        raise ValueError("window/clock mismatch")
    timeline = {}
    counts, urgent_counts = Counter(), Counter()
    examples = {}
    latest = None
    for n, line in enumerate(run["lines"], 1):
        if "SKYLYN_STATE " in line:
            state = parse_state(line)
            t = state["server_tick"]
            if start <= t <= end:
                if t in timeline:
                    raise ValueError(f"duplicate state tick {t}")
                if any(a["world_tick"] - m["world_start"] != t - start for a in state["actors"]):
                    raise ValueError(f"world clock mismatch at {t}")
                timeline[t] = sample_row(state, run["ids"], run["group"])
                latest = state
        if not lo < n <= hi:
            continue
        h = EVENT.search(line)
        if not h or h.group(2) not in run["ids"]:
            continue
        t, actor, task, mission, event, detail = h.groups()
        if not m["world_start"] <= int(t) <= m["world_end_expected"]:
            continue
        f = fields(detail)
        key = event_key(event, f)
        if key is not None:
            counts[key] += 1
            # Last-sample association, not exact hunger at decision tick.
            if latest is not None and 0 <= int(t) - latest["actors"][0]["world_tick"] <= 100:
                a = next(a for a in latest["actors"] if a["id"] == actor)
                if a["hunger"] <= 7:
                    urgent_counts[key] += 1
            if len(examples.setdefault(key, [])) < 5:
                examples[key].append({"line": n, "world_tick": int(t), "actor": actor,
                                      "task": task, "mission": mission, "detail": detail})
    rows = [timeline[t] for t in sorted(timeline)]
    if len(rows) != c["state_samples"] or not rows or rows[0]["tick"] != start or rows[-1]["tick"] != end:
        raise ValueError("state sample coverage mismatch")
    if any(not r["all_alive"] for r in rows):
        raise ValueError("not a continuously live sampled population")
    if sum(r["zero_hunger"] for r in rows) != sum(c["survival"]["zero_hunger_samples"].values()):
        raise ValueError("zero-hunger coverage mismatch")
    return {
        "mode": "DIAGNOSTIC_NOT_ACCEPTANCE", "source_sha256": run["sha256"],
        "window": [start, end], "state_samples": len(rows),
        "actor_samples": len(rows) * len(run["ids"]),
        "counts": {k: sum(row[k] for row in rows) for k in (
            "zero_hunger", "urgent", "urgent_with_held_nutrition", "urgent_without_held_nutrition",
            "food_mission_actors", "unknown_mission_actor_samples")},
        "native_effect_class_counts": c["native_effect_class_counts"],
        "confirmed_eat_hunger_gain": c["survival"]["confirmed_eat_hunger_gain"],
        "event_counts": dict(counts),
        "events_with_recent_urgent_actor_sample": dict(urgent_counts),
        "examples": examples, "timeline": rows,
        "limitations": [
            "Missing shared food category is null, not zero physical food.",
            "Observed store plain stock does not establish accessibility or edibility.",
            "Repeated event counts are not distinct opportunities.",
            "No source receipt does not prove no food exists in world.",
            "Recent sampled hunger is not exact event-time hunger.",
        ],
    }


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("log", type=Path)
    p.add_argument("field_review", type=Path)
    p.add_argument("--output", type=Path, required=True)
    a = p.parse_args()
    if a.output.resolve() in {a.log.resolve(), a.field_review.resolve()}:
        p.error("output must not overwrite input")
    result = audit(load(a.log), json.loads(a.field_review.read_text(encoding="utf-8"))["candidate"])
    a.output.parent.mkdir(parents=True, exist_ok=True)
    with a.output.open("x", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(json.dumps({k: result[k] for k in ("mode", "window", "state_samples", "counts",
                                             "native_effect_class_counts")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
