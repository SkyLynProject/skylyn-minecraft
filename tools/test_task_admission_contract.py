"""Host wiring contract; complements TaskAdmissionTest's real-ledger fault injection.

The provisional scope is deliberately limited to claims and observations, not
physical state changes. Check that each successful reservation registers its
exact release before the next gate or observation can abort admission.
"""
from pathlib import Path
import unittest


HOST = Path(__file__).resolve().parents[1] / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"


class TaskAdmissionContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text(encoding="utf-8")

    def between(self, start, end):
        return self.host.split(start, 1)[1].split(end, 1)[0]

    def ordered(self, source, *tokens):
        offset = 0
        for token in tokens:
            index = source.find(token, offset)
            self.assertGreaterEqual(index, 0, f"missing/out-of-order admission operation: {token}")
            offset = index + len(token)

    def test_execution_and_spatial_claims_are_provisional(self):
        scope = self.between("try(var admission=new TaskAdmission()){",
                             "w.task=task;admission.commit();")
        self.ordered(scope, "w.group.board.reserve(role,",
                     "admission.onRollback(()->w.group.board.release(role,",
                     "w.group.facilityPlan.site(role)",
                     "ledger.start(a.getUUID(),",
                     "admission.onRollback(()->ledger.finish(task))",
                     "known(w,c.pos())", "targetClaims.claim(",
                     "admission.onRollback(()->targetClaims.release(a.getUUID(),task.id()))",
                     'report(w,"L3_TARGET_CLAIM"',
                     "startAid(w,c,mission,now,admission)",
                     "startRelay(w,c,mission,now,admission)",
                     "provisionalStock(w,admission,reserved)",
                     "int beforeItem=", "w.selected=c;", 'w.phase="START"')
        self.assertNotIn("advance(w)", scope)
        self.assertNotIn("w.task=", scope)
        after = self.host.split("w.task=task;admission.commit();", 1)[1]
        self.ordered(after, "w.intent.begin(w.task.id()", "researchBegin(w)", "advance(w)")

    def test_player_request_and_stock_claims_rollback_independently(self):
        aid = self.between("private boolean startAid(", "private boolean aidLive(")
        self.ordered(aid, "req.reserve(", "admission.onRollback(()->req.release(claim))",
                     "w.group.stock.reserve(", "provisionalStock(w,admission,reserved)",
                     "new PlayerAid(", "admission.onRollback(()->{if(w.aid==aid)w.aid=null;})",
                     "w.aid=aid;")
        stock = self.between("private static void provisionalStock(", "private boolean startAid(")
        self.ordered(stock, "admission.onRollback(", "w.group.stock.release(claim)",
                     "Objects.equals(w.stockClaim,claim)", "w.stockClaim=null", "w.stockClaim=claim")
        self.assertNotIn("uncertain()", aid)
        self.assertNotIn("confirm(", aid)

    def test_relay_claims_are_registered_before_native_inventory_observation(self):
        relay = self.between("private boolean startRelay(", "private boolean relayLive(")
        self.ordered(relay, "w.group.relayLocks.reserve(",
                     "admission.onRollback(()->w.group.relayLocks.release(lease))",
                     "w.group.stock.reserve(", "provisionalStock(w,admission,stock)",
                     "w.actor.inventory().stage()", "new Relay(",
                     "admission.onRollback(()->{if(w.relay==relay)w.relay=null;})", "w.relay=relay;")
        self.assertNotIn("confirm(", relay)

    def test_full_revocation_closes_actual_current_ledger_entry(self):
        revoke = self.between("private void revoke(SkyLynMod.Actor a,String reason){", "void close(){")
        self.ordered(revoke, "w.group.stock.releaseActor(a.getUUID())", "halt(w)",
                     "w.group.board.releaseActor(a.getUUID())",
                     "ledger.current(a.getUUID()).ifPresent(ledger::finish)", "w.task=null")


if __name__ == "__main__":
    unittest.main()
