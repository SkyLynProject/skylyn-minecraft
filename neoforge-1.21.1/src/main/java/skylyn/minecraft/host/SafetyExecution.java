package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.InteractionHand;
import skylyn.minecraft.core.SafetyAdvisor;
/** Bounded visible-threat observation and narrow unarmed self-defense primitive. */
final class SafetyExecution {
 record Frame(int hostiles,int projectiles,boolean saturated,Optional<Mob> attacker){
  boolean clear(){return !saturated&&hostiles==0&&projectiles==0;}
 }
 static Frame observe(SkyLynMod.Actor a,ServerLevel l,MoveSession movement){
  var threats=movement.visibleThreats(a,null);var shots=movement.incomingProjectiles(a);
  boolean saturated=threats.saturated()||shots.saturated();
  Optional<Mob> attacker=Optional.empty();
  if(!saturated&&threats.count()==1){
   var candidates=l.getEntitiesOfClass(Mob.class,a.getBoundingBox().inflate(8),m->m instanceof Enemy&&m.isAlive());
   if(candidates.size()>32)saturated=true;
   else attacker=candidates.stream().filter(m->a.distanceToSqr(m)<=64&&a.hasLineOfSight(m)&&m.getTarget()==a&&a.isWithinMeleeAttackRange(m)).findFirst();
  }
  return new Frame(threats.count(),shots.count(),saturated,attacker);
 }
 static SafetyAdvisor.Action advise(SkyLynMod.Actor a,Frame f,float damage,int attempts){
  return SafetyAdvisor.choose(new SafetyAdvisor.Observation(f.hostiles(),f.projectiles(),f.saturated(),f.attacker().isPresent(),a.getMainHandItem().isEmpty()&&!a.isUsingItem(),a.getHealth(),a.getMaxHealth(),damage,attempts));
 }
 static String defend(SkyLynMod.Actor a,ServerLevel l,Mob target){
  if(!a.isAlive()||a.level()!=l||!target.isAlive()||target.level()!=l||l.getEntity(target.getUUID())!=target||!(target instanceof Enemy)||target.getTarget()!=a||!a.hasLineOfSight(target)||!a.isWithinMeleeAttackRange(target)||!a.getMainHandItem().isEmpty()||a.isUsingItem())return "STALE_TARGET";
  float before=target.getHealth()+target.getAbsorptionAmount();
  a.swing(InteractionHand.MAIN_HAND);
  boolean submitted=a.doHurtTarget(target);
  float after=target.getHealth()+target.getAbsorptionAmount();
  if(!Float.isFinite(after)||!Float.isFinite(before)||(!submitted&&after<before))return "DEFENSE_UNCONFIRMED";
  return submitted?(after<before?"DAMAGE_OBSERVED":"ATTACK_NO_OBSERVED_DAMAGE"):"ATTACK_REJECTED";
 }
}
