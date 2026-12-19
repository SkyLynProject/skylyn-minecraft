package skylyn.minecraft.host;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import skylyn.minecraft.core.CombatRiskAdvisor;
import skylyn.minecraft.core.CombatEvidence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ShieldItem;

/** Explicit, bounded melee action. Target selection and all world access stay on the server thread. */
final class CombatSession implements AutoCloseable {
 private static final int MAX_ATTACKS=8;
 private static final int MAX_PURSUITS=2;
 private static final int MAX_NO_PROGRESS_HITS=2;
 private static final int ATTACK_INTERVAL=20;
 private static final int MAX_DURATION=200;
 private static final int MAX_RECORDED_STATUSES=4096;

 private static final class Job {
  final SkyLynMod.Actor actor;
  final ServerLevel level;
  final UUID target;
  final UUID task=UUID.randomUUID();
  final long startTick;
  final long deadline;
  long nextAttack;
  int attempts;
  int replacements;
  int armorEquips;
  int shieldEquips;
  int guardStarts;
  int pursuits;
  int observedDamageHits;
  int noProgressHits;
  int additionalVisibleThreats;
  int incomingProjectileThreats;
  int healthLossObservations;
  float lastHealth;
  float damageTaken;
  float damageDealt;
  boolean guarding;
  boolean pursuing;
  boolean threatDensitySaturated;
  boolean projectileDensitySaturated;
  Job(SkyLynMod.Actor actor,ServerLevel level,UUID target,long now){
   this.actor=actor;this.level=level;this.target=target;startTick=now;deadline=now+MAX_DURATION;nextAttack=now;lastHealth=actor.getHealth();
  }
 }
 private record Retreat(SkyLynMod.Actor actor,String reason,UUID task){}

 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new LinkedHashMap<>();
 private final Map<UUID,Retreat> retreats=new LinkedHashMap<>();
 private final CombatEvidence evidence=new CombatEvidence(MAX_RECORDED_STATUSES);
 private final MoveSession movement;
 private long tick;

 CombatSession(MoveSession movement){this.movement=movement;}

 private void remember(UUID actor,String status){
  statuses.put(actor,status);
  while(statuses.size()>MAX_RECORDED_STATUSES)statuses.remove(statuses.keySet().iterator().next());
 }

 boolean assign(SkyLynMod.Actor actor,net.minecraft.world.entity.Entity entity){
  stop(actor);
  if(!(actor.level() instanceof ServerLevel level)||entity==actor||entity.level()!=level
      ||!(entity instanceof Mob target)||!(target instanceof Enemy)||!target.isAlive()){
   remember(actor.getUUID(),"INVALID_TARGET");return false;
  }
  if(CombatRiskAdvisor.healthAdvice(actor.getHealth(),actor.getMaxHealth(),0)==CombatRiskAdvisor.Advice.LOW_HEALTH){
   remember(actor.getUUID(),"ACTOR_LOW_HEALTH");return false;
  }
  if(!actor.hasLineOfSight(target)){
   remember(actor.getUUID(),"NO_LINE_OF_SIGHT");return false;
  }
  if(!actor.isWithinMeleeAttackRange(target)){
   remember(actor.getUUID(),"OUT_OF_RANGE");return false;
  }
  var additionalThreats=movement.visibleThreats(actor,target.getUUID());
  if(additionalThreats.saturated()){
   remember(actor.getUUID(),"COMBAT_THREAT_DENSITY_LIMIT");return false;
  }
  if(additionalThreats.count()>0){
   remember(actor.getUUID(),"ADDITIONAL_VISIBLE_THREATS");return false;
  }
  var projectileThreats=movement.incomingProjectiles(actor);
  if(projectileThreats.saturated()){
   remember(actor.getUUID(),"COMBAT_PROJECTILE_DENSITY_LIMIT");return false;
  }
  if(projectileThreats.count()>0){
   remember(actor.getUUID(),"INCOMING_PROJECTILE_THREAT");return false;
  }
  var job=new Job(actor,level,target.getUUID(),tick);
  if(actor.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()&&actor.inventory().equipReplacementWeapon(actor))job.replacements++;
  job.armorEquips+=actor.inventory().fillMissingArmor(actor);
  if(actor.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()&&actor.inventory().equipReplacementShield(actor))job.shieldEquips++;
  jobs.put(actor.getUUID(),job);
  remember(actor.getUUID(),"ACTIVE");return true;
 }

