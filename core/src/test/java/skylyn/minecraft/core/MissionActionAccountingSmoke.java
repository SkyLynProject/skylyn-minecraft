package skylyn.minecraft.core;
import static skylyn.minecraft.core.MissionActionAccounting.*;
import static skylyn.minecraft.core.WorkDirector.Kind.*;
public class MissionActionAccountingSmoke {
 public static void main(String[] args){
   assert classify(ACQUIRE,"PREEMPTED_BY_THREAT",true)==Disposition.INTERRUPTED;
   assert classify(DEFEND,"COMBAT_TARGET_DEFEATED",true)==Disposition.STANDING_SAFETY;
   assert classify(EAT,"NUTRITION_OBSERVED",true)==Disposition.STANDING_SAFETY;
   assert classify(PRODUCE,"COMMITTED",false)==Disposition.OTHER_TASK;
   assert classify(ACQUIRE,"NO_RESOURCE_APPROACH",true)==Disposition.MISSION_ACTION;
   assert classify(HARVEST,"RENEWAL_OBSERVED",true)==Disposition.MISSION_ACTION;
   var cultivate=new SettlementPolicy.Goal(SettlementPolicy.Purpose.CULTIVATE,"food",1,79,false,1);
   assert SettlementPolicy.allows(cultivate,new SettlementPolicy.Option(HARVEST,"food",null,false,false));
   assert !SettlementPolicy.allows(cultivate,new SettlementPolicy.Option(ACQUIRE,"minerals",null,false,false));
   System.out.println("PASS: interruptions, safety, unrelated work, mission effects");
 }
}
