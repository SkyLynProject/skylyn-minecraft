package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public class PlayerAidIntegrationSmoke {
 public static void main(String[] args){
  for(int n:new int[]{4,16}){
   UUID owner=UUID.randomUUID(),actor=UUID.randomUUID(),store=UUID.randomUUID();String item="minecraft:bread";
   var request=new PlayerAidRequest(owner,"food",null,4,200);
   var warehouse=new WarehouseLedger();var missions=new SettlementCommitments();
   warehouse.observe(store,Map.of(item,20),0);
   var goal=new Goal(Purpose.PLAYER_AID,"food",1,84,true,1);
   var mission=missions.assign(actor,goal,0).orElseThrow();
   var claim=request.reserve(actor,item,"food",4,0).orElseThrow();
   int qty=PlayerAidAdvisor.shared(warehouse.available(store,item,0,100),32,5,4);
   assert qty==4;
   var stock=warehouse.reserve(store,item,actor,mission.id(),qty,0,100,100).orElseThrow();
   for(int i=1;i<n;i++){
    var peer=UUID.randomUUID();assert missions.assign(peer,goal,0).isEmpty();assert request.reserve(peer,item,"food",1,0).isEmpty();
   }
   assert warehouse.confirm(stock,20,16,4,1);
   assert request.delivered()==0&&missions.current(actor).orElseThrow().progress()==0;
   int botStock=8,playerStock=3;
   int total=16+botStock+playerStock;
   botStock-=4;playerStock+=4;
   assert request.confirm(claim,owner,4,4,2)&&request.state()==PlayerAidRequest.State.FULFILLED;
   var effect=UUID.randomUUID();assert missions.observe(actor,mission.id(),effect,true,1,"AID_DELIVERED").orElseThrow().progress()==1;
   assert missions.observe(actor,mission.id(),effect,true,1,"duplicate").isEmpty();
   assert missions.close(actor,mission.id(),SettlementCommitments.State.ACCEPTED,"done").isPresent();
   assert 16+botStock+playerStock==total;
   // Threat after source debit leaves physical cargo with the member and no request delivery credit.
   var pending=new PlayerAidRequest(owner,"food",null,4,200);
   var first=pending.reserve(actor,item,"food",4,3).orElseThrow();
   pending.release(first);assert pending.delivered()==0&&!pending.valid(first,4);
   var replacement=pending.reserve(actor,item,"food",4,4).orElseThrow();
   assert !pending.confirm(first,owner,4,4,5)&&pending.valid(replacement,5);
  }
  System.out.println("PlayerAidIntegrationSmoke OK");
 }
}