 void tick(){
  tick++;
  syncRetreats();
  if(jobs.isEmpty())return;
  int budget=Math.min(4,jobs.size());
  for(int i=0;i<budget&&!jobs.isEmpty();i++){
   var entry=jobs.entrySet().iterator().next();var key=entry.getKey();Job job=entry.getValue();
   jobs.remove(key);jobs.put(key,job);advance(job);
  }
 }

 private void advance(Job job){
  var actor=job.actor;
  if(!actor.isAlive()||actor.isRemoved()||actor.level()!=job.level||job.level.getEntity(actor.getUUID())!=actor){
   finish(job,"ACTOR_UNAVAILABLE");return;
  }
  observeHealth(job);
  job.armorEquips+=actor.inventory().fillMissingArmor(actor);
  if(actor.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()&&actor.inventory().equipReplacementShield(actor))job.shieldEquips++;
  var hard=CombatRiskAdvisor.healthAdvice(actor.getHealth(),actor.getMaxHealth(),job.damageTaken);
  if(hard!=CombatRiskAdvisor.Advice.CONTINUE){retreat(job,hard.name());return;}
  var entity=job.level.getEntity(job.target);
  if(!(entity instanceof Mob target)||!(target instanceof Enemy)||!target.isAlive()){
   finish(job,"TARGET_DEFEATED_OR_LOST");return;
  }
  var additionalThreats=movement.visibleThreats(actor,target.getUUID());
  job.additionalVisibleThreats=additionalThreats.count();job.threatDensitySaturated=additionalThreats.saturated();
  // Preserve the earlier hostile-threat priority and avoid unnecessary projectile scans.
  if(!job.threatDensitySaturated && job.additionalVisibleThreats==0){
   var projectileThreats=movement.incomingProjectiles(actor);
   job.incomingProjectileThreats=projectileThreats.count();
   job.projectileDensitySaturated=projectileThreats.saturated();
  }
  var advice=CombatRiskAdvisor.assess(new CombatRiskAdvisor.Observation(
      actor.getHealth(),actor.getMaxHealth(),job.damageTaken,job.damageDealt,
      job.observedDamageHits,job.additionalVisibleThreats,job.threatDensitySaturated,
      job.incomingProjectileThreats,job.projectileDensitySaturated));
  if(advice!=CombatRiskAdvisor.Advice.CONTINUE){retreat(job,advice.name());return;}
  if(tick>=job.deadline){finish(job,"TIMEOUT");return;}
  if(!actor.hasLineOfSight(target)){finish(job,"NO_LINE_OF_SIGHT");return;}
  if(job.pursuing){
   if(actor.isWithinMeleeAttackRange(target)){
    movement.stop(actor);job.pursuing=false;
   }else{
    String movementStatus=movement.status(actor);
    if("ACTIVE".equals(movementStatus))return;
    job.pursuing=false;
    if(!"ARRIVED".equals(movementStatus)){finish(job,"PURSUIT_FAILED_"+movementStatus);return;}
    startPursuit(job,target);return;
   }
  }
  if(!actor.isWithinMeleeAttackRange(target)){startPursuit(job,target);return;}
  if(tick<job.nextAttack){maintainGuard(job,target);return;}

  stopGuard(job);
  job.attempts++;
  actor.present(skylyn.minecraft.core.ActionPresentation.ATTACK,actor.getMainHandItem(),target.blockPosition(),9,true);
  float targetEffectiveHealth=effectiveHealth(target);
  boolean damaged=actor.doHurtTarget(target);
  float observedDamage=Math.max(0.0f,targetEffectiveHealth-effectiveHealth(target));
  if(observedDamage>0.0f){
   job.damageDealt+=observedDamage;job.observedDamageHits++;job.noProgressHits=0;
  }else if(damaged)job.noProgressHits++;
  boolean weaponBroke=damaged&&wearMainHand(actor);
  if(!target.isAlive()){finish(job,"TARGET_DEFEATED");return;}
  if(!damaged){finish(job,"NO_DAMAGE");return;}
  if(job.noProgressHits>=MAX_NO_PROGRESS_HITS){retreat(job,"NO_PROGRESS");return;}
  if(weaponBroke){
   if(!actor.inventory().equipReplacementWeapon(actor)){finish(job,"WEAPON_BROKE_NO_REPLACEMENT");return;}
   job.replacements++;
  }
  if(job.attempts>=MAX_ATTACKS){finish(job,"ATTEMPT_LIMIT");return;}
  job.nextAttack=tick+ATTACK_INTERVAL;
  maintainGuard(job,target);
 }

