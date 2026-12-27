import hashlib
import unittest
from food_c2_establishment_audit import audit

G1 = "11111111-1111-1111-1111-111111111111"
G2 = "22222222-2222-2222-2222-222222222222"
A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
C = "cccccccc-cccc-cccc-cccc-cccccccccccc"
S1 = (0, 64, 288)
S2 = (5, 64, 288)


def work(tick, actor, event, detail):
    return f"[20:00:00] [Server thread/INFO] [SkyLynMinecraft/]: SKYLYN_WORK tick={tick} actor={actor} task=none mission=none event={event} pos=0, 64, 288 {detail}"


def register(tick, actor, group):
    return work(tick, actor, "REGISTER", f"group={group} zone=24x(+12/-96) profile=FULL lease=168000 generation=x")


def xy(site):
    return f"{site[0]}, {site[1]}, {site[2]}"


def chain(actor, group, site, base=200, observed=150, rejection="READY", added="true"):
    soil = (site[0], site[1]-1, site[2])
    s = xy(site)
    return [
        work(base, actor, "FARM_C2_HINT_PROBE", f"group={group} soil={xy(soil)} crop_site={s} observed_tick={observed} probe_tick={base} added_by_hint={added} actual_rejection={rejection}"),
        work(base, actor, "FARM_C2_HINT_OFFERED", f"group={group} crop_site={s} observed_tick={observed} offer_tick={base} offer_kind=TILL"),
        work(base+20, actor, "PLOT_TILLED", f"site={s}"),
        work(base+20, actor, "EFFECT_OBSERVED", f"SOIL_TILLED kind=TILL target={s}"),
        work(base+40, actor, "PLOT_PLANTED", f"site={s}"),
        work(base+40, actor, "EFFECT_OBSERVED", f"CROP_PLANTED kind=PLANT target={s}"),
    ]


def field(raw, **over):
    c = {"sha256": hashlib.sha256(raw.encode()).hexdigest(), "evidence_error_count": 0,
         "evidence_errors": [], "death_free": True}
    c.update(over)
    return {"candidate": c}


def run(lines, **over):
    raw = "\n".join(lines) + "\n"
    return audit(raw.encode(), field(raw, **over))


