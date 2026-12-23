package skylyn.minecraft.core;
import java.util.Set;
/** Narrow safe-boundary test. Current Host identity, authority and observations
 * remain caller-owned. Never treats an obsolete step as a produced effect. */
public final class PreparationContinuity {
 private PreparationContinuity(){}
 public static boolean beforeMutation(String phase){
   return Set.of("START","APPROACH","EXPEDITION","SCOUT","SURVEY_SAMPLE").contains(phase);
 }
 public static boolean obsoleteFacilityStep(WorkDirector.Kind kind,boolean directedTravel,boolean baseReturn){
   return kind!=WorkDirector.Kind.FACILITY&&!directedTravel&&!baseReturn;
 }
}
