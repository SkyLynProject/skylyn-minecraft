"""Source integration contracts; not native gameplay tests."""
import unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
HOST = ROOT / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
CORE = ROOT / 'core/src/main/java/skylyn/minecraft/core/SettlementCommitments.java'
class DevelopmentBudgetContract(unittest.TestCase):
    def test_full_only_and_l2_admission(self):
        s = HOST.read_text(); c = CORE.read_text()
        self.assertIn('g.profile==DelegationProfile.FULL&&!g.cx0?DevelopmentBudget.assess(n,',s)
        self.assertIn('g.commitments.developmentBudget(development)',s)
        self.assertIn('developmentBudget.available(g,active.values())',c)
        self.assertIn('!available(g)||!workPool.accepts(g)',c)
    def test_food_pilot_and_native_retention(self):
        s = HOST.read_text()
        self.assertIn('development.plotTarget(g.desiredPlots,existingPlots)',s)
        self.assertIn('development.cultivationPriority(priority,false)',s)
        self.assertIn('goals.replaceAll(development::focus)',s)
        self.assertIn('paidHeatRetention(owner,active)',s)
        self.assertIn('if(mature>0)',s)
