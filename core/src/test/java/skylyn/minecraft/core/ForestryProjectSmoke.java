package skylyn.minecraft.core;

import java.util.*;

public final class ForestryProjectSmoke {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static void fails(Runnable action){try{action.run();throw new AssertionError("expected failure");}catch(IllegalArgumentException|IllegalStateException expected){}}
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var forestry=new ForestryProject();
  var id=UUID.randomUUID();var actor=UUID.randomUUID();
  cp.create(id,ProjectLedger.ProjectType.FORESTRY,"home","forest-A",Map.of("log",2L),ForestryProject.initialPhase(),1,1);
  cp.start(id,2);var p=cp.bindWorker(id,actor,3);
  var observation=new ForestryObservation(2,1,1,1,0,0);

  var plan=forestry.plan(p,actor,observation,4);cp.submitPlan(plan);
  var action=forestry.nextAction(plan,observation,5).orElseThrow();
  var denied=new ProjectAction(UUID.randomUUID(),plan.id(),id,actor,plan.projectGeneration(),plan.phase(),
    ProjectAction.Kind.CRAFT,"crafting_table","planks","none",1,5);
  fails(()->cp.authorizeAction(denied,5,10));
  var permit=cp.authorizeAction(action,5,10);
  p=cp.completeAction(permit,Map.of("log",1L),6);observation=new ForestryObservation(1,1,1,1,1,0);
  fails(()->cp.completeAction(permit,Map.of("log",1L),7));
  action=forestry.nextAction(plan,observation,7).orElseThrow();
  p=cp.completeAction(cp.authorizeAction(action,7,10),Map.of("log",1L),8);observation=new ForestryObservation(0,1,1,1,2,0);
  check(p.observedOutput().get("log")==2L);

  var next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("CLEAR_LEAVES"));
  p=cp.advancePhase(actor,next,9);plan=forestry.plan(p,actor,observation,10);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,10).orElseThrow();check(action.kind()==ProjectAction.Kind.BREAK);
  p=cp.completeAction(cp.authorizeAction(action,10,10),Map.of(),11);observation=new ForestryObservation(0,0,1,1,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("COLLECT_DROPS"));
  p=cp.advancePhase(actor,next,12);plan=forestry.plan(p,actor,observation,13);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,13).orElseThrow();check(action.kind()==ProjectAction.Kind.PICKUP);
  p=cp.completeAction(cp.authorizeAction(action,13,10),Map.of(),14);observation=new ForestryObservation(0,0,0,1,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("RECLAIM_SUPPORT"));
  p=cp.advancePhase(actor,next,15);plan=forestry.plan(p,actor,observation,16);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,16).orElseThrow();
  p=cp.completeAction(cp.authorizeAction(action,16,10),Map.of(),17);observation=new ForestryObservation(0,0,0,0,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("STORE"));
  p=cp.advancePhase(actor,next,18);plan=forestry.plan(p,actor,observation,19);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,19).orElseThrow();check(action.kind()==ProjectAction.Kind.DEPOSIT);
  p=cp.completeAction(cp.authorizeAction(action,19,10),Map.of(),20);observation=new ForestryObservation(0,0,0,0,0,2);
  check(forestry.nextPhase(p,observation).isEmpty()&&forestry.readyForVerification(observation));
  cp.beginVerify(id,21);p=cp.accept(id,22);check(p.state()==ProjectLedger.State.COMPLETED);
  check(cp.eventsAfter(0).stream().anyMatch(e->e.kind()==ProjectEvent.Kind.ACTION_AUTHORIZED));
  System.out.println("ForestryProjectSmoke OK: L3 forestry stages, L4 permits and full cleanup-to-storage lifecycle");
 }
}
