"""G2-A7 source contract: existing plots keep their demand when fresh water evidence expires."""
from __future__ import annotations

import pathlib
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1" / "src" / "main" / "java" / "skylyn" / "minecraft" / "host"
CORE = ROOT / "core" / "src" / "main" / "java" / "skylyn" / "minecraft" / "core"


class FarmWaterContinuityContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.settlement = (HOST / "SettlementSession.java").read_text(encoding="utf-8")
        cls.development = (CORE / "SurvivalDevelopment.java").read_text(encoding="utf-8")

    def test_existing_plot_passes_continuation_flag_at_call_site(self):
        self.assertIn("int existingPlots=g.farm.snapshot().size();", self.settlement)
        self.assertIn(
            "g.desiredPlots=SurvivalDevelopment.plotTarget(bucketReady,naturalWater||existingPlots>0,"
            "needs.desiredPlots(),existingPlots);g.memberCount=n;",
            self.settlement,
        )
        self.assertNotIn(
            "g.desiredPlots=SurvivalDevelopment.plotTarget(bucketReady,naturalWater,needs.desiredPlots(),",
            self.settlement,
        )
        self.assertIn("return actualBucket||observedWater?Math.max(desired,existing):existing;", self.development)

    def test_cold_start_and_per_candidate_water_checks_remain(self):
        self.assertIn(
            "boolean naturalWater=g.water.entrySet().stream().anyMatch(e->now>=e.getValue()&&now-e.getValue()<=1200);",
            self.settlement,
        )
        self.assertIn('if(!wet&&(!dryPilot||!cover.isAir()))return "WATER_REQUIRED";', self.settlement)
        self.assertIn('return soilRejection(w,crop,requireReach,clearGrass,p->waterNear(w,p),dryPilot(w));', self.settlement)
        self.assertIn(
            "if(w.group.farm.planted()>=w.group.desiredPlots||w.group.farm.snapshot().size()>=w.group.desiredPlots)return;",
            self.settlement,
        )


if __name__ == "__main__":
    unittest.main()