 private float effectiveHealth(Mob target){
  return Math.max(0.0f,target.getHealth())+Math.max(0.0f,target.getAbsorptionAmount());
 }

 private float exchangeRatio(Job job){return job.damageDealt>0.0f?job.damageTaken/job.damageDealt:0.0f;}

 private void observeHealth(Job job){
  float current=job.actor.getHealth();
  if(current<job.lastHealth){job.damageTaken+=job.lastHealth-current;job.healthLossObservations++;}
  job.lastHealth=current;
 }

 private void startPursuit(Job job,Mob target){
  stopGuard(job);
  if(job.pursuits>=MAX_PURSUITS){finish(job,"PURSUIT_LIMIT");return;}
  if(!movement.assignApproach(job.actor,target)){
   finish(job,"PURSUIT_REJECTED_"+movement.status(job.actor));return;
  }
  job.pursuing=true;job.pursuits++;
 }

 private void retreat(Job job,String reason){
  if(job.pursuing){movement.stop(job.actor);job.pursuing=false;}
  boolean assigned="PROJECTILE_THREAT".equals(reason)&&movement.assignProjectileRetreat(job.actor);
  if(!assigned)assigned=movement.assignRetreat(job.actor);
  if(assigned)retreats.put(job.actor.getUUID(),new Retreat(job.actor,reason,job.task));
  String unavailable="LOW_HEALTH".equals(reason)?"ACTOR_LOW_HEALTH_RETREAT_UNAVAILABLE":reason+"_RETREAT_UNAVAILABLE";
  finish(job,assigned?reason+"_RETREATING":unavailable);
 }

 private void maintainGuard(Job job,Mob target){
  var actor=job.actor;var offhand=actor.getItemBySlot(EquipmentSlot.OFFHAND);
  if(!(offhand.getItem() instanceof ShieldItem)){stopGuard(job);return;}
  actor.lookAt(target,30.0f,30.0f);
  if(actor.isUsingItem()&&actor.getUsedItemHand()==InteractionHand.OFF_HAND){job.guarding=true;return;}
  if(actor.isUsingItem())actor.stopUsingItem();
  actor.startUsingItem(InteractionHand.OFF_HAND);
  job.guarding=actor.isUsingItem()&&actor.getUsedItemHand()==InteractionHand.OFF_HAND;
  if(job.guarding)job.guardStarts++;
 }

 private void stopGuard(Job job){
  var actor=job.actor;
  if(actor.isUsingItem()&&actor.getUsedItemHand()==InteractionHand.OFF_HAND
      &&actor.getUseItem().getItem() instanceof ShieldItem)actor.stopUsingItem();
  job.guarding=false;
 }

 private boolean wearMainHand(SkyLynMod.Actor actor){
  var weapon=actor.getItemBySlot(EquipmentSlot.MAINHAND);
  if(weapon.isEmpty()||!weapon.isDamageableItem())return false;
  weapon.hurtAndBreak(1,actor,EquipmentSlot.MAINHAND);
  return actor.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
 }

