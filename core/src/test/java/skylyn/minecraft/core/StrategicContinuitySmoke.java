package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.StrategicStockAdvisor.State;
public final class StrategicContinuitySmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static UUID id(){return UUID.randomUUID();}
 static StrategicStockAdvisor.Assessment demand(int actual,int inbound,boolean complete,boolean forecast){
  return MinecraftKnowledge.stockDemand(new StrategicStockAdvisor.Input(16,actual,inbound,complete,forecast));
 }
 public static void main(String[] args){
  var actors=new ArrayList<UUID>();for(int i=0;i<16;i++)actors.add(id());
  var need=demand(4,0,true,true);check(need.state()==State.ACQUIRE&&need.actualDeficit()==12&&need.acquisitionDeficit()==12);
  var covered=demand(4,12,true,true);check(covered.state()==State.DELIVERY_PENDING&&covered.actualDeficit()==12&&covered.acquisitionDeficit()==0);
  check(demand(4,12,true,false).state()==State.ACQUIRE); // actual food stock policy
  check(demand(4,12,false,true).state()==State.INSPECT);
  check(demand(16,0,false,true).state()==State.SATISFIED); // confirmed lower bound suffices
  check(demand(4,0,true,true).state()==State.ACQUIRE); // forecast vanished
  var stock=new WarehouseLedger();var store=id();stock.observe(store,Map.of("minecraft:oak_log",4),0);
  check(stock.reserve(store,"minecraft:oak_log",actors.get(0),id(),12,0,20,60).isEmpty()); // forecast is not spendable
  var commitments=new SettlementCommitments();
  var g=new Goal(Purpose.SUPPLY,"materials",4,72,true,4,12);
  var mission=commitments.assign(actors.get(0),g,0).orElseThrow();var task=id();
  var retained=StrategicContinuity.finishLocalSlice(mission,task,covered,true,true).orElseThrow();
  check(retained.matches(mission,task,g,true));
  check(!retained.matches(mission,id(),g,true)&&!retained.matches(mission,null,g,true)&&!retained.matches(mission,task,g,false));
  check(StrategicContinuity.finishLocalSlice(mission,task,demand(16,0,true,true),true,true).isEmpty());
  check(StrategicContinuity.finishLocalSlice(mission,task,demand(4,12,false,true),true,true).isEmpty());
  check(StrategicContinuity.finishLocalSlice(mission,task,covered,false,true).isEmpty());
  // A continuation must not be added to the fresh admission portfolio.
  var fresh=List.of(new Goal(Purpose.DELIVER,"materials",1,95,true,16));
  for(int i=1;i<16;i++){
    var other=commitments.assign(actors.get(i),fresh.get(0),1).orElseThrow();
    check(!retained.matches(other,task,g,true));
  }
  commitments.close(mission.actor(),mission.id(),SettlementCommitments.State.PAUSED,"local slice ended");
  var replacement=commitments.assign(mission.actor(),g,2).orElseThrow();check(!retained.matches(replacement,task,g,true));
  var relay=new Goal(Purpose.REBALANCE,"materials",1,66,true,1);
  commitments.close(replacement.actor(),replacement.id(),SettlementCommitments.State.PAUSED,"test replacement");
  var haulMission=commitments.assign(actors.get(0),relay,3).orElseThrow();
  var hold=StrategicContinuity.retainNative(haulMission,StrategicContinuity.Reason.RESERVED_OR_PAID_HAUL,true,true).orElseThrow();
  check(hold.matches(haulMission,null,relay,true)&&!hold.matches(haulMission,null,relay,false));
  check(StrategicContinuity.retainNative(haulMission,StrategicContinuity.Reason.PAID_HEAT,true,true).isEmpty());
  check(StrategicContinuity.retainNative(haulMission,StrategicContinuity.Reason.RESERVED_OR_PAID_HAUL,false,true).isEmpty());
  var heatGoal=new Goal(Purpose.EQUIP,"pick",1,87,false,1);
  var heatMission=new SettlementCommitments.Mission(id(),actors.get(1),heatGoal,3,0,0,0,SettlementCommitments.State.ACTIVE,"");
  var heat=StrategicContinuity.retainNative(heatMission,StrategicContinuity.Reason.PAID_HEAT,true,true).orElseThrow();
  check(heat.matches(heatMission,null,heatGoal,true)&&!heat.matches(haulMission,null,heatGoal,true));
  System.out.println("StrategicContinuitySmoke OK: 16 identities, actual versus forecast, unknown stock, exact continuation, no new authorization, policy rejection");
 }
}
