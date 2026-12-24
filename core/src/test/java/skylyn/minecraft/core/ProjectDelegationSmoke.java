package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.ProjectCoordinationSmoke.*;

public final class ProjectDelegationSmoke {
 static final ProjectControlPlane.Observation EFFECT=ProjectControlPlane.Observation.CONFIRMED_EFFECT;
 static final ProjectControlPlane.Observation NONE=ProjectControlPlane.Observation.CONFIRMED_NO_EFFECT;
 static final ProjectControlPlane.Observation UNKNOWN=ProjectControlPlane.Observation.UNKNOWN;
 static ProjectLedger.Project project(ProjectControlPlane cp,UUID id,int count,long tick){
  cp.create(id,ProjectLedger.ProjectType.FORESTRY,"home","forest-A",Map.of("log",16L),"HARVEST",count,tick);
  return cp.start(id,tick);
 }
 static ProjectControlPlane.Host hostWith(AdmissionPolicy.State state,boolean accepted){
  return new ProjectControlPlane.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan plan,List<ProjectDirective> directives){
    var map=ProjectCoordinationSmoke.checks();map.put(AdmissionPolicy.Check.AUTHORITY,state);return map;
   }
   public boolean submit(ProjectAction a){if(state!=AdmissionPolicy.State.VERIFIED)throw new AssertionError("illegal submit");return accepted;}
  };
 }
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var id=UUID.randomUUID();var other=UUID.randomUUID();
  var p=project(cp,id,16,0);project(cp,other,1,0);
  var plans=new ArrayList<ProjectPlan>();var receipts=new ArrayList<ProjectActionReceipt>();
  for(int i=0;i<16;i++){
   var actor=UUID.randomUUID();p=cp.bindWorker(id,actor,1);
   var plan=plan(cp,p,actor,2);cp.submitPlan(plan);plans.add(plan);
   // Each previously delegated actor can keep working while new workers join.
   receipts.add(cp.submitAction(action(plan,3),3,host()));
  }
  for(var plan:plans)check(cp.plan(plan.actor()).orElseThrow().equals(plan));
  var first=plans.get(0);var second=plans.get(1);
  cp.releaseWorker(other,first.actor(),4);check(cp.plan(first.actor()).orElseThrow().equals(first));
  cp.reportBlocked(first,"local obstacle",4);cp.requestSupport(first,"tool unavailable",4);
  check(cp.ledger().get(id).orElseThrow().workers().size()==16);
  // Unknown native outcome retains per-actor conflict hold, not a global stop.
  check(cp.observeAction(receipts.get(0),UNKNOWN,Map.of(),4).isEmpty());
  fails(()->cp.submitAction(action(first,4),4,host()));
  fails(()->cp.advancePhase(second,"NEXT",4));
  cp.releaseWorker(id,first.actor(),4);
  fails(()->cp.bindWorker(other,first.actor(),4));
  fails(()->cp.submitAction(action(first,4),4,host()));
  // Out-of-order observations from different workers are valid additive facts.
  for(int i=15;i>=1;i--)check(cp.observeAction(receipts.get(i),EFFECT,Map.of("log",1L),10+i).orElseThrow().credited());
  check(cp.ledger().get(id).orElseThrow().observedOutput().get("log")==15L);
  check(cp.ledger().get(id).orElseThrow().lastEffectTick()==25);
  var late=cp.observeAction(receipts.get(0),EFFECT,Map.of("log",1L),30).orElseThrow();
  check(!late.credited()&&late.delta().get("log")==1L);
  fails(()->cp.observeAction(receipts.get(0),EFFECT,Map.of("log",1L),31));
  p=cp.bindWorker(id,first.actor(),31);
  var renewed=plan(cp,p,first.actor(),32);cp.submitPlan(renewed);
  check(!renewed.delegation().equals(first.delegation()));
  fails(()->cp.submitPlan(first));fails(()->cp.reportBlocked(first,"old report",33));
  fails(()->cp.submitAction(action(first,33),33,host()));
  // Unknown and denied hard checks never reach native submission.
  fails(()->cp.submitAction(action(renewed,33),33,hostWith(AdmissionPolicy.State.UNKNOWN,true)));
  fails(()->cp.submitAction(action(renewed,33),33,hostWith(AdmissionPolicy.State.DENIED,true)));
  // A local plan update does not revoke the grant or discard already admitted effects.
  var r=cp.submitAction(action(renewed,33),33,host());
  var replanned=plan(cp,p,first.actor(),34);cp.submitPlan(replanned);
  check(replanned.delegation().equals(renewed.delegation()));
  fails(()->cp.submitPlan(renewed));
  check(cp.observeAction(r,EFFECT,Map.of("log",1L),35).orElseThrow().credited());
  fails(()->cp.submitAction(r.action(),36,host()));
  check(cp.ledger().get(id).orElseThrow().observedOutput().get("log")==16L);
  // Native rejection does not automatically mean no effect; explicit observation closes it.
  var denied=cp.submitAction(action(replanned,36),36,hostWith(AdmissionPolicy.State.VERIFIED,false));
  check(denied.outcome()==ProjectActionReceipt.Outcome.NATIVE_REJECTED);
  fails(()->cp.observeAction(denied,NONE,Map.of("log",1L),37));
  check(!cp.observeAction(denied,NONE,Map.of(),37).orElseThrow().credited());
  // Authority changes during hard checks must be caught before host submission.
  var hostile=new ProjectControlPlane.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan plan,List<ProjectDirective> directives){
    cp.releaseWorker(id,a.actor(),38);return ProjectCoordinationSmoke.checks();
   }
   public boolean submit(ProjectAction a){throw new AssertionError("stale control submitted");}
  };
  fails(()->cp.submitAction(action(replanned,38),38,hostile));
  check(cp.plan(second.actor()).orElseThrow().equals(second));
  cp.beginVerify(id,39);cp.accept(id,40);
  fails(()->cp.pauseProject(id,"cannot reopen terminal",41));
  check(cp.ledger().get(id).orElseThrow().state()==ProjectLedger.State.COMPLETED);
  System.out.println("ProjectDelegationSmoke OK: 16 workers, local fault isolation, stale/replay guards, hard admission, late receipts");
 }
}
