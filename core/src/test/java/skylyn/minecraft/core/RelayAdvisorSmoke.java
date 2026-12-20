package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public class RelayAdvisorSmoke {
 public static void main(String[] args){
  UUID a=UUID.randomUUID(),b=UUID.randomUUID();
  var source=new RelayAdvisor.Store(a,"materials",true,0,Map.of("minecraft:oak_log",40));
  var dest=new RelayAdvisor.Store(b,"materials#2",true,2,Map.of("minecraft:oak_log",4));
  var p=RelayAdvisor.advise(List.of(source,dest)).get(0);
  assert p.source().equals(a)&&p.destination().equals(b)&&p.quantity()==16;
  assert RelayAdvisor.advise(List.of(source,new RelayAdvisor.Store(b,"materials#2",true,1,Map.of()))).isEmpty();
  assert RelayAdvisor.advise(List.of(new RelayAdvisor.Store(a,"materials",true,1,Map.of("minecraft:oak_log",40)),dest)).isEmpty();
  assert RelayAdvisor.advise(List.of(source,new RelayAdvisor.Store(b,"materials#2",false,1,Map.of()))).isEmpty();
  assert RelayAdvisor.advise(List.of(source,new RelayAdvisor.Store(b,"materials#2",true,0,Map.of()))).isEmpty();
  assert RelayAdvisor.advise(List.of(source,new RelayAdvisor.Store(b,"minerals",true,1,Map.of()))).isEmpty();
  assert RelayAdvisor.advise(List.of(new RelayAdvisor.Store(a,"food",true,0,Map.of("bread",40)),new RelayAdvisor.Store(b,"food#2",true,1,Map.of()))).isEmpty();
  assert RelayAdvisor.advise(List.of(new RelayAdvisor.Store(a,"materials",true,1,Map.of("minecraft:oak_log",24)),new RelayAdvisor.Store(b,"materials#2",true,1,Map.of("minecraft:oak_log",20)))).isEmpty();
  var relay=new Option(WorkDirector.Kind.HAUL,"materials","warehouse-relay",false,false);
  var ordinary=new Option(WorkDirector.Kind.HAUL,"materials",null,false,false);
  var goal=new Goal(Purpose.REBALANCE,"materials",1,66,true,1);
  assert allows(goal,relay)&&direct(goal,relay)&&!allows(goal,ordinary);
  for(Purpose purpose:Purpose.values())if(purpose!=Purpose.REBALANCE)assert !allows(new Goal(purpose,"materials",1,66,true,1),relay);
  assert DelegationProfile.FULL.permits(goal)&&DelegationProfile.PRODUCTION.permits(goal)&&DelegationProfile.LOGISTICS.permits(goal);
  assert !DelegationProfile.FOOD.permits(goal)&&!DelegationProfile.EXPLORATION.permits(goal)&&!DelegationProfile.GUARD.permits(goal);
  System.out.println("RelayAdvisorSmoke OK");
 }
}
