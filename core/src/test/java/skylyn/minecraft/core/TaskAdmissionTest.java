package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.WorkDirector.Kind.*;
import static skylyn.minecraft.core.LocalTargetClaims.Kind.*;

/** Real L2 ledgers with deterministic denial/exception injection before publication. */
public final class TaskAdmissionTest {
 private static final WorkDirector.Offer OFFER=new WorkDirector.Offer(ACQUIRE,"target",10,1,true,true);
 private static final String ITEM="minecraft:oak_log",KEY="overworld:target";
 private static final Cell ROOT=new Cell(0,64,0);
 private static final class Injected extends RuntimeException{}
 private static final class Fixture {
  final UUID actor=UUID.randomUUID(),peer=UUID.randomUUID(),mission=UUID.randomUUID(),store=UUID.randomUUID(),destination=UUID.randomUUID();
  final WorkDirector.Ledger ledger=new WorkDirector.Ledger();
  final SharedFacilityBoard<Cell> facilities=new SharedFacilityBoard<>();
  final LocalTargetClaims targets=new LocalTargetClaims();
  final WarehouseLedger stock=new WarehouseLedger();
  final RelayReservations relays=new RelayReservations(2);
  final PlayerAidRequest aid=new PlayerAidRequest(UUID.randomUUID(),"wood",ITEM,4,1000);
  final WorkDirector.Ledger.Task peerTask;
  final WarehouseLedger.Claim peerStock;
  WorkDirector.Ledger.Task task;
  WarehouseLedger.Claim claim;
  RelayReservations.Lease relay;
  PlayerAidRequest.Claim aidClaim;
  Fixture(){
   stock.observe(store,Map.of(ITEM,12),0);
   peerStock=stock.reserve(store,ITEM,peer,null,2,1,100,100).orElseThrow();
   peerTask=ledger.start(peer,OFFER,"peer-block",1).orElseThrow();
   assert ledger.reserveDrop(peerTask,"peer-drop");
   assert facilities.reserve("peer-role",peer,1,100);
   assert targets.claim(peer,peerTask.id(),TREE,Set.of(ROOT.offset(20,0,0)),1);
  }
  int stages(String kind){return switch(kind){case "take"->3;case "aid-held"->3;case "aid-store","relay"->4;case "tree"->3;default->throw new AssertionError();};}
  boolean stop(int stage,int fail,boolean exception){
   if(stage!=fail)return false;
   if(exception)throw new Injected();
   return true;
  }
  // Mirrors the acquisition ordering: facility -> execution -> specific claim
  // -> optional stock, with a native-free staging step before publication.
  boolean attempt(String kind,int fail,boolean exception){
   try(var admission=new TaskAdmission()){
    int stage=0;
    if(!facilities.reserve("table",actor,2,100))return false;
    admission.onRollback(()->facilities.release("table",actor));
    if(stop(++stage,fail,exception))return false;
    task=ledger.start(actor,OFFER,KEY,2).orElseThrow();
    final var t=task;
    admission.onRollback(()->ledger.finish(t));
    if(stop(++stage,fail,exception))return false;
    if(kind.equals("tree")){
     assert targets.claim(actor,t.id(),TREE,Set.of(ROOT),2);
     admission.onRollback(()->targets.release(actor,t.id()));
     if(stop(++stage,fail,exception))return false;
    }
    if(kind.startsWith("aid")){
     aidClaim=aid.reserve(actor,ITEM,"wood",4,2).orElseThrow();
     final var a=aidClaim;
     admission.onRollback(()->aid.release(a));
     if(stop(++stage,fail,exception))return false;
    }
    if(kind.equals("relay")){
     relay=relays.reserve(actor,store,destination,2,100).orElseThrow();
     final var r=relay;
     admission.onRollback(()->relays.release(r));
     if(stop(++stage,fail,exception))return false;
    }
    if(Set.of("take","aid-store","relay").contains(kind)){
     claim=stock.reserve(store,ITEM,actor,mission,3,2,100,100).orElseThrow();
     final var c=claim;
     admission.onRollback(()->stock.release(c));
     if(stop(++stage,fail,exception))return false;
    }
    if(stop(stage+1,fail,exception))return false; // exception during final metadata read
    admission.commit();return true;
   }
  }
  void assertFree(){
   assert ledger.current(actor).isEmpty()&&ledger.free(KEY);
   assert facilities.mayBuild("table",peer,3)&&targets.available(peer,TREE,Set.of(ROOT),3);
   assert !aid.busy(3)&&aid.delivered()==0&&aid.remaining()==4&&aid.state()==PlayerAidRequest.State.OPEN;
   assert relays.available(actor,store,destination,3);
   assert stock.available(store,ITEM,3,100)==10&&stock.snapshot(store).orElseThrow().stock().get(ITEM)==12;
   assert stock.current(peerStock,3)&&ledger.current(peer).orElseThrow().equals(peerTask)&&ledger.ownsDrop(peerTask,"peer-drop");
   assert !facilities.mayBuild("peer-role",actor,3)&&targets.owns(peer,peerTask.id(),ROOT.offset(20,0,0));
  }
  void finishNormally(){
   if(claim!=null)stock.release(claim);
   if(relay!=null)relays.release(relay);
   if(aidClaim!=null)aid.release(aidClaim);
   targets.release(actor,task.id());facilities.release("table",actor);assert ledger.finish(task);
  }
 }
 public static void main(String[] args){
  int rollbackCases=0;
  for(String kind:List.of("tree","take","aid-held","aid-store","relay")){
   var fixture=new Fixture();
   for(int fail=1;fail<=fixture.stages(kind)+1;fail++)for(boolean exception:List.of(false,true)){
    try{assert !fixture.attempt(kind,fail,exception);assert !exception;}
    catch(Injected ex){assert exception;}
    fixture.assertFree();rollbackCases++;
    // The same Actor may take another task immediately; no stale lock survives.
    assert fixture.attempt(kind,0,false);
    assert fixture.ledger.current(fixture.actor).orElseThrow().equals(fixture.task)&&!fixture.ledger.free(KEY);
    if(fixture.claim!=null&&Set.of("take","aid-store","relay").contains(kind))assert fixture.stock.current(fixture.claim,3);
    if(kind.equals("tree"))assert fixture.targets.owns(fixture.actor,fixture.task.id(),ROOT);
    if(kind.startsWith("aid"))assert fixture.aid.valid(fixture.aidClaim,3);
    if(kind.equals("relay"))assert fixture.relays.valid(fixture.relay,3);
    fixture.finishNormally();fixture.assertFree();
   }
  }
  var order=new ArrayList<Integer>();
  try(var admission=new TaskAdmission()){
   admission.onRollback(()->order.add(1));
   admission.onRollback(()->{order.add(2);throw new IllegalStateException("second");});
   admission.onRollback(()->{order.add(3);throw new IllegalArgumentException("third");});
  }catch(IllegalArgumentException ex){assert ex.getSuppressed().length==1;}
  assert order.equals(List.of(3,2,1));
  var committed=new TaskAdmission();committed.onRollback(()->{throw new AssertionError("committed rollback");});
  committed.commit();committed.close();committed.close();
  // Durable deposited obligations are not cancelled by rolling back a withdrawal.
  var f=new Fixture();
  var stable=UUID.randomUUID();
  var dependency=f.stock.request(stable,f.store,ITEM,5,1,100).orElseThrow();
  assert f.stock.attach(stable,f.actor,f.mission,1);
  assert f.stock.deposit(dependency.id(),f.peer,UUID.randomUUID(),5,5,2,100)==5;
  try(var admission=new TaskAdmission()){
   var claim=f.stock.reserveFor(f.store,ITEM,f.actor,f.mission,3,2,100,100).orElseThrow();
   assert f.stock.dependencyFor(claim).orElseThrow().equals(dependency.id());
   admission.onRollback(()->f.stock.release(claim));
  }
  var current=f.stock.dependency(stable,3).orElseThrow();
  assert current.held()==5&&current.received()==0&&current.mission().equals(f.mission);
  assert f.stock.reserveFor(f.store,ITEM,f.actor,f.mission,5,3,100,100).isPresent();
  // Old target cleanup must not remove a later task's footprint.
  var t1=UUID.randomUUID();var t2=UUID.randomUUID();
  assert f.targets.claim(f.actor,t1,TREE,Set.of(ROOT),2);
  assert f.targets.release(f.actor,t1);
  assert f.targets.claim(f.actor,t2,TREE,Set.of(ROOT),3);
  assert !f.targets.release(f.actor,t1)&&f.targets.owns(f.actor,t2,ROOT);
  System.out.println("PASS: "+rollbackCases+" denial/exception cases, immediate readmission, commit, peer/obligation isolation and stale target release");
 }
}
