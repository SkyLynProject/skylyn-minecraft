package skylyn.minecraft.core;
import java.util.*;
public final class OrganizationDependencySmoke {
 static UUID id(){return UUID.randomUUID();}
 public static void main(String[] args){
   var ledger=new WarehouseLedger();var store=id();var task=id();var a=id();var b=id();var donor=id();var m=id();var next=id();
   String item="minecraft:oak_planks";long now=100;
   ledger.observe(store,Map.of(item,0),now,donor,id());
   assert ledger.provenance(store).orElseThrow().observer().equals(donor);
   var d=ledger.request(task,store,item,4,now,700).orElseThrow();
   assert ledger.request(task,store,item,4,now,700).orElseThrow().id().equals(d.id());
   assert ledger.attach(task,a,m,now);
   assert !ledger.attach(task,b,next,now);
   assert ledger.availableFor(store,item,a,m,now,60)==0;
   ledger.observe(store,Map.of(item,2),101);
   UUID effect=id();assert ledger.deposit(d.id(),donor,effect,2,2,101,60)==2;
   assert ledger.deposit(d.id(),donor,effect,2,2,101,60)==0;
   assert ledger.available(store,item,101,60)==0;
   assert ledger.availableFor(store,item,a,m,101,60)==2;
   assert ledger.reserve(store,item,b,next,1,101,200,60).isEmpty();
   var claim=ledger.reserveFor(store,item,a,m,2,101,200,60).orElseThrow();
   ledger.detach(m);
   assert !ledger.current(claim,102);
   assert ledger.dependency(task,102).orElseThrow().held()==2;
   assert ledger.prospective(task,store,item,102,60)==2;
   assert ledger.reserveFor(store,item,a,m,1,102,200,60).isEmpty();
   assert ledger.attach(task,b,next,102);
   assert ledger.availableFor(store,item,b,next,102,60)==2;
   var c=ledger.reserveFor(store,item,b,next,2,102,200,60).orElseThrow();
   assert ledger.confirm(c,2,1,1,102);
   assert !ledger.confirm(c,2,1,1,102);
   assert ledger.dependency(task,102).orElseThrow().received()==1;
   ledger.observe(store,Map.of(item,3),103);
   assert ledger.deposit(d.id(),donor,id(),2,2,103,60)==2;
   var c2=ledger.reserveFor(store,item,b,next,3,103,200,60).orElseThrow();
   assert ledger.confirm(c2,3,0,3,103);
   assert ledger.dependency(task,103).isEmpty();
   assert ledger.dependencies().get(0).state().equals("RECEIVED");
   var lost=ledger.request(task,store,item,2,104,700).orElseThrow();assert ledger.attach(task,b,next,104);
   ledger.observe(store,Map.of(item,2),104);assert ledger.deposit(lost.id(),donor,id(),2,2,104,60)==2;
   ledger.observe(store,Map.of(item,0),105);
   assert ledger.dependency(task,105).isEmpty();
   assert ledger.dependencies().get(1).state().equals("SOURCE_CHANGED");
   var exp=ledger.request(task,store,item,1,106,107).orElseThrow();
   assert ledger.attach(task,b,next,106);ledger.observe(store,Map.of(item,1),106);
   assert ledger.deposit(exp.id(),donor,id(),1,1,106,60)==1;
   assert ledger.available(store,item,108,60)==1;
   var knowledge=new OrganizationKnowledge();UUID gen=id();
   assert knowledge.activate(a,id())&&knowledge.activate(donor,gen);
   assert knowledge.observe(new OrganizationKnowledge.Assets(donor,gen,100,List.of(
     new OrganizationKnowledge.Slot("inventory:0",item,5,0,0,OrganizationKnowledge.Detail.PLAIN,"")),Set.of(),null,null));
   var data=new HashMap<String,Integer>();data.put(item,5);
   assert knowledge.publish(new OrganizationKnowledge.Member(donor,gen,100,data));
   data.put(item,99);
   assert knowledge.query(a,item,110,60,x->true).get(0).transferable().get(item)==5;
   assert knowledge.query(a,item,161,60,x->true).isEmpty();
   assert knowledge.query(a,item,110,60,x->false).isEmpty();
   assert !knowledge.publish(new OrganizationKnowledge.Member(donor,gen,99,Map.of(item,9)));
   knowledge.remove(donor,id());assert !knowledge.query(a,item,110,60,x->true).isEmpty();
   knowledge.remove(donor,gen);assert knowledge.query(a,item,110,60,x->true).isEmpty();
   // Compose the actual organization and placement contracts with a mock host.
   var org=new FacilityCommitment();
   var site=new PlacementInteraction.Site("test-world",4,64,0);
   var stub=org.ensure("table","minecraft:crafting_table",site).orElseThrow();
   UUID builder=id(),buildMission=id(),helper=id(),chest=id();
   assert org.attach("table",builder,buildMission).isPresent();
   var intent=new FacilityIntent(stub.id(),buildMission,site);
   assert intent.observe(0)==FacilityIntent.Condition.ACQUIRE_ITEM;
   var stock=new WarehouseLedger();stock.observe(chest,Map.of(),1);
   var need=stock.request(stub.id(),chest,item,4,1,601).orElseThrow();
   assert stock.attach(stub.id(),builder,buildMission,1);
   stock.observe(chest,Map.of(item,4),2);assert stock.deposit(need.id(),helper,id(),4,4,2,60)==4;
   assert org.current("table").orElseThrow().state()==FacilityCommitment.State.ACTIVE;
   var take=stock.reserveFor(chest,item,builder,buildMission,4,2,100,60).orElseThrow();
   assert stock.confirm(take,4,0,4,2);
   assert org.current("table").orElseThrow().state()==FacilityCommitment.State.ACTIVE;
   // Fixture models a separately confirmed crafting output. It does not test native crafting.
   assert intent.observe(1)==FacilityIntent.Condition.REACH_AND_PLACE;
   var port=new PlacementInteractionSmoke.Mock();
   FacilityCommitmentSmoke.bind(port,stub.id(),builder,buildMission,intent);
   var receipt=new PlacementInteraction(8).execute(port.proposal(),port);
   assert receipt.confirmed()&&org.accept(stub.id(),builder,buildMission,receipt,true);
   assert org.current("table").orElseThrow().state()==FacilityCommitment.State.ACCEPTED;
   System.out.println("PASS: advisory publication, stock protection, duplicate deposit, partial effects, handover, source contradiction, expiration");
 }
}