class AuditTest(unittest.TestCase):
    def test_complete_hint_chain_sets_g1(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1)
        r = run(lines)
        self.assertTrue(r["G0"]); self.assertTrue(r["G1"]); self.assertFalse(r["G2"])
        self.assertEqual(r["hint_probed"], 1); self.assertEqual(r["hint_ready"], 1)
        self.assertEqual(r["hint_offered"], 1); self.assertEqual(r["hint_till_confirmed"], 1)
        self.assertEqual(r["hint_plant_confirmed"], 1); self.assertEqual(r["direct_establishment_witness_count"], 1)
        self.assertEqual(r["confirmed_planted_distinct_sites"], 1); self.assertEqual(r["final_confirmed_active_plots"], 1)

    def test_cross_actor_same_group_chain(self):
        lines = [register(111, A, G1), register(112, B, G1)] + chain(A, G1, S1)
        lines = [l for l in lines if "PLOT_PLANTED" not in l or A not in l]
        # Replace plant actor with B (same group); native PLANT effect also B.
        lines = [l for l in lines if "CROP_PLANTED" not in l]
        s = xy(S1)
        lines += [work(240, B, "PLOT_PLANTED", f"site={s}"), work(240, B, "EFFECT_OBSERVED", f"CROP_PLANTED kind=PLANT target={s}")]
        r = run(lines)
        self.assertTrue(r["G1"]); self.assertEqual(r["direct_establishment_witness_count"], 1)

    def test_different_group_breaks_g1(self):
        lines = [register(111, A, G1), register(112, B, G2)] + chain(A, G1, S1)
        lines = [l for l in lines if "PLOT_PLANTED" not in l and "CROP_PLANTED" not in l]
        s = xy(S1)
        lines += [work(240, B, "PLOT_PLANTED", f"site={s}"), work(240, B, "EFFECT_OBSERVED", f"CROP_PLANTED kind=PLANT target={s}")]
        r = run(lines)
        self.assertFalse(r["G1"]); self.assertEqual(r["direct_establishment_witness_count"], 0)

    def test_missing_native_plant_effect_breaks_chain(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1)
        lines = [l for l in lines if "CROP_PLANTED" not in l]
        r = run(lines)
        self.assertFalse(r["G1"]); self.assertFalse(r["G2"])
        self.assertEqual(r["confirmed_planted_distinct_sites"], 0); self.assertEqual(r["hint_plant_confirmed"], 0)

    def test_order_violation_breaks_chain(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1, base=300)
        # Planting precedes the TILL step (340 -> 310 while TILL is 320).
        lines = [l.replace("tick=340 ", "tick=310 ") for l in lines]
        r = run(lines)
        self.assertFalse(r["G1"])

    def test_duplicate_site_does_not_double_count(self):
        c = chain(A, G1, S1)
        lines = [register(111, A, G1)] + c + [c[-2], c[-1]]
        r = run(lines)
        self.assertEqual(r["hint_added_unique_sites"], 1)
        self.assertEqual(r["confirmed_planted_distinct_sites"], 1)
        self.assertEqual(r["direct_establishment_witness_count"], 1)
        self.assertFalse(r["G2"])

    def test_added_by_hint_false_ignored(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1, added="false")
        r = run(lines)
        self.assertEqual(r["hint_probed"], 0); self.assertEqual(r["hint_added_unique_sites"], 0)
        self.assertFalse(r["G1"])

    def test_two_sites_yield_g2(self):
        lines = [register(111, A, G1), register(112, B, G1)] + chain(A, G1, S1, base=200) + chain(B, G1, S2, base=500, observed=450)
        r = run(lines)
        self.assertTrue(r["G1"]); self.assertTrue(r["G2"])
        self.assertEqual(r["confirmed_planted_distinct_sites"], 2)
        self.assertEqual(r["direct_establishment_witness_count"], 2)
        self.assertEqual(r["final_confirmed_active_plots"], 2)

    def test_invalidation_reduces_active_and_breaks_g2(self):
        lines = [register(111, A, G1), register(112, B, G1)]
        lines += chain(A, G1, S1, base=200) + chain(B, G1, S2, base=500, observed=450)
        lines += [work(800, A, "PLOT_INVALID", f"site={xy(S1)} reason=changed"),
                  work(801, B, "PLOT_INVALID", f"site={xy(S2)} reason=changed")]
        r = run(lines)
        self.assertTrue(r["G1"]); self.assertFalse(r["G2"])
        self.assertEqual(r["confirmed_planted_distinct_sites"], 2)
        self.assertEqual(r["final_confirmed_active_plots"], 0)

    def test_coverage_error_fails_g0(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1)
        r = run(lines, evidence_error_count=1)
        self.assertFalse(r["G0"]); self.assertEqual(r["status"], "COVERAGE_ERROR")
        self.assertTrue(r["coverage_errors"])

    def test_bad_sha_fails_g0(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1)
        r = run(lines, sha256="0" * 64)
        self.assertFalse(r["G0"])
        self.assertTrue(any("sha256" in x for x in r["coverage_errors"]))

    def test_malformed_hint_line_is_coverage_error(self):
        lines = [register(111, A, G1), work(200, A, "FARM_C2_HINT_PROBE", "garbage")]
        r = run(lines)
        self.assertFalse(r["G0"]); self.assertTrue(r["coverage_errors"])

    def test_unknown_actor_plot_is_coverage_error(self):
        lines = [register(111, A, G1), work(220, C, "PLOT_TILLED", f"site={xy(S1)}")]
        r = run(lines)
        self.assertFalse(r["G0"]); self.assertTrue(any("unknown actor group" in x for x in r["coverage_errors"]))

    def test_rejection_counts_and_hint_ready(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1)
        lines.append(work(190, A, "FARM_C2_HINT_PROBE",
                          f"group={G1} soil=0, 63, 288 crop_site={xy(S1)} observed_tick=150 probe_tick=195 added_by_hint=true actual_rejection=WATER_REQUIRED"))
        r = run(lines)
        self.assertEqual(r["hint_probed"], 2); self.assertEqual(r["hint_added_unique_sites"], 1)
        self.assertEqual(r["hint_ready"], 1); self.assertEqual(r["actual_rejection_counts"], {"READY": 1, "WATER_REQUIRED": 1})

    def test_unready_probe_alone_does_not_make_witness(self):
        lines = [register(111, A, G1)] + chain(A, G1, S1, rejection="WATER_REQUIRED")
        r = run(lines)
        self.assertFalse(r["G1"]); self.assertEqual(r["direct_establishment_witness_count"], 0)


if __name__ == "__main__":
    unittest.main()
