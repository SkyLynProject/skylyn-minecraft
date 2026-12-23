package skylyn.minecraft.core;
public final class PreparationContinuitySmoke {
 public static void main(String[] args){
   assert PreparationContinuity.beforeMutation("APPROACH");
   assert !PreparationContinuity.beforeMutation("PICKUP");
   assert !PreparationContinuity.beforeMutation("CRAFT");
   assert !PreparationContinuity.beforeMutation("RESOURCE_RETURN");
   assert PreparationContinuity.obsoleteFacilityStep(WorkDirector.Kind.ACQUIRE,false,false);
   assert PreparationContinuity.obsoleteFacilityStep(WorkDirector.Kind.PRODUCE,false,false);
   assert !PreparationContinuity.obsoleteFacilityStep(WorkDirector.Kind.FACILITY,false,false);
   assert !PreparationContinuity.obsoleteFacilityStep(WorkDirector.Kind.SCOUT,true,false);
   assert !PreparationContinuity.obsoleteFacilityStep(WorkDirector.Kind.SCOUT,false,true);
   var w=OpportunityWindow.open("basin",100,600);
   assert !w.live(99)&&w.live(100)&&w.live(699)&&!w.live(700);
   assert !w.id().equals(OpportunityWindow.open("basin",700,600).id());
   assert MissionActionAccounting.classify(WorkDirector.Kind.ACQUIRE,"PREEMPTED_BY_CONDITION_SATISFIED",true)==MissionActionAccounting.Disposition.INTERRUPTED;
   System.out.println("PASS: safe prerequisite retirement, bounded opportunity, no manufactured mission credit");
 }
}
