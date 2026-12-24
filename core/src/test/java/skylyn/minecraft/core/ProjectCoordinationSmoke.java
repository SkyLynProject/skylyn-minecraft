package skylyn.minecraft.core;

import java.util.*;

public final class ProjectCoordinationSmoke {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static void fails(Runnable action){try{action.run();throw new AssertionError("expected failure");}catch(IllegalArgumentException|IllegalStateException expected){}}
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var id=UUID.randomUUID();var actor=UUID.randomUUID();
  var p=cp.create(id,ProjectLedger.ProjectType.FORESTRY,"home","forest-A",Map.of("log",2L),"HARVEST",1,1);
  p=cp.start(id,2);p=cp.bindWorker(id,actor,3);
  var plan=new ProjectPlan(UUID.randomUUID(),id,actor,p.generation(),p.phase(),"finish selected tree","iron_axe","dirt","ridge-route",Set.of("reclaim_support"),4);
  cp.submitPlan(plan);var directive=new ProjectDirective(UUID.randomUUID(),id,ProjectDirective.Type.MATERIAL,"use dirt for support",5,5,100);
  cp.issueDirective(directive);check(cp.directives(id,6).size()==1&&cp.plan(actor).orElseThrow().chosenMaterial().equals("dirt"));
  p=cp.reportProgress(actor,UUID.randomUUID(),Map.of("log",1L),7);check(p.observedOutput().get("log")==1L);
  var oldGeneration=p.generation();fails(()->cp.submitPlan(new ProjectPlan(UUID.randomUUID(),id,actor,oldGeneration,"wrong-phase","bad","axe","dirt","route",Set.of(),8)));
  p=cp.reportBlocked(actor,"leaves block the work face",9);check(p.state()==ProjectLedger.State.BLOCKED&&cp.plan(actor).isEmpty());
  p=cp.resume(id,10);p=cp.bindWorker(id,actor,11);var resumed=new ProjectPlan(UUID.randomUUID(),id,actor,p.generation(),p.phase(),"replan tree access","iron_axe","dirt","shore-route",Set.of(),12);cp.submitPlan(resumed);
  p=cp.reportProgress(actor,UUID.randomUUID(),Map.of("log",1L),13);p=cp.advancePhase(actor,"CLEANUP",14);
  check(p.generation()>oldGeneration&&cp.plan(actor).isEmpty());
  check(cp.eventsAfter(0).stream().anyMatch(e->e.kind()==ProjectEvent.Kind.DIRECTIVE_ISSUED));
  check(cp.eventsAfter(0).stream().anyMatch(e->e.kind()==ProjectEvent.Kind.SUPPORT_REQUESTED)==false);
  System.out.println("ProjectCoordinationSmoke OK: L2 project boundary, L3 local plan, directive and event flow");
 }
}
