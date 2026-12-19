package skylyn.minecraft.core;
import java.util.Objects;
public final class MissionActionAccounting {
 private MissionActionAccounting(){}
 public enum Disposition { INTERRUPTED, STANDING_SAFETY, OTHER_TASK, MISSION_ACTION }
 public static Disposition classify(WorkDirector.Kind kind,String outcome,boolean belongs){
   Objects.requireNonNull(kind);Objects.requireNonNull(outcome);
   if(outcome.startsWith("PREEMPTED_BY_"))return Disposition.INTERRUPTED;
   if(kind==WorkDirector.Kind.DEFEND||kind==WorkDirector.Kind.EVADE||kind==WorkDirector.Kind.EAT)return Disposition.STANDING_SAFETY;
   return belongs?Disposition.MISSION_ACTION:Disposition.OTHER_TASK;
 }
}
