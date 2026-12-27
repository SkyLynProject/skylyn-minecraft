"""Read-only stone-flow audit; diagnostic, not acceptance."""
import argparse
import collections
import hashlib
import json
import pathlib
import re

WORK = re.compile(
    r"SKYLYN_WORK tick=(\d+) actor=([0-9a-f-]+) "
    r"task=(\S+)(?: mission=(\S+))? "
    r"event=(\S+) pos=([^\n]*)"
)

STONE = {
    "minecraft:" + x
    for x in (
        "stone", "cobblestone",
        "deepslate", "cobbled_deepslate"
    )
}

ITEMS = {
    "minecraft:cobblestone",
    "minecraft:cobbled_deepslate"
}


def fields(s):
    return dict(re.findall(r"\b(\w+)=([^\s]+)", s))


def audit(raw, candidate, verified=False):
    digest = hashlib.sha256(raw).hexdigest()

    if digest != candidate["sha256"]:
        raise ValueError("review/log SHA256 mismatch")

    if candidate["evidence_error_count"] != 0:
        raise ValueError("review contains evidence errors")

    lines = raw.decode("utf-8", errors="strict").splitlines()
    m = candidate["measurement"]
    lo, hi = m["baseline_line"], m["final_perf_line"]

    if not (1 <= lo < hi <= len(lines)):
        raise ValueError("invalid measured line window")

    if m["world_clock_mismatch_count"] != 0:
        raise ValueError("clock mismatch")

    ids = {
        h[2]
        for line in lines[:lo]
        if (h := WORK.search(line)) and h[5] == "REGISTER"
    }

    if len(ids) != 16:
        raise ValueError("not 16 registered identities at baseline")

    if not all(
        f"SKYLYN_PERF tick={t} actors=16 " in lines[n - 1]
        for t, n in (
            (m["server_start"], lo),
            (m["server_end"], hi)
        )
    ):
        raise ValueError("PERF line identity mismatch")

    receipts, bindings, steps = {}, {}, []
    gates = collections.Counter()
    reasons = collections.Counter()

    for n in range(lo + 1, hi + 1):
        line = lines[n - 1]

        if "SKYLYN_MINE_RESULT " in line:
            f = fields(line.split("SKYLYN_MINE_RESULT ", 1)[1])

            if f.get("actor") not in ids or not f.get("process"):
                raise ValueError(f"invalid mine identity at line {n}")

            key = (f["actor"], f["process"])

            if key in receipts:
                raise ValueError(f"duplicate process at line {n}")

            receipts[key] = (n, f)

        if "SKYLYN_RESOURCE_STEP " in line:
            r = json.loads(
                line.split("SKYLYN_RESOURCE_STEP ", 1)[1]
            )

            if (
                r["actor"] in ids
                and r["item"] in ITEMS
                and r["air"] is True
            ):
                steps.append({
                    "line": n,
                    "actor": r["actor"],
                    "task": r["task"],
                    "site": r["site"],
                    "ordinal": r["ordinal"]
                })

        h = WORK.search(line)

        if not h or h[2] not in ids:
            continue

        _, actor, task, _, ev, detail = h.groups()
        f = fields(detail)

        if (
            ev == "L4_PROCESS_RESULT"
            and f.get("capability") == "skylyn:break_block"
            and f.get("state") == "OBSERVED"
            and f.get("confirmed") == "1"
            and task != "none"
            and f.get("id")
        ):
            key = (actor, f["id"])

            if key in bindings and bindings[key] != task:
                raise ValueError(
                    f"conflicting process binding at line {n}"
                )

            bindings[key] = task

        if ev == "MINE_OFFER_GATE":
            gates[f.get("gate", "unparsed")] += 1

        if ev == "MINE_CONDITION_BLOCKED":
            reasons[f.get("reason", "unparsed")] += 1

    stone = [
        {
            "line": n,
            "actor": key[0],
            "process": key[1],
            "task": bindings.get(key),
            "block": f["block"],
            "detail": f.get("detail"),
            "drop_observed": f.get("drop_observed")
        }
        for key, (n, f) in receipts.items()
        if f.get("block") in STONE
        and f.get("outcome") == "OBSERVED"
    ]

    exact = [
        r for r in stone
        if r["detail"] == "BLOCK_REMOVED_LOOT_UNVERIFIED"
    ]

    return {
        "schema": 1,
        "mode": "DIAGNOSTIC_NOT_ACCEPTANCE",
        "source_sha256": digest,
        "window": [m["server_start"], m["server_end"]],

        "stone_observed_process_rows": len(stone),

        "bound_stone_observed_process_rows":
            sum(r["task"] is not None for r in stone),

        "confirmed_removed_stone_lower_bound":
            len(exact) if verified and exact else None,

        "bound_confirmed_removed_stone_lower_bound":
            sum(r["task"] is not None for r in exact)
            if verified and exact else None,

        "unbound_stone_observed_rows":
            sum(r["task"] is None for r in stone),

        "attributed_drops": None,

        "drop_observation_flags": dict(
            collections.Counter(
                r["drop_observed"] or "unknown" for r in stone
            )
        ),

        "resource_step_air_evidence": steps,
        "stone_process_rows": stone,

        "mine_offer_gate_events": dict(gates),
        "mine_condition_blocked_events": dict(reasons),

        "existing_review_mining": candidate["mining"],

        "existing_strict_acquisition_lower_bound":
            candidate["observed_acquisition_gain_lower_bound"]
    }


def main():
    p = argparse.ArgumentParser(description=__doc__)

    for name in ("log", "review", "output"):
        p.add_argument(
            "--" + name,
            required=True,
            type=pathlib.Path
        )

    p.add_argument(
        "--verified-removal-contract",
        action="store_true"
    )

    a = p.parse_args()

    c = json.loads(
        a.review.read_text(encoding="utf-8")
    )["candidate"]

    result = audit(
        a.log.read_bytes(),
        c,
        a.verified_removal_contract
    )

    with a.output.open("x", encoding="utf-8") as out:
        json.dump(result, out, indent=2, ensure_ascii=False)


if __name__ == "__main__":
    main()
