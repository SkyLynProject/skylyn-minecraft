package skylyn.minecraft.core;
import java.util.*;

public final class ProjectCoordinationSmoke {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static void fails(Runnable action){try{action.run();throw new AssertionError("expected failure");}catch(IllegalArgumentException|IllegalStateException expected){}}
 static Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(){
  var result=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
  for(var c:AdmissionPolicy.Check.values())result.put(c,AdmissionPolicy.State.VERIFIED);
  return result;
 }
 static ProjectControlPlane.Host host(){return new ProjectControlPlane.Host(){
  public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan plan,List<ProjectDirective> directives){return ProjectCoordinationSmoke.checks();}
  public boolean submit(ProjectAction a){return true;}
 };}
 static ProjectPlan plan(ProjectControlPlane cp,ProjectLedger.Project p,UUID actor,long tick){
  return new ProjectPlan(UUID.randomUUID(),p.id(),actor,cp.delegation(actor).orElseThrow(),p.generation(),p.phase(),
    "finish selected tree","iron_axe","dirt","ridge-route",Set.of("reclaim_support"),Set.of(ProjectAction.Kind.BREAK,ProjectAction.Kind.MOVE),tick);
 }
 static ProjectAction action(ProjectPlan p,long tick){return new ProjectAction(UUID.randomUUID(),p.id(),p.projectId(),p.actor(),p.projectGeneration(),p.phase(),ProjectAction.Kind.BREAK,"tree","log","axe",1,tick);}
 static ProjectLedger.Project effect(ProjectControlPlane cp,ProjectPlan plan,long tick){
  var r=cp.submitAction(action(plan,tick),tick,host());
  cp.observeAction(r,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),tick+1);
  return cp.ledger().get(plan.projectId()).orElseThrow();
 }
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var id=UUID.randomUUID();var actor=UUID.randomUUID();
  var p=cp.create(id,ProjectLedger.ProjectType.FORESTRY,"home","forest-A",Map.of("log",2L),"HARVEST",1,1);
  p=cp.start(id,2);p=cp.bindWorker(id,actor,3);
  var plan=plan(cp,p,actor,4);cp.submitPlan(plan);
  var directive=new ProjectDirective(UUID.randomUUID(),id,ProjectDirective.Type.MATERIAL,"use dirt for support",5,5,100);
  cp.issueDirective(directive);check(cp.directives(id,6).size()==1&&cp.plan(actor).orElseThrow().chosenMaterial().equals("dirt"));
  var checked=new ProjectControlPlane.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan actual,List<ProjectDirective> active){
    check(actual.equals(plan)&&active.equals(List.of(directive)));return ProjectCoordinationSmoke.checks();
   }
   public boolean submit(ProjectAction a){return true;}
  };
  var receipt=cp.submitAction(action(plan,6),6,checked);
  cp.observeAction(receipt,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),7);
  p=cp.ledger().get(id).orElseThrow();check(p.observedOutput().get("log")==1L);
  var oldGeneration=p.generation();
  var invalid=new ProjectPlan(UUID.randomUUID(),id,actor,plan.delegation(),oldGeneration,"wrong-phase","bad","axe","dirt","route",Set.of(),Set.of(ProjectAction.Kind.BREAK),8);
  fails(()->cp.submitPlan(invalid));
  p=cp.reportBlocked(plan,"leaves block the work face",9);
  check(p.state()==ProjectLedger.State.ACTIVE&&cp.plan(actor).orElseThrow().equals(plan));
  p=cp.blockProject(id,"shared site unavailable",10);check(p.state()==ProjectLedger.State.BLOCKED&&cp.plan(actor).isEmpty());
  p=cp.resume(id,11);p=cp.bindWorker(id,actor,12);var resumed=plan(cp,p,actor,13);cp.submitPlan(resumed);
  fails(()->cp.submitPlan(plan));p=effect(cp,resumed,14);p=cp.advancePhase(resumed,"CLEANUP",16);
  check(p.generation()>oldGeneration&&cp.plan(actor).isEmpty()&&cp.delegation(actor).orElseThrow().equals(resumed.delegation()));
  check(cp.eventsAfter(0).stream().anyMatch(e->e.kind()==ProjectEvent.Kind.DIRECTIVE_ISSUED));
  System.out.println("ProjectCoordinationSmoke OK: scoped grant, local report, explicit shared block, phase transition");
 }
}
