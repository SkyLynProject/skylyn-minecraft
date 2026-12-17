package skylyn.minecraft.core;
/** L0 advisory choice, not authority. Unresolved exposure is not a confirmed attacker. */
public final class SafetyAdvisor {
 public enum Action { CLEAR, HOLD_UNCERTAIN, EVADE_PROJECTILE, RETREAT, DEFEND }
 public record Observation(int hostiles,int projectiles,boolean saturated,boolean directAttackerInReach,
  boolean supportedMelee,float health,float maxHealth,float damageTaken,int attempts){}
 public static Action choose(Observation o){
  if(o.hostiles()<0||o.projectiles()<0||o.attempts()<0||!Float.isFinite(o.health())||!Float.isFinite(o.maxHealth())||o.maxHealth()<=0||!Float.isFinite(o.damageTaken()))return Action.HOLD_UNCERTAIN;
  if(o.saturated())return Action.HOLD_UNCERTAIN;
  if(o.projectiles()>0)return Action.EVADE_PROJECTILE;
  if(o.hostiles()==0)return Action.CLEAR;
  if(o.hostiles()==1&&o.directAttackerInReach()&&o.supportedMelee()&&o.health()>o.maxHealth()*0.6f
   &&o.attempts()<3&&CombatRiskAdvisor.healthAdvice(o.health(),o.maxHealth(),o.damageTaken())==CombatRiskAdvisor.Advice.CONTINUE)return Action.DEFEND;
  return Action.RETREAT;
 }
}
