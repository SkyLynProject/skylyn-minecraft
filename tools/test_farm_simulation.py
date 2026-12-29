import pathlib
import unittest
from testbed_crop_fixture import evaluate_ticket
ROOT=pathlib.Path(__file__).resolve().parents[1]
HOST=ROOT/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host'
class FarmSimulationTest(unittest.TestCase):
    def test_ticket_probe_requires_native_growth_and_release_without_players(self):
        p=dict(tick=24000,age=0,players=0,playerList=0,nearestFake=False,randomTickSpeed=3,block='minecraft:wheat',loaded=True,forceTicks=True)
        grown=dict(p,tick=48000,age=5);released=dict(grown,forceTicks=False)
        self.assertTrue(all(c['ok'] for c in evaluate_ticket(dict(p,forceTicks=False),p,grown,released,24000)))
        for bad in (dict(grown,players=1),dict(grown,age=0),dict(grown,forceTicks=False),dict(grown,randomTickSpeed=100)):
            self.assertFalse(all(c['ok'] for c in evaluate_ticket(p,p,bad,released,24000)))
        self.assertFalse(all(c['ok'] for c in evaluate_ticket(p,p,grown,grown,24000)))
    def test_opt_in_and_runtime_lifecycle(self):
        m=(HOST/'SkyLynMod.java').read_text();f=(HOST/'FarmSimulation.java').read_text()
        for text in ('Boolean.getBoolean(PROPERTY)','helper.removeAllTickets(owner)','add, true)'):self.assertIn(text,f)
        for text in ('bus.addListener(FarmSimulation::register)','FarmSimulation.enabled()?settlement.farmSimulationSites():java.util.List.of()','farmSimulation.close()'):self.assertIn(text,m)
        self.assertNotIn('FakePlayer',f)
    def test_native_eligibility_has_no_actor_knowledge_or_effect_writes(self):
        s=(HOST/'SettlementSession.java').read_text().split('Set<FarmSimulation.Site> farmSimulationSites(){',1)[1].split('/** Live OA',1)[0]
        for text in ('live(w)','DelegationProfile.FULL','FarmLedger.Stage.PLANTED','hasChunkAt(p)','is(Blocks.WHEAT)','is(Blocks.FARMLAND)','land(w,p)&&land(w,p.below())','getPlayersCloseForSpawning(chunk)'):self.assertIn(text,s)
        for text in ('setBlock(','.farm.observe(', 'randomTick(', 'report(w,'):self.assertNotIn(text,s)
