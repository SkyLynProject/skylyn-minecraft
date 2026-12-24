package skylyn.minecraft.core;

import java.util.*;

/**
 * L3 stage planner for the first persistent forestry project.
 *
 * It chooses a local plan from observations.  It never mutates Minecraft and
 * never bypasses ProjectControlPlane's native admission boundary.
 */
public final class ForestryProject {
 public enum Stage { HARVEST, CLEAR_LEAVES, COLLECT_DROPS, RECLAIM_SUPPORT, STORE }

 public static String initialPhase(){return Stage.HARVEST.name();}

 public ProjectPlan plan(ProjectLedger.Project project,ProjectDelegation delegation,ForestryObservation observation,long tick){
  Objects.requireNonNull(project);Objects.requireNonNull(delegation);UUID actor=delegation.actor();Objects.requireNonNull(observation);
  if(project.type()!=ProjectLedger.ProjectType.FORESTRY||project.state()!=ProjectLedger.State.ACTIVE||
     !project.workers().contains(actor))throw new IllegalStateException("actor is not an active forestry worker");
  var stage=parse(project.phase());
  var allowed=EnumSet.noneOf(ProjectAction.Kind.class);allowed.add(ProjectAction.Kind.MOVE);
  String objective;String tool;String material="dirt";
  switch(stage){
   case HARVEST -> {objective="harvest tree logs";tool="axe";allowed.add(ProjectAction.Kind.BREAK);allowed.add(ProjectAction.Kind.EQUIP);}
   case CLEAR_LEAVES -> {objective="clear leaves around the harvested tree";tool="shears_or_hand";allowed.add(ProjectAction.Kind.BREAK);}
   case COLLECT_DROPS -> {objective="collect every visible forestry drop";tool="none";allowed.add(ProjectAction.Kind.PICKUP);}
   case RECLAIM_SUPPORT -> {objective="reclaim temporary support blocks";tool="none";allowed.add(ProjectAction.Kind.BREAK);}
   case STORE -> {objective="deposit harvested logs in project storage";tool="none";allowed.add(ProjectAction.Kind.DEPOSIT);}
   default -> throw new IllegalStateException("unknown forestry stage");
  }
  return new ProjectPlan(UUID.randomUUID(),project.id(),actor,delegation,project.generation(),project.phase(),objective,tool,material,
    "site:"+project.site(),Set.of("finish_stage_before_replanning","recover_temporary_support"),allowed,tick);
 }

 /** Return one executable intent, or empty when the current stage is complete. */
 public Optional<ProjectAction> nextAction(ProjectPlan plan,ForestryObservation observation,long tick){
  Objects.requireNonNull(plan);Objects.requireNonNull(observation);var stage=parse(plan.phase());
  return switch(stage){
   case HARVEST -> observation.logsRemaining()==0?Optional.empty():Optional.of(action(plan,ProjectAction.Kind.BREAK,"tree/log","log",plan.chosenTool(),1,tick));
   case CLEAR_LEAVES -> observation.leavesRemaining()==0?Optional.empty():Optional.of(action(plan,ProjectAction.Kind.BREAK,"tree/leaves","leaves",plan.chosenTool(),1,tick));
   case COLLECT_DROPS -> observation.dropsOnGround()==0?Optional.empty():Optional.of(action(plan,ProjectAction.Kind.PICKUP,"ground/drops","drops","none",1,tick));
   case RECLAIM_SUPPORT -> observation.supportBlocksRemaining()==0?Optional.empty():Optional.of(action(plan,ProjectAction.Kind.BREAK,"temporary/support","support","none",1,tick));
   case STORE -> observation.logsInInventory()==0?Optional.empty():Optional.of(action(plan,ProjectAction.Kind.DEPOSIT,"project/storage","log","none",observation.logsInInventory(),tick));
  };
 }

 public boolean stageComplete(Stage stage,ForestryObservation observation){
  return switch(stage){
   case HARVEST -> observation.logsRemaining()==0;
   case CLEAR_LEAVES -> observation.leavesRemaining()==0;
   case COLLECT_DROPS -> observation.dropsOnGround()==0;
   case RECLAIM_SUPPORT -> observation.supportBlocksRemaining()==0;
   case STORE -> observation.logsInInventory()==0;
  };
 }

 /** Choose the next meaningful persistent phase; empty means the project is ready to verify. */
 public Optional<String> nextPhase(ProjectLedger.Project project,ForestryObservation observation){
  var current=parse(project.phase());if(!stageComplete(current,observation))return Optional.empty();
  var stages=Stage.values();
  for(int i=current.ordinal()+1;i<stages.length;i++){
   var candidate=stages[i];
   if(candidate==Stage.STORE||!stageComplete(candidate,observation))return Optional.of(candidate.name());
  }
  return Optional.empty();
 }

 public boolean readyForVerification(ForestryObservation observation){
  return observation.logsRemaining()==0&&observation.cleanupComplete()&&observation.logsInInventory()==0;
 }

 private static ProjectAction action(ProjectPlan plan,ProjectAction.Kind kind,String target,String item,String tool,int quantity,long tick){
  return new ProjectAction(UUID.randomUUID(),plan.id(),plan.projectId(),plan.actor(),plan.projectGeneration(),plan.phase(),kind,target,item,tool,quantity,tick);
 }
 private static Stage parse(String phase){
  try{return Stage.valueOf(phase);}catch(IllegalArgumentException ex){throw new IllegalStateException("unknown forestry phase: "+phase,ex);}
 }
}
