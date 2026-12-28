"""Host wiring checks; these do not execute Minecraft transfers."""
from pathlib import Path
import unittest
HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class MaterialReceiptContractTest(unittest.TestCase):
    def test_receipt_uses_existing_local_candidates(self):
        text = HOST.read_text(encoding='utf-8')
        body = text.split('private void materialReceiptOffers(', 1)[1].split('private Optional<MaterialDemandBoard.Need>', 1)[0]
        for check in ('scoped(w,m.goal(),c)||protectedWithdrawal(w,c)||urgentFood(w,c)||!candidateLive(w,c)', 'need.store().equals(wh.store())', 'w.group.stock.available(wh.store(),c.item(),now,STOCK_AGE)', 'w.receiptOffers.put(c.offer().identity(),receipt)'):
            self.assertIn(check, body)
        self.assertIn('ruleOffers(w,out,stock);materialReceiptOffers(w,out,stock)', text)
        self.assertIn('w.scopes.clear();w.receiptOffers.clear()', text)
    def test_receipt_revalidated_before_reservation_and_writes(self):
        text = HOST.read_text(encoding='utf-8')
        self.assertIn('receipt.sameRequest(expected)', text)
        self.assertIn('materialReceiptLimit(w,receipt,CraftBackend.plainStock(a.inventory().stage()),qty,now)', text)
        body = text.split('private String transfer(Worker w,Candidate c)', 1)[1]
        self.assertLess(body.index('materialReceiptLimit(w,receipt,CraftBackend.plainStock(w.actor.inventory().stage())'), body.index('StorageExecution.write(dest.identity(),chest)'))
        self.assertLess(body.index('w.group.stock.confirm(w.stockClaim'), body.index('w.group.materialDemands.received('))
        self.assertIn('n=Math.min(n,receiptLimit)', body)