 boolean active(SkyLynMod.Actor actor){return jobs.containsKey(actor.getUUID());}
 boolean busy(SkyLynMod.Actor actor){return active(actor)||retreats.containsKey(actor.getUUID());}
 String status(SkyLynMod.Actor actor){
  var job=jobs.get(actor.getUUID());
  return job!=null?"ACTIVE phase="+(job.pursuing?"PURSUING":"MELEE")+" pursuits="+job.pursuits
      +(job.pursuing?" movement="+movement.status(actor):"")+" attempts="+job.attempts+" weapon_replacements="+job.replacements+" armor_equips="+job.armorEquips
      +" armor_missing="+actor.inventory().missingArmorSlots(actor)+" shield_equips="+job.shieldEquips+" shield="+guardState(job)
      +" guard_starts="+job.guardStarts+" damage_dealt="+job.damageDealt+" observed_damage_hits="+job.observedDamageHits
      +" no_progress_hits="+job.noProgressHits+" damage_taken="+job.damageTaken+" exchange_ratio="+exchangeRatio(job)
      +" health_loss_observations="+job.healthLossObservations+" additional_visible_threats="+job.additionalVisibleThreats
      +" threat_density_saturated="+job.threatDensitySaturated+" incoming_projectile_threats="+job.incomingProjectileThreats
      +" projectile_density_saturated="+job.projectileDensitySaturated:statuses.getOrDefault(actor.getUUID(),"IDLE");
 }
 private String guardState(Job job){
  var actor=job.actor;
  if(!(actor.getItemBySlot(EquipmentSlot.OFFHAND).getItem() instanceof ShieldItem))return "NONE";
  if(job.guarding&&actor.isUsingItem()&&actor.getUsedItemHand()==InteractionHand.OFF_HAND)
    return actor.isBlocking()?"BLOCKING":"RAISING";
  return "READY";
 }
 void stop(SkyLynMod.Actor actor){
  var job=jobs.remove(actor.getUUID());
  if(job!=null)finish(job,"STOPPED");
  var retreat=retreats.remove(actor.getUUID());
  if(retreat!=null){movement.stop(actor);remember(actor.getUUID(),retreat.reason()+"_RETREAT_CANCELLED");
   evidence.update(actor.getUUID(),retreat.task(),retreat.reason()+"_RETREAT_CANCELLED",tick);}
 }
 private void syncRetreats(){
  var iterator=retreats.entrySet().iterator();
  while(iterator.hasNext()){
   var entry=iterator.next();var retreat=entry.getValue();String movementStatus=movement.status(retreat.actor());
   if("ACTIVE".equals(movementStatus))continue;
   iterator.remove();
   String result="ARRIVED".equals(movementStatus)?retreat.reason()+"_RETREAT_ARRIVED":
       retreat.reason()+"_RETREAT_FAILED_"+movementStatus;
   remember(entry.getKey(),result);evidence.update(entry.getKey(),retreat.task(),result,tick);
  }
 }
 private void finish(Job job,String status){
  if(job.pursuing){movement.stop(job.actor);job.pursuing=false;}
  stopGuard(job);
  if(jobs.get(job.actor.getUUID())==job)jobs.remove(job.actor.getUUID());
  evidence.record(new CombatEvidence.Snapshot(job.task,job.actor.getUUID(),job.target,
      job.startTick,tick,status,job.attempts,job.observedDamageHits,job.damageDealt,job.damageTaken,
      job.pursuits,job.guardStarts,job.additionalVisibleThreats,job.threatDensitySaturated,
      job.incomingProjectileThreats,job.projectileDensitySaturated));
  remember(job.actor.getUUID(),status);
 }
 String evidenceStatus(SkyLynMod.Actor actor){return evidence.latest(actor.getUUID()).map(Object::toString).orElse("NO_COMPLETED_MELEE_EVIDENCE");}
 @Override public void close(){
  for(var job:new ArrayList<>(jobs.values()))finish(job,"STOPPED");
  for(var retreat:new ArrayList<>(retreats.values()))movement.stop(retreat.actor());
  jobs.clear();retreats.clear();statuses.clear();evidence.clear();
 }
}
