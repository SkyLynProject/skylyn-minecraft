package skylyn.minecraft.core;
import java.util.*;
/** L0 advice for L2's task-free reconciliation. Never preempts a running native action. */
public final class IdleWorkAdvisor {
 private IdleWorkAdvisor(){}
 public enum Reason { DECISION_QUEUE, NO_MISSION, NO_ELIGIBLE_GOAL, NO_LOCAL_OFFER, GOAL_CAPACITY, GOAL_COOLDOWN, SCOPE_MISMATCH, CANDIDATE_COOLDOWN, RECIPE_PENDING, MATERIAL_PENDING, HEAT_PENDING, ADMISSION_CONFLICT, SUPPORT_PENDING, UNSUPPORTED_STANCE, ACTIVE_TASK }
 public enum Action { KEEP, WAIT, RELEASE }
 public static Action reconcile(int checks,long waitAge,boolean pendingMaterial,boolean pendingRecipe,boolean pendingHeat,boolean alternative){
   if(checks<0||waitAge<0)throw new IllegalArgumentException();
   if(pendingHeat)return Action.WAIT; // native output must remain bound to its owner
   if(pendingMaterial&&waitAge<200||pendingRecipe&&waitAge<40)return Action.WAIT;
   // A count of unsuccessful queries is not a replacement job. Keep the
   // current goal while its local conditions are investigated; a separate
   // task boundary may still close a completed, invalid or exhausted goal.
   if(alternative&&checks>=2)return Action.RELEASE;
   return Action.KEEP;
 }
 /** A generic transfer can be valid idle-member work, but is not by
  * itself a better job than a blocked production commitment. Demand-backed
  * assistance, a concrete productive step or a goal-directed local search
  * can justify a boundary replacement. No evidence here grants permission. */
 public static boolean replacementWorth(SettlementPolicy.Purpose purpose,boolean concrete,boolean directed,
                                         boolean escape,boolean focusedSearch,boolean demandBacked,boolean concreteOnly){
   if(escape)return true;
   if(purpose==SettlementPolicy.Purpose.DELIVER)return demandBacked&&concrete;
   if(concrete)return true;
   if(concreteOnly)return false;
   return directed||focusedSearch;
 }
 /** Short opportunity to consume an already submitted advice result before
  * falling back to speculative travel. Concrete work and safety never wait. */
 public static boolean awaitAdvice(boolean pending,boolean usable,long now,long started){
   return pending&&!usable&&started>=0&&now>=started&&now-started<10;
 }
 public static Reason classify(int goals,int eligible,int available,int offers,int admissible,int ready,boolean recipePending){
   if(recipePending)return Reason.RECIPE_PENDING;
   if(goals==0)return Reason.NO_ELIGIBLE_GOAL;
   if(eligible==0)return Reason.NO_ELIGIBLE_GOAL;
   if(available==0)return Reason.GOAL_CAPACITY;
   if(offers==0)return Reason.NO_LOCAL_OFFER;
   if(admissible==0)return Reason.SCOPE_MISMATCH;
   if(ready==0)return Reason.CANDIDATE_COOLDOWN;
   return Reason.NO_MISSION;
 }
 /** Additional survey slots only when a real resource gap is combined with stalled workers.
  * This is a ceiling, never a requirement to move without a feasible frontier. */
 public static int surveyCapacity(int members,int baseline,int stalled,boolean missingWood,boolean missingOther){
   if(members<1||baseline<1||stalled<0)throw new IllegalArgumentException();
   int half=(members+1)/2;
   int desired=missingWood?Math.max(baseline,half):missingOther&&stalled>0?Math.min(Math.max(baseline,half),baseline+Math.min(stalled,2)):baseline;
   return Math.min(members,desired);
 }
 /** Age order for changing ready sets, with deterministic tie breaking. */
 public record Ready(UUID actor,long lastDecision){}
 public static List<UUID> oldest(Collection<Ready> ready,int limit){
   return ready.stream().sorted(Comparator.comparingLong(Ready::lastDecision).thenComparing(Ready::actor)).limit(Math.max(0,limit)).map(Ready::actor).toList();
 }
}
