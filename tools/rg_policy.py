"""RG1 offline release policy, not a runtime control policy or S01 acceptance modification."""
from __future__ import annotations

from statistics import median
import math

VERSION = "minecraft-rg1-v1"
BASELINE_MIN = 3
SCENARIOS = {
    "canonical": dict(actors=16, seed=19970823, ticks=24000, radius=24,
                      origin_mode="world_spawn", profile="full", tick_mode="sprint", heap_gb=4),
    "short": dict(actors=16, seed=19970823, ticks=6000, radius=24,
                  origin_mode="world_spawn", profile="full", tick_mode="sprint", heap_gb=4),
}
DOMAINS = ("authority", "movement", "organization", "storage", "transport",
           "mining", "forestry", "food", "exploration", "crafting",
           "construction", "combat", "performance")

# Screening rules established before the cohort; not universal performance standards.
# .absolute and .relative widen the observed AA envelope, not the S01 targets.
# A zero where a positive capability was previously observed remains a review even
# if the tolerance would otherwise absorb it.
RULES = {
    "log_gain_lower":             ("min", 2, .10, True),
    "stone_gain_lower":           ("min", 1, .10, True),
    "matched_transfers":          ("min", 2, .10, True),
    "confirmed_mined_removals":   ("min", 1, .10, True),
    "confirmed_planted_sites":    ("min", 0, 0, True),
    "final_wheat_plots_lower":    ("min", 0, 0, True),
    "final_observed_warehouses":  ("min", 0, 0, True),
    "food_c2_native_witness_sites": ("min", 0, 0, True),
    "food_c3_native_witness_sites": ("min", 0, 0, True),
    "native_craft_effects":        ("min", 2, .10, True),
    "final_health_mean":           ("min", 1, .05, False),
    "final_hunger_mean":           ("min", 1, .05, False),
    "zero_hunger_sample_fraction":("max", .02, .10, False),
    "no_offer_scope_fraction":    ("max", .02, .10, False),
    "mod_mean_ms":                ("max", .25, .10, False),
    "mod_p95_window_ms":          ("max", .5, .15, False),
}

GOLDENS = {
    "CORE_ALL": {"tier": "OFFLINE", "status": "IMPLEMENTED",
                 "oracle": "existing build_gate Core + all Python tests"},
    "FOOD_P0_N1": {"tier": "HOST_FIXTURE", "status": "IMPLEMENTED",
                   "oracle": "1 actor native ACQUIRE_FOOD + EAT with stock/hunger delta"},
    "FOOD_P0_N4": {"tier": "HOST_FIXTURE", "status": "IMPLEMENTED",
                   "oracle": "4 actors with individually confirmed food/eat chains"},
    "S01_24K": {"tier": "HOST_COMBINED", "status": "IMPLEMENTED",
                "oracle": "complete S01 evidence, separate domain metrics and targets"},
    "FOOD_C2_C3": {"tier": "HOST_COMBINED", "status": "IMPLEMENTED",
                    "oracle": "same-site native TILL/PLANT plus C3 intervention witness"},
    "STONE_FLOW": {"tier": "HOST_COMBINED", "status": "IMPLEMENTED",
                   "oracle": "Stone-B removal/fresh UUID/transfer identities, not total loot"},
    "STORE_HAUL_RECOVERY": {"tier": "HOST_FIXTURE", "status": "UNTESTED_HARNESS_PENDING",
                            "oracle": "actual deposit/withdrawal with exclusive claims; interruption and recovery"},
    "MINE_OCCLUSION_RETURN": {"tier": "HOST_FIXTURE", "status": "UNTESTED_HARNESS_PENDING",
                              "oracle": "original drop UUID through legal return and recovery; no substitution"},
    "FARM_120K": {"tier": "HOST_FIXTURE", "status": "UNTESTED_HARNESS_PENDING",
                  "oracle": "independent random-tick-qualified maturity/harvest/renewal/food consumption"},
    "ROUTE_REVOKE": {"tier": "HOST_FIXTURE", "status": "UNTESTED_HARNESS_PENDING",
                      "oracle": "authorized move, blocked route, revocation and stale completion"},
    "ROAD_BUILD_COMBAT": {"tier": "HOST_FIXTURE", "status": "UNTESTED_HARNESS_PENDING",
                          "oracle": "domain-specific native effects and negative authorization examples"},
}

