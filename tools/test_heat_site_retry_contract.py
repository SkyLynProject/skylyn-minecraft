"""Host wiring guards, not a native integration test."""
from pathlib import Path
import unittest

HOST = Path(__file__).resolve().parents[1] / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host'

class HeatSiteRetryContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = (HOST / 'SettlementSession.java').read_text(encoding='utf-8')
        cls.native = (HOST / 'NativeHeat.java').read_text(encoding='utf-8')

    def between(self, start, end):
        return self.host.split(start, 1)[1].split(end, 1)[0]

    def test_shared_negative_availability_on_all_three_planning_paths(self):
        self.assertIn('final HeatSiteRetry<BlockPos> heatRetry=new HeatSiteRetry<>();', self.host)
        self.assertEqual(self.host.count('boolean furnace=furnaceAvailable(w);'), 2)
        self.assertIn('boolean heat=furnaceAvailable(w);', self.host)
        body = self.between('private boolean furnaceAvailable(', 'private void deferHeatSite(')
        for check in ('uncertainHeatSites.contains(p)', 'w.group.heat==null', 'smelt.reserved', 'heatRetry.mayRetry(heatSite(w,p)'):
            self.assertIn(check, body)

    def test_review_read_only_and_authorized(self):
        body = self.between('private void reviewHeatSite(', 'private boolean furnaceAuthorized(')
        for check in ('furnaceAvailable(w)', 'live(w)', 'ledger.free(claim(w,p))', 'furnaceAuthorized(w,p)', 'FurnaceBackend.access(w.actor,p)', 'NativeHeat.slotsEmpty(exact)', 'verifiedAvailable(site)', 'production_credit=0'):
            self.assertIn(check, body)
        for mutation in ('removeItem(', 'setItem(', 'inventory().commit(', 'inspectCollect(', 'NativeHeat.load('):
            self.assertNotIn(mutation, body)
        self.assertIn('reviewHeatSite(w);', self.between('private void refreshFacilities(', 'private static boolean shareablePick('))

    def test_load_gate_is_not_a_collection_gate(self):
        allowed = self.between('private boolean allowed(', 'if(directedTrip(c)&&!leadAllowed(')
        self.assertLess(allowed.index('if(collectHeat(c))'), allowed.index('if(heatLoad(c)'))
        body = self.between('if(heatLoad(c)||collectHeat(c)){', 'boolean ruleCraft=')
        self.assertIn('if(heatLoad(c)&&', body)
        self.assertIn('if(!w.group.heatRetry.mayRetry(site,now))', body)
        self.assertLess(body.index('heatRetry.mayRetry(site,now)'), body.index('NativeHeat.load('))
        self.assertIn('if(result.equals("FURNACE_OCCUPIED"))deferHeatSite(w,site,result);', body)
        self.assertIn('if(result.contains("UNKNOWN"))w.group.uncertainHeatSites.add', body)
        self.assertIn('new Heating(c.pos().immutable(),f,work,site)', body)

    def test_abandonment_does_not_transfer_contents(self):
        for reason in ('LEASE_LOST', 'EXPIRED_OR_AUTHORITY_LOST', 'MISSION_CLOSED'):
            self.assertIn('deferHeatSite(w,h.site(),"' + reason + '")', self.host)
        body = self.between('private void deferHeatSite(', 'private void reviewHeatSite(')
        self.assertIn('site.equals(heatSite(w,site.position()))', body)
        self.assertIn('native_contents_retained=true', body)
        self.assertIn('if(!slotsEmpty(exact))return "FURNACE_OCCUPIED";', self.native)
        self.assertIn('||!slotsEmpty(exact))return "HEAT_ADMISSION_CHANGED";', self.native)
        self.assertIn('reason=native_contents_or_heat retained=true', self.host)

if __name__ == '__main__':
    unittest.main()
