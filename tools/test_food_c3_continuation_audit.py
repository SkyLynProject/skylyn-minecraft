import hashlib
import unittest
from food_c3_continuation_audit import audit, block_pos_as_long

G1 = "11111111-1111-1111-1111-111111111111"
G2 = "22222222-2222-2222-2222-222222222222"
A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
C = "cccccccc-cccc-cccc-cccc-cccccccccccc"
ANCHOR = (3, 63, 305)
NEW = (4, 63, 305)
FAR = (50, 63, 305)
WAYPOINT = (4, 63, 303)


def work(tick, actor, event, detail):
    return f"[20:00:00] [Server thread/INFO] [SkyLynMinecraft/]: SKYLYN_WORK tick={tick} actor={actor} task=none mission=88534421-09c6-4cd3-8196-e6204ae6b188 event={event} pos=4, 63, 306 {detail}"


def register(tick, actor, group):
    return work(tick, actor, "REGISTER", f"group={group} zone=24x(+12/-96) profile=FULL lease=168000 generation=x")


def xy(site):
    return f"{site[0]}, {site[1]}, {site[2]}"


def planted(actor, site, tick, group=G1):
    s = xy(site)
    return [work(tick, actor, "PLOT_PLANTED", f"site={s}"),
            work(tick, actor, "EFFECT_OBSERVED", f"CROP_PLANTED kind=PLANT target={s}")]


def trip(actor=A, group=G1, anchor=ANCHOR, site=NEW, offer_tick=500, depart_tick=505, arrive_tick=520, ready_tick=600, till_tick=620, plant_tick=640, result="ARRIVED", include_reobs=True, till_actor=A, plant_actor=A, include_till_effect=True, include_plant_effect=True, added="true", lead_site=None):
    lead_anchor = lead_site if lead_site is not None else anchor
    lead = f"district-trip:CULTIVATE:food:{block_pos_as_long(lead_anchor)}:{block_pos_as_long(WAYPOINT)}"
    s = xy(site)
    lines = [
        work(offer_tick, actor, "FARM_C3_CONTINUATION_OFFER", f"group={group} anchor={xy(anchor)} pos=4, 63, 306 waypoint={xy(WAYPOINT)} offer_tick={offer_tick} mission=m1"),
        work(depart_tick, actor, "DISTRICT_TRIP_DEPART", f"lead={lead} waypoint={xy(WAYPOINT)}"),
        work(arrive_tick, actor, "DISTRICT_TRIP_RESULT", f"lead={lead} result={result}"),
    ]
    if include_reobs:
        lines.append(work(arrive_tick, actor, "FARM_C3_CONTINUATION_REOBSERVED", f"group={group} mission=m1 anchor={xy(anchor)} pos={xy(WAYPOINT)} waypoint={xy(WAYPOINT)} observed_tick={arrive_tick}"))
    lines += [
        work(ready_tick, actor, "FARM_C2_HINT_PROBE", f"group={group} soil=4, 62, 305 crop_site={s} observed_tick={ready_tick-20} probe_tick={ready_tick} added_by_hint={added} actual_rejection=READY"),
        work(ready_tick, actor, "FARM_C2_HINT_OFFERED", f"group={group} crop_site={s} observed_tick={ready_tick-20} offer_tick={ready_tick} offer_kind=TILL"),
        work(till_tick, till_actor, "PLOT_TILLED", f"site={s}"),
    ]
    if include_till_effect:
        lines.append(work(till_tick, till_actor, "EFFECT_OBSERVED", f"SOIL_TILLED kind=TILL target={s}"))
    lines.append(work(plant_tick, plant_actor, "PLOT_PLANTED", f"site={s}"))
    if include_plant_effect:
        lines.append(work(plant_tick, plant_actor, "EFFECT_OBSERVED", f"CROP_PLANTED kind=PLANT target={s}"))
    return lines


def field(raw, **over):
    c = {"sha256": hashlib.sha256(raw.encode()).hexdigest(), "evidence_error_count": 0,
         "evidence_errors": [], "death_free": True}
    c.update(over)
    return {"candidate": c}


def run(lines, **over):
    raw = "\n".join(lines) + "\n"
    return audit(raw.encode(), field(raw, **over))


def base(trip_lines=None):
    lines = [register(111, A, G1)] + planted(A, ANCHOR, 200)
    if trip_lines:
        lines += trip_lines
    return lines


