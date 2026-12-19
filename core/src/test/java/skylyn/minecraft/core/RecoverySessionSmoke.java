package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecoveryRecord.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public class RecoverySessionSmoke {
 public static void main(String[] args){
  for(int n:new int[]{4,16}){
   UUID owner=UUID.randomUUID(),group=UUID.randomUUID(),store=UUID.randomUUID(),actor=UUID.randomUUID();
   String world="minecraft:overworld",item="minecraft:iron_ingot";
   var home=new WorldMemory.Pos(0,64,0);var chest=new WorldMemory.Pos(2,64,0);
   var identity=new Identity(actor,owner,group,world,DelegationProfile.PRODUCTION,home,home);
   var marker=new Facility(group,owner,store,world,chest,"minerals");
   var old=new WarehouseLedger();var oldMissions=new SettlementCommitments();
   var goal=new Goal(Purpose.SUPPLY,"minerals",4,80,true,1);
   var prior=oldMissions.assign(actor,goal,0).orElseThrow();
   old.observe(store,Map.of(item,20),0);
   var oldClaim=old.reserve(store,item,actor,prior.id(),4,0,100,100).orElseThrow();
   var board=new SharedFacilityBoard<WorldMemory.Pos>();var stock=new WarehouseLedger();var missions=new SettlementCommitments();
   var farm=new FarmLedger<WorldMemory.Pos>();var tasks=new WorkDirector.Ledger();
   for(int i=0;i<n;i++){
    UUID peer=i==0?actor:UUID.randomUUID();
    var recovered=new Identity(peer,owner,group,world,DelegationProfile.PRODUCTION,home,home);
    assert recovered.admits(peer,owner,world,home,true,true);
    assert missions.current(peer).isEmpty()&&tasks.current(peer).isEmpty();
   }
   assert board.snapshot().isEmpty()&&farm.snapshot().isEmpty();
   assert stock.available(store,item,1,100)==0&&!stock.current(oldClaim,1);
   assert !stock.confirm(oldClaim,20,16,4,1);
   assert !board.recover("minerals",chest,false);
   assert marker.matches(identity,world,chest);
   assert board.recover("minerals",chest,true);
   assert !board.recover("minerals",new WorldMemory.Pos(3,64,0),true);
   assert !board.recover("food",chest,true);
   assert stock.available(store,item,2,100)==0; // facility identity never creates stock
   stock.observe(store,Map.of(item,16),2);
   assert stock.available(store,item,2,100)==16;
   assert !stock.confirm(oldClaim,16,12,4,2); // old claim cannot replay
   var current=missions.assign(actor,goal,2).orElseThrow();
   assert !current.id().equals(prior.id())&&current.progress()==0;
   var fresh=stock.reserve(store,item,actor,current.id(),4,2,100,100).orElseThrow();
   assert !fresh.id().equals(oldClaim.id())&&stock.confirm(fresh,16,12,4,3);
   assert stock.available(store,item,3,100)==12;
   var audit=new Checkpoint(prior.id().toString(),"old-task","RELAY_TRANSIT",item,4,4,CargoState.IN_TRANSIT,UUID.randomUUID(),1);
   assert review(audit,4)==Disposition.COUNT_MATCH; // no old mission or furnace batch reconstructed
   assert review(audit,0)==Disposition.COUNT_CHANGED;
   assert missions.current(actor).orElseThrow().progress()==0;
   assert farm.snapshot().isEmpty();
   var blocked=new SharedFacilityBoard<WorldMemory.Pos>();
   assert blocked.reserve("minerals",actor,2,100);
   assert !blocked.recover("minerals",chest,true); // cannot override current construction lease
  }
  System.out.println("RecoverySessionSmoke OK");
 }
}
