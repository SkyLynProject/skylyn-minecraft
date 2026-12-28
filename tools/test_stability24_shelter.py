"""Static integration contracts; no Minecraft runtime inference."""
import unittest
from pathlib import Path
HOST=Path(__file__).resolve().parents[1]/'neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java'
class ShelterContract(unittest.TestCase):
    def test_productive_shell_retained(self):
        s=HOST.read_text().split('if(g.shelterProject!=null&&!g.shelterProject.terminal()&&now-g.shelterProgressAt>=4800',1)[1].split('planShelter(w);',1)[0]
        self.assertIn('WorkshopShelter.retainIncomplete(g.shelterProject)',s)
        self.assertIn('SHELTER_WORK_RETAINED',s)
        self.assertIn('now-g.shelterStallReportAt>=1200',s)
        self.assertIn('}else{\n       for(var cell:g.shelterProject.pending())',s)
    def test_service_trip_bound_and_rechecked(self):
        s=HOST.read_text()
        f=s.split('private boolean shelterServiceLive(',1)[1].split('private boolean districtDestinationLive(',1)[0]
        for token in ('project.id().equals(projectId)','currentObjective(w,goal)','w.group.profile.permits(goal)','land(w,dest)','walkStand(w,dest)','WorkshopShelter.serviceFaces','count(stock,work.material())>0'):
            self.assertIn(token,f)
        f=s.split('private boolean shelterServiceOffer(',1)[1].split('private void districtTripOffers(',1)[0]
        for token in ('shelterServiceLive(w,goal,dest,project.id())','":shelter-service:"+project.id()','expeditionStand(w,dest)','nextDistrictLeg(w,dest,true)','leadAllowed','ledger.free','w.cooldown','w.scopes'):
            self.assertIn(token,f)
        self.assertIn('if(shelterDistrictTrip(c))',s)
        self.assertIn('shelterServiceLive(w,goal,dest,UUID.fromString',s)
        self.assertIn('shelter_shell_and_access_observed',s)
