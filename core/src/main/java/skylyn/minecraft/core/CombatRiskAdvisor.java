package skylyn.minecraft.core;

/** L0 advisory policy: observations in, recommendation out; no task or world mutation. */
public final class CombatRiskAdvisor {
 private CombatRiskAdvisor() {}
 public enum Advice { CONTINUE, LOW_HEALTH, DAMAGE_BUDGET, THREAT_DENSITY,
  MULTIPLE_THREATS, PROJECTILE_DENSITY, PROJECTILE_THREAT, UNFAVORABLE_EXCHANGE }
 public record Observation(float health,float maxHealth,float damageTaken,float damageDealt,
  int observedDamageHits,int additionalThreats,boolean threatSaturated,
  int incomingProjectiles,boolean projectileSaturated) {}
 public static Advice healthAdvice(float health,float maxHealth,float damageTaken){
  if(health<=maxHealth*0.35f)return Advice.LOW_HEALTH;
  if(damageTaken>=maxHealth*0.25f)return Advice.DAMAGE_BUDGET;
  return Advice.CONTINUE;
 }
 public static Advice assess(Observation o){
  Advice hard=healthAdvice(o.health(),o.maxHealth(),o.damageTaken());
  if(hard!=Advice.CONTINUE)return hard;
  if(o.threatSaturated())return Advice.THREAT_DENSITY;
  if(o.additionalThreats()>0)return Advice.MULTIPLE_THREATS;
  if(o.projectileSaturated())return Advice.PROJECTILE_DENSITY;
  if(o.incomingProjectiles()>0)return Advice.PROJECTILE_THREAT;
  if(o.observedDamageHits()>=2 && o.damageDealt()>0
     && o.damageTaken()>=o.maxHealth()*0.15f
     && o.damageTaken()>o.damageDealt()*1.5f)return Advice.UNFAVORABLE_EXCHANGE;
  return Advice.CONTINUE;
 }
}