def require(ok, message):
    if not ok:
        raise ValueError(message)

def number(value, label):
    if value is None:
        return None
    require(type(value) in (int, float) and math.isfinite(value) and value >= 0,
            f"invalid metric {label}: {value!r}")
    return value

def compare(metrics, controls):
    """Directional envelope screen. Never returns an autonomy/non-regression proof."""
    require(len(controls) >= BASELINE_MIN, "need >=3 predeclared same-condition controls")
    rows = {}
    for key, (direction, absolute, relative, positive) in RULES.items():
        current = number(metrics.get(key), key)
        samples = [number(x.get(key), key) for x in controls]
        row = dict(candidate=current, baseline_samples=samples, direction=direction,
                   absolute_margin=absolute, relative_margin=relative)
        if current is None or any(x is None for x in samples):
            row["status"] = "UNKNOWN"
        elif positive and max(samples) == 0:
            row["status"] = "BASELINE_NOT_EXERCISED"
        else:
            center = median(samples)
            margin = max(absolute, center * relative)
            bound = max(0, min(samples)-margin) if direction == "min" else max(samples)+margin
            row.update(median=center, bound=bound, margin=margin)
            if positive and min(samples)>0 and current==0:
                row["status"] = "ZERO_AFTER_POSITIVE_BASELINE"
            elif (direction=="min" and current<bound) or (direction=="max" and current>bound):
                row["status"] = "OUTSIDE_ENVELOPE"
            else:
                row["status"] = "WITHIN_SCREEN"
        rows[key] = row
    alerts = [k for k,v in rows.items() if v["status"] in ("OUTSIDE_ENVELOPE","ZERO_AFTER_POSITIVE_BASELINE")]
    gaps = [k for k,v in rows.items() if v["status"] in ("UNKNOWN","BASELINE_NOT_EXERCISED")]
    return {"status": "HOLD_SIGNAL" if alerts else "HOLD_COVERAGE" if gaps else "SCREEN_WITHIN_ENVELOPE",
            "signals": alerts, "gaps": gaps, "metrics": rows,
            "non_regression_pass": None,
            "note": "Small-n min/max envelope with predeclared margins: a review screen, not a statistical significance test."}

def impact(paths):
    """Conservative file-level impact; absence of a path edge is not proof of isolation."""
    domains = set()
    runtime = verifier = unknown = False
    entries = []
    for path in sorted(set(paths)):
        p = path.replace("\\","/")
        if p.startswith("docs/") or p in ("README.md","AGENTS.md"):
            cls, ds = "documentation", set()
        elif p.startswith("tools/test_"):
            cls, ds = "test", {"authority"}
        elif p.startswith("tools/"):
            cls, ds = "verifier", set(DOMAINS)
            verifier = True
        elif p.startswith(("core/src/test/", "neoforge-1.21.1/src/test/")):
            cls, ds = "test", set(DOMAINS)
        elif p.startswith(("core/", "neoforge-1.21.1/", "forge-1.20.1/")) or p.endswith((".gradle",".properties")):
            cls, ds = "runtime_or_build", set(DOMAINS)
            runtime = True
        else:
            cls, ds = "unknown", set(DOMAINS)
            unknown = True
        domains.update(ds)
        entries.append({"path":p,"class":cls,"domains":sorted(ds)})
    return {"changed_files":entries,"domains":sorted(domains),"runtime_or_build_change":runtime,
            "verifier_change":verifier,"unknown_change":unknown,
            "required": ["CORE_ALL","S01_24K","FOOD_C2_C3","STONE_FLOW","FOOD_P0_N1","FOOD_P0_N4"],
            "pending_goldens": [k for k,v in GOLDENS.items() if v["status"]!="IMPLEMENTED"],
            "deferred": "Unimplemented fixtures remain UNTESTED; shared runtime changes require wider domain review."}
