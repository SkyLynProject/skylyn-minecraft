package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.ProjectCoordinationSmoke.*;

public final class IntegrationBoundarySmoke {
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var id=UUID.randomUUID();
  cp.create(id,ProjectLedger.ProjectType.FORESTRY,"home","forest",Map.of("log",1L),"WORK",16,0);cp.start(id,0);
  var plans=new ArrayList<ProjectPlan>();
  for(int i=0;i<16;i++){
   var actor=UUID.randomUUID();var p=cp.bindWorker(id,actor,1);var plan=plan(cp,p,actor,2);cp.submitPlan(plan);plans.add(plan);
  }
  var first=plans.get(0);
  var changing=new ProjectControlPlane.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan p,List<ProjectDirective> ds){
    cp.issueDirective(new ProjectDirective(UUID.randomUUID(),id,ProjectDirective.Type.CONSTRAINT,"new hard limit",1,3,100));
    return ProjectCoordinationSmoke.checks();
   }
   public boolean submit(ProjectAction a){throw new AssertionError("admission with stale constraints");}
  };
  fails(()->cp.submitAction(action(first,3),3,changing));
  check(cp.pendingActions().isEmpty());
  for(var p:plans)check(cp.plan(p.actor()).orElseThrow().equals(p));
  for(int i=0;i<5000;i++)cp.reportBlocked(first,"diagnostic only",4+i);
  var events=cp.eventsAfter(0);check(events.size()==4096&&cp.firstRetainedSequence()==events.get(0).sequence()&&cp.firstRetainedSequence()>1);
  check(cp.ledger().get(id).orElseThrow().workers().size()==16);
  var journal=new ForestryWorkJournal(16);
  var bindings=new ArrayList<ForestryWorkJournal.Binding>();
  var targets=new ArrayList<ForestryWorkJournal.Target>();
  for(int i=0;i<16;i++){
   var p=plans.get(i);var target=new ForestryWorkJournal.Target(new Cell(i,64,0),"world:site"+i,"oak");targets.add(target);
   bindings.add(journal.attach(p.actor(),UUID.randomUUID(),UUID.randomUUID(),"home",target,"minecraft:oak_log",0).orElseThrow().binding());
  }
  var old=bindings.get(0);var drop=UUID.randomUUID();journal.drop(old,drop,3,false);
  // A verified partial transfer already happened, then the old native job is
  // cancelled. Settle the existing evidence before closing the old project.
  var pickup=new CapabilityProcess(old.actor(),"skylyn:pickup","minecraft:oak_log",1);
  check(pickup.transfer(2,drop,1));check(pickup.cancel(3,"STOPPED"));
  check(journal.pickup(old,pickup.snapshot(),pickup.transferQuantities(),false,4));
  var stopped=journal.close(old,false,"authority lost",5);
  check(stopped.state()==ProjectLedger.State.PAUSED&&stopped.collected()==1&&stopped.unresolvedDrops()==1);
  check(journal.capacityReached()&&journal.retainedCount()==16);
  var fresh=new ForestryWorkJournal.Target(new Cell(99,64,0),"world:new","oak");
  check(journal.attach(old.actor(),UUID.randomUUID(),UUID.randomUUID(),"home",fresh,"minecraft:oak_log",6).isEmpty());
  // Saturation cannot erase an existing obligation or prevent valid handoff.
  var renewed=journal.attach(old.actor(),UUID.randomUUID(),UUID.randomUUID(),"home",targets.get(0),"minecraft:oak_log",6).orElseThrow();
  check(renewed.resumed()&&renewed.binding().project().equals(old.project()));
  check(journal.outstandingLogs(renewed.binding()).equals(Map.of(drop,2)));
  check(!journal.pickup(renewed.binding(),pickup.snapshot(),pickup.transferQuantities(),false,7));
  for(int i=1;i<16;i++)check(journal.project(bindings.get(i).project()).orElseThrow().state()==ProjectLedger.State.ACTIVE);
  System.out.println("IntegrationBoundarySmoke OK: 16 identities, directive race, bounded trace, partial cancellation receipts, capacity and independent work");
 }
}
