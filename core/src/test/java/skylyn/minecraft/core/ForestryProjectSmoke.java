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

  var plan=forestry.plan(p,cp.delegation(actor).orElseThrow(),observation,4);cp.submitPlan(plan);
  var action=forestry.nextAction(plan,observation,5).orElseThrow();
  var denied=new ProjectAction(UUID.randomUUID(),plan.id(),id,actor,plan.projectGeneration(),plan.phase(),
    ProjectAction.Kind.CRAFT,"crafting_table","planks","none",1,5);
  fails(()->cp.submitAction(denied,5,ProjectCoordinationSmoke.host()));
  var permit=cp.submitAction(action,5,ProjectCoordinationSmoke.host());
  cp.observeAction(permit,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),6);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(1,1,1,1,1,0);
  fails(()->cp.observeAction(permit,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),7));
  action=forestry.nextAction(plan,observation,7).orElseThrow();
  cp.observeAction(cp.submitAction(action,7,ProjectCoordinationSmoke.host()),ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),8);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(0,1,1,1,2,0);
  check(p.observedOutput().get("log")==2L);

  var next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("CLEAR_LEAVES"));
  p=cp.advancePhase(plan,next,9);plan=forestry.plan(p,cp.delegation(actor).orElseThrow(),observation,10);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,10).orElseThrow();check(action.kind()==ProjectAction.Kind.BREAK);
  cp.observeAction(cp.submitAction(action,10,ProjectCoordinationSmoke.host()),ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of(),11);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(0,0,1,1,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("COLLECT_DROPS"));
  p=cp.advancePhase(plan,next,12);plan=forestry.plan(p,cp.delegation(actor).orElseThrow(),observation,13);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,13).orElseThrow();check(action.kind()==ProjectAction.Kind.PICKUP);
  cp.observeAction(cp.submitAction(action,13,ProjectCoordinationSmoke.host()),ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of(),14);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(0,0,0,1,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("RECLAIM_SUPPORT"));
  p=cp.advancePhase(plan,next,15);plan=forestry.plan(p,cp.delegation(actor).orElseThrow(),observation,16);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,16).orElseThrow();
  cp.observeAction(cp.submitAction(action,16,ProjectCoordinationSmoke.host()),ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of(),17);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(0,0,0,0,2,0);

  next=forestry.nextPhase(p,observation).orElseThrow();check(next.equals("STORE"));
  p=cp.advancePhase(plan,next,18);plan=forestry.plan(p,cp.delegation(actor).orElseThrow(),observation,19);cp.submitPlan(plan);
  action=forestry.nextAction(plan,observation,19).orElseThrow();check(action.kind()==ProjectAction.Kind.DEPOSIT);
  cp.observeAction(cp.submitAction(action,19,ProjectCoordinationSmoke.host()),ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of(),20);p=cp.ledger().get(id).orElseThrow();observation=new ForestryObservation(0,0,0,0,0,2);
  check(forestry.nextPhase(p,observation).isEmpty()&&forestry.readyForVerification(observation));
  cp.beginVerify(id,21);p=cp.accept(id,22);check(p.state()==ProjectLedger.State.COMPLETED);
  check(cp.eventsAfter(0).stream().anyMatch(e->e.kind()==ProjectEvent.Kind.ACTION_AUTHORIZED));
  System.out.println("ForestryProjectSmoke OK: L3 forestry stages, L4 admission and receipts and full cleanup-to-storage lifecycle");
 }
}
