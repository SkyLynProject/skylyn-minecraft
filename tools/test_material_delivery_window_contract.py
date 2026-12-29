"""Host wiring assertions, not a Minecraft behavior test."""
from pathlib import Path
import unittest
HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class MaterialDeliveryWindowContractTest(unittest.TestCase):
    def test_grace_full_only_and_supply_unchanged(self):
        text = HOST.read_text(encoding='utf-8')
        body = text.split('private void requestMaterial(',1)[1].split('private void requestSupport(',1)[0]
        self.assertIn('qty,now,now+200)',body)
        self.assertIn('int receiptGrace=g.profile==DelegationProfile.FULL&&!g.cx0?400:0;',body)
        self.assertIn('g.materialDemands.request(need,receiptGrace)',body)
    def test_pickup_preference_does_not_override_emergency_or_native_advice(self):
        text=HOST.read_text(encoding='utf-8')
        self.assertIn('var receipts=actionable.stream().filter(c->w.receiptOffers.containsKey(c.offer().identity()))',text)
        self.assertIn('actionable.stream().noneMatch(c->scoped(w,mission.goal(),c)&&!w.receiptOffers.containsKey(c.offer().identity()))',text)
        self.assertIn('var decision=emergency.isPresent()?emergency:retrieval.isPresent()?retrieval:economicChoice',text)
        self.assertIn('w.group.materialDemands.close(m.id())',text)