class AuditTest(unittest.TestCase):
    def test_complete_continuation_chain(self):
        r = run(base(trip()))
        self.assertTrue(r["G0"]); self.assertTrue(r["G1"]); self.assertTrue(r["G2"])
        self.assertEqual(r["continuation_offered"], 1); self.assertEqual(r["continuation_departed"], 1)
        self.assertEqual(r["continuation_native_arrived"], 1); self.assertEqual(r["continuation_reobserved"], 1)
        self.assertEqual(r["continuation_new_ready_sites"], 1); self.assertEqual(r["continuation_confirmed_plant"], 1)
        self.assertEqual(r["direct_continuation_witness_count"], 1)
        self.assertEqual(r["confirmed_planted_distinct_sites"], 2); self.assertEqual(r["final_confirmed_active_plots"], 2)

    def test_no_departure_fails_g1(self):
        lines = base()
        lines.append(work(500, A, "FARM_C3_CONTINUATION_OFFER", f"group={G1} anchor={xy(ANCHOR)} pos=4, 63, 306 waypoint={xy(WAYPOINT)} offer_tick=500 mission=m1"))
        r = run(lines)
        self.assertEqual(r["continuation_offered"], 1); self.assertEqual(r["continuation_departed"], 0)
        self.assertFalse(r["G1"])

    def test_wrong_lead_anchor_not_matched(self):
        r = run(base(trip(lead_site=FAR)))
        self.assertEqual(r["continuation_departed"], 0); self.assertFalse(r["G1"])

    def test_failed_trip_no_witness(self):
        r = run(base(trip(result="LOST")))
        self.assertEqual(r["continuation_departed"], 1); self.assertEqual(r["continuation_native_arrived"], 0)
        self.assertEqual(r["direct_continuation_witness_count"], 0); self.assertFalse(r["G1"])

    def test_missing_reobserved_no_witness(self):
        r = run(base(trip(include_reobs=False)))
        self.assertEqual(r["continuation_native_arrived"], 1); self.assertEqual(r["continuation_reobserved"], 0)
        self.assertFalse(r["G1"])

    def test_far_new_ready_not_in_region(self):
        r = run(base(trip(site=FAR)))
        self.assertEqual(r["continuation_new_ready_sites"], 0); self.assertFalse(r["G1"])

    def test_anchor_site_not_new_candidate(self):
        r = run(base(trip(site=ANCHOR)))
        self.assertEqual(r["continuation_new_ready_sites"], 0); self.assertFalse(r["G1"])

    def test_plant_before_reobservation_not_witness(self):
        r = run(base(trip(till_tick=510, plant_tick=515)))
        self.assertFalse(r["G1"])

    def test_missing_native_plant_effect_no_witness(self):
        r = run(base(trip(include_plant_effect=False)))
        self.assertEqual(r["continuation_confirmed_plant"], 0); self.assertFalse(r["G1"])

    def test_missing_till_offer_no_witness(self):
        lines = base(trip())
        lines = [l for l in lines if "FARM_C2_HINT_OFFERED" not in l]
        r = run(lines)
        self.assertFalse(r["G1"])

    def test_cross_actor_same_group_works(self):
        lines = [register(111, A, G1), register(112, B, G1)] + planted(A, ANCHOR, 200) + trip(till_actor=B, plant_actor=B)
        r = run(lines)
        self.assertTrue(r["G1"]); self.assertEqual(r["direct_continuation_witness_count"], 1)

    def test_unknown_group_plot_coverage_error(self):
        lines = base(trip(plant_actor=C))
        r = run(lines)
        self.assertFalse(r["G0"]); self.assertTrue(any("unknown actor group" in x for x in r["coverage_errors"]))

    def test_duplicate_events_not_double_counted(self):
        lines = base(trip())
        lines += [l for l in trip() if "PLOT_PLANTED" in l or "CROP_PLANTED" in l]
        r = run(lines)
        self.assertEqual(r["continuation_new_ready_sites"], 1)
        self.assertEqual(r["direct_continuation_witness_count"], 1)
        self.assertEqual(r["confirmed_planted_distinct_sites"], 2)

    def test_existing_two_plots_without_intervention_g1_false(self):
        lines = [register(111, A, G1)] + planted(A, ANCHOR, 200) + planted(A, NEW, 300)
        r = run(lines)
        self.assertFalse(r["G1"]); self.assertTrue(r["G2"])

    def test_invalidation_breaks_g2(self):
        lines = base(trip())
        lines += [work(700, A, "PLOT_INVALID", f"site={xy(ANCHOR)} reason=changed"),
                  work(701, A, "PLOT_INVALID", f"site={xy(NEW)} reason=changed")]
        r = run(lines)
        self.assertTrue(r["G1"]); self.assertFalse(r["G2"]); self.assertEqual(r["final_confirmed_active_plots"], 0)

    def test_field_evidence_error_fails_g0(self):
        lines = base(trip())
        r = run(lines, evidence_error_count=1)
        self.assertFalse(r["G0"]); self.assertEqual(r["status"], "COVERAGE_ERROR")

    def test_bad_sha_fails_g0(self):
        lines = base(trip())
        r = run(lines, sha256="0" * 64)
        self.assertFalse(r["G0"])

    def test_malformed_continuation_offer_is_coverage_error(self):
        lines = base()
        lines.append(work(500, A, "FARM_C3_CONTINUATION_OFFER", "garbage"))
        r = run(lines)
        self.assertFalse(r["G0"]); self.assertTrue(r["coverage_errors"])

    def test_added_by_hint_false_ignored(self):
        r = run(base(trip(added="false")))
        self.assertEqual(r["continuation_new_ready_sites"], 0); self.assertFalse(r["G1"])


if __name__ == "__main__":
    unittest.main()
