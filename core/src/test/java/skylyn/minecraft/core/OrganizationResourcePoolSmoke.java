package skylyn.minecraft.core;
import java.util.*;

public final class OrganizationResourcePoolSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static UUID id(){return UUID.randomUUID();}
 public static void main(String[] args){
  var actors=new ArrayList<UUID>();for(int i=0;i<16;i++)actors.add(id());
  var stock=new WarehouseLedger();var store=id();var task=id();var oldMission=id();var nextMission=id();
  var item="minecraft:oak_planks";var owner=actors.get(0);var donor=actors.get(1);var successor=actors.get(2);
  var facility=new FacilityCommitment();
  var stub=facility.ensure("table","minecraft:crafting_table",new PlacementInteraction.Site("world",1,64,0)).orElseThrow();
  task=stub.id();
  check(facility.attach("table",owner,oldMission).isPresent());
  stock.observe(store,Map.of(),0);
  var d=stock.request(task,store,item,4,0,100).orElseThrow();
  check(stock.attach(task,owner,oldMission,0));
  stock.observe(store,Map.of(item,1),1);
  check(stock.deposit(d.id(),donor,id(),1,1,1,60)==1);
  check(facility.detach(task,oldMission,"vacancy"));stock.detach(oldMission);
  var vacant=(java.util.function.Predicate<WarehouseLedger.Dependency>)x->facility.current("table").filter(q->q.id().equals(x.task())&&q.state()==FacilityCommitment.State.PAUSED).isPresent()&&x.actor()==null;
  check(stock.donorNeed(donor,store,item,2).isEmpty());
  check(stock.donorNeed(donor,store,item,2,vacant).orElseThrow().id().equals(d.id()));
  stock.observe(store,Map.of(item,4),2);
  var receipt=id();
  check(stock.deposit(d.id(),donor,receipt,3,3,2,60,vacant)==3);
  check(stock.deposit(d.id(),donor,receipt,3,3,2,60,vacant)==0);
  check(stock.available(store,item,2,60)==0);
  for(int i=3;i<16;i++)check(stock.reserve(store,item,actors.get(i),id(),1,2,10,60).isEmpty());
  check(facility.attach("table",successor,nextMission).isPresent()&&stock.attach(task,successor,nextMission,3));
  check(stock.reserveFor(store,item,owner,oldMission,1,3,10,60).isEmpty());
  var take=stock.reserveFor(store,item,successor,nextMission,4,3,10,60).orElseThrow();
  check(stock.confirm(take,4,0,4,4));
  check(stock.dependencies().get(0).state().equals("RECEIVED")&&facility.current("table").orElseThrow().state()==FacilityCommitment.State.ACTIVE);
  // Two endpoint-disjoint transports can coexist, with separate actual stock.
  var pool=new RelayReservations(2);var from=id();var to=id();var otherFrom=id();var otherTo=id();var spare=id();
  var l1=pool.reserve(actors.get(4),from,to,5,30).orElseThrow();
  var l2=pool.reserve(actors.get(5),otherFrom,otherTo,5,30).orElseThrow();
  var haul1=new HaulTicket(actors.get(4),from,to,item,8,30);
  var haul2=new HaulTicket(actors.get(5),otherFrom,otherTo,"minecraft:iron_ingot",8,30);
  check(pool.retains(l1,haul1,5)&&pool.retains(l2,haul2,5));
  check(!pool.retains(l1,haul2,5));
  for(int i=6;i<16;i++)check(pool.reserve(actors.get(i),spare,id(),5,30).isEmpty());
  stock.observe(from,Map.of(item,16),5);stock.observe(otherFrom,Map.of("minecraft:iron_ingot",16),5);
  var q1=stock.reserve(from,item,actors.get(4),id(),8,5,30,60).orElseThrow();
  var q2=stock.reserve(otherFrom,"minecraft:iron_ingot",actors.get(5),id(),8,5,30,60).orElseThrow();
  check(stock.confirm(q1,16,8,8,6)&&haul1.pickup(6,true,8,8));
  check(stock.confirm(q2,16,8,8,6)&&haul2.pickup(6,true,8,8));
  check(pool.retains(l1,haul1,6)&&pool.retains(l2,haul2,6));
  pool.invalidate(to);haul1.cancel();
  check(haul1.state()==HaulTicket.State.CARGO_HELD&&haul1.cargo()==8&&!pool.retains(l1,haul1,7));
  check(pool.retains(l2,haul2,7)&&pool.locked(otherFrom,7));
  check(pool.reserve(actors.get(5),spare,id(),7,30).isEmpty());
  check(pool.reserve(actors.get(6),otherTo,spare,7,30).isEmpty());
  check(haul2.deliver(8,true,8,8));stock.observe(otherTo,Map.of("minecraft:iron_ingot",8),8);
  check(!pool.retains(l2,haul2,8));pool.release(l2);
  check(stock.snapshot(otherFrom).orElseThrow().stock().get("minecraft:iron_ingot")+stock.snapshot(otherTo).orElseThrow().stock().get("minecraft:iron_ingot")==16);
  check(pool.active(8).isEmpty());
  System.out.println("OrganizationResourcePoolSmoke OK: 16 identities, vacancy delivery, reserved handoff, endpoint-disjoint transport, cancellation isolation");
 }
}
