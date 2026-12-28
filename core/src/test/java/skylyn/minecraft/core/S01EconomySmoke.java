package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class S01EconomySmoke {
 public static void main(String[] args){
  var deliver=new Goal(Purpose.DELIVER,"materials",1,95,true,16);
  var shelter=new Goal(Purpose.INFRASTRUCTURE,"shelter",2,79,false,1);
  var equip=new Goal(Purpose.EQUIP,"basic_pick",1,88,false,4);
  var bids=List.of(new CollectiveWorkAdvisor.Bid(deliver,2,75,false,0),
     new CollectiveWorkAdvisor.Bid(shelter,2,70,false,0));
  var old=CollectiveWorkAdvisor.rankForAssignment(bids,List.of(),16);
  assert old.get(0).bid().goal().equals(deliver); // old ranking reproduces generic storage preference
  var cargo=Map.of(deliver.key(),Set.of("minecraft:birch_planks"));
  var local=Map.of(shelter.key(),Set.of("minecraft:birch_planks"));
  var next=CollectiveWorkAdvisor.preferDirectUse(old,cargo,local);
  assert next.get(0).bid().goal().equals(shelter)&&next.size()==old.size();
  assert CollectiveWorkAdvisor.preferDirectUse(old,cargo,Map.of(shelter.key(),Set.of("minecraft:cobblestone"))).equals(old);
  assert CollectiveWorkAdvisor.preferDirectUse(old,cargo,Map.of()).equals(old);
  var requested=CollectiveWorkAdvisor.rankForAssignment(List.of(
       new CollectiveWorkAdvisor.Bid(deliver,2,75,true,24),
       new CollectiveWorkAdvisor.Bid(shelter,2,70,false,0)),List.of(),16);
  assert requested.get(0).bid().goal().equals(deliver);
  assert CollectiveWorkAdvisor.preferDirectUse(requested,cargo,local).equals(requested);
  var uncertain=CollectiveWorkAdvisor.rankForAssignment(List.of(
       bids.get(0),new CollectiveWorkAdvisor.Bid(shelter,1,70,false,0)),List.of(),16);
  assert CollectiveWorkAdvisor.preferDirectUse(uncertain,cargo,local).equals(uncertain);
  var emergency=new Goal(Purpose.INFRASTRUCTURE,"escape",1,120,false,1);
  var rankedEmergency=CollectiveWorkAdvisor.rankForAssignment(List.of(bids.get(0),bids.get(1),new CollectiveWorkAdvisor.Bid(emergency,3,80,false,32)),List.of(),16);
  assert CollectiveWorkAdvisor.preferDirectUse(rankedEmergency,cargo,local).get(0).bid().goal().equals(emergency);
  assert StrategicStockAdvisor.committedDelivery(76,4,16,64,false,true)==0;
  assert StrategicStockAdvisor.committedDelivery(76,4,16,0,true,true)==0;
  assert StrategicStockAdvisor.committedDelivery(76,4,16,64,true,false)==0;
  assert StrategicStockAdvisor.committedDelivery(10,4,16,3,true,true)==3;
  assert StrategicStockAdvisor.committedDelivery(10,4,16,64,true,true)==6;
  assert StrategicStockAdvisor.committedDelivery(3,4,16,64,true,true)==0;
  var phantom=StrategicStockAdvisor.assess(new StrategicStockAdvisor.Input(16,0,76,true,true));
  assert phantom.state()==StrategicStockAdvisor.State.DELIVERY_PENDING;
  var actual=StrategicStockAdvisor.assess(new StrategicStockAdvisor.Input(16,0,0,true,true));
  assert actual.state()==StrategicStockAdvisor.State.ACQUIRE&&actual.acquisitionDeficit()==16;
  var partial=StrategicStockAdvisor.assess(new StrategicStockAdvisor.Input(16,4,6,true,true));
  assert partial.actualDeficit()==12&&partial.acquisitionDeficit()==6;
  assert withdrawalNeed(1,0,2)==1;
  assert withdrawalNeed(2,0,2)==0;
  assert withdrawalNeed(1,3,2)==2;
  assert withdrawalNeed(1,Integer.MAX_VALUE,2)==1;
  assert withdrawalNeed(1,Integer.MAX_VALUE,0)==0;
  // Actual stock still belongs to the existing warehouse ledger. Only the
  // expired request slot reopens; no credit from old receipts or goods is invented.
  var board=new MaterialDemandBoard();var m=UUID.randomUUID();var r=UUID.randomUUID();var d=UUID.randomUUID();var store=UUID.randomUUID();
  var n=new MaterialDemandBoard.Need(m,r,store,"wood","materials",3,10,20);
  assert board.request(n);
  assert board.deposited(m,d,store,"wood","materials",1,1,15,x->true)==1;
  assert !board.canRequest(m);
  assert board.active(21,x->true).isEmpty()&&board.canRequest(m);
  assert board.received(m,r,UUID.randomUUID(),store,"wood",1,1,21,x->true)==0;
  assert board.request(new MaterialDemandBoard.Need(m,r,store,"wood","materials",2,21,30));
  assert board.match(d,store,"wood","materials",22,x->true).orElseThrow().quantity()==2;
  assert board.deposited(m,d,store,"wood","materials",2,2,23,x->true)==2;
  assert board.received(m,r,UUID.randomUUID(),store,"wood",2,2,24,x->true)==2;
  assert board.canRequest(m);
  System.out.println("S01-I: actual admitted alternatives, explicit donor preservation, no uncommitted forecast, absolute receipt target, bounded request expiry");
 }
}
