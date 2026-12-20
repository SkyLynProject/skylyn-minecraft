package skylyn.minecraft.host;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import skylyn.minecraft.core.CombatRiskAdvisor;
import skylyn.minecraft.core.CombatEvidence;
import skylyn.minecraft.core.RangedEvidence;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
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
  final java.util.function.BooleanSupplier permitted;
  skylyn.minecraft.core.CapabilityProcess pursuitProcess;
  long nextAttack;
  long drawUntil=-1,flightUntil;boolean ranged;AbstractArrow arrow;RangedEvidence shot;String shotStatus="none";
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
  Job(SkyLynMod.Actor actor,ServerLevel level,UUID target,long now,java.util.function.BooleanSupplier permitted){
   this.actor=actor;this.level=level;this.target=target;this.permitted=permitted;startTick=now;deadline=now+MAX_DURATION;nextAttack=now;lastHealth=actor.getHealth();
  }
 }
 private record Retreat(SkyLynMod.Actor actor,String reason,UUID task,skylyn.minecraft.core.CapabilityProcess process){}

 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new LinkedHashMap<>();
 private final Map<UUID,Retreat> retreats=new LinkedHashMap<>();
 private final CombatEvidence evidence=new CombatEvidence(MAX_RECORDED_STATUSES);
 private final Map<UUID,String> rangedReports=new LinkedHashMap<>();
 private final MoveSession movement;
 static final String RANGED_TAG="skylyn_scoped_arrow";
 private final Map<UUID,Job> arrows=new LinkedHashMap<>();
 private long tick;

 CombatSession(MoveSession movement){this.movement=movement;}

 private void remember(UUID actor,String status){
  statuses.put(actor,status);
  while(statuses.size()>MAX_RECORDED_STATUSES)statuses.remove(statuses.keySet().iterator().next());
 }

 boolean assign(SkyLynMod.Actor actor,net.minecraft.world.entity.Entity entity){
  return assignScoped(actor,entity,()->true,false);
 }
 boolean assignScoped(SkyLynMod.Actor actor,net.minecraft.world.entity.Entity entity,java.util.function.BooleanSupplier permitted){return assignScoped(actor,entity,permitted,true);}
 private boolean assignScoped(SkyLynMod.Actor actor,net.minecraft.world.entity.Entity entity,java.util.function.BooleanSupplier permitted,boolean allowRanged){
  stop(actor);rangedReports.remove(actor.getUUID());
  if(!permitted.getAsBoolean()){remember(actor.getUUID(),"AUTHORITY_REJECTED");return false;}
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
  boolean ranged=allowRanged&&rangedReady(actor,target);
  if(!ranged&&!actor.isWithinMeleeAttackRange(target)){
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
  var job=new Job(actor,level,target.getUUID(),tick,permitted);
  job.ranged=ranged;
  if(ranged){if(!actor.inventory().equipBow(actor)){remember(actor.getUUID(),"BOW_EQUIP_UNCONFIRMED");return false;}}
  else {
   if(actor.inventory().selectMeleeWeapon(actor))job.replacements++;
   if(allowRanged&&ActorInventory.plainBow(actor.getMainHandItem())&&!actor.inventory().stowBow(actor)){
    remember(actor.getUUID(),"BOW_STOW_UNCONFIRMED");return false;
   }
  }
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
  if(!job.permitted.getAsBoolean()){finish(job,"AUTHORITY_LOST");return;}
  observeHealth(job);
  job.armorEquips+=actor.inventory().fillMissingArmor(actor);
  if(actor.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()&&actor.inventory().equipReplacementShield(actor))job.shieldEquips++;
  var hard=CombatRiskAdvisor.healthAdvice(actor.getHealth(),actor.getMaxHealth(),job.damageTaken);
  if(hard!=CombatRiskAdvisor.Advice.CONTINUE){retreat(job,hard.name());return;}
  if(job.ranged&&job.shot!=null&&job.shot.state()==RangedEvidence.State.DAMAGE_OBSERVED){finish(job,"RANGED_DAMAGE_OBSERVED");return;}
  var entity=job.level.getEntity(job.target);
  if(!(entity instanceof Mob target)||!(target instanceof Enemy)||!target.isAlive()){
   finish(job,job.shot!=null&&job.shot.state()==RangedEvidence.State.DAMAGE_OBSERVED?"RANGED_DAMAGE_OBSERVED":"TARGET_DEFEATED_OR_LOST");return;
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
  if(job.ranged){advanceRanged(job,target);return;}

  if(!actor.hasLineOfSight(target)){finish(job,"NO_LINE_OF_SIGHT");return;}
  if(job.pursuing){
   if(actor.isWithinMeleeAttackRange(target)){
    if(movement.ownsProcess(actor,job.pursuitProcess))movement.stop(actor);job.pursuing=false;
   }else{
    var receipt=job.pursuitProcess==null?null:job.pursuitProcess.snapshot();
    if(receipt!=null&&receipt.state()==skylyn.minecraft.core.CapabilityProcess.State.RUNNING&&movement.ownsProcess(actor,job.pursuitProcess))return;
    String movementStatus=receipt!=null&&receipt.state()==skylyn.minecraft.core.CapabilityProcess.State.OBSERVED&&receipt.confirmed()>0?receipt.detail():"HANDLE_LOST_OR_BLOCKED";
    job.pursuing=false;
    if(!"ARRIVED".equals(movementStatus)){finish(job,"PURSUIT_FAILED_"+movementStatus);return;}
    startPursuit(job,target);return;
   }
  }
  if(!actor.isWithinMeleeAttackRange(target)){startPursuit(job,target);return;}
  if(tick<job.nextAttack){maintainGuard(job,target);return;}

  if(!job.permitted.getAsBoolean()){finish(job,"AUTHORITY_LOST");return;}
  stopGuard(job);
  if(actor.inventory().selectMeleeWeapon(actor))job.replacements++;
  job.attempts++;
  actor.present(skylyn.minecraft.core.ActionPresentation.ATTACK,actor.getMainHandItem(),target.blockPosition(),9,true);
  float targetEffectiveHealth=effectiveHealth(target);
  boolean damaged=actor.doHurtTarget(target);
  float observedDamage=Math.max(0.0f,targetEffectiveHealth-effectiveHealth(target));
  if(observedDamage>0.0f){
   job.damageDealt+=observedDamage;job.observedDamageHits++;job.noProgressHits=0;
  }else if(damaged)job.noProgressHits++;
  boolean weaponBroke=damaged&&wearMainHand(actor);
  if(!target.isAlive()){finish(job,observedDamage>0?"TARGET_DEFEATED":"TARGET_DEFEATED_OR_LOST");return;}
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

 static boolean rangedReady(SkyLynMod.Actor a,Mob target){
  return target!=null&&target.isAlive()&&target instanceof Enemy&&target.level()==a.level()&&!a.isWithinMeleeAttackRange(target)
    &&a.distanceToSqr(target)<=64&&a.hasLineOfSight(target)&&a.inventory().bowReady(a);
 }
 private boolean clearShot(Job job,Mob target){
  var a=job.actor;
  if(!rangedReady(a,target)||!job.permitted.getAsBoolean())return false;
  // Conservative local trial: no non-target living entity in the expanded bounding corridor.
  var corridor=new AABB(a.getEyePosition(),target.getBoundingBox().getCenter()).inflate(1.5);
  return job.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,corridor,e->e!=a&&e!=target&&e.isAlive()).isEmpty();
 }
 private void advanceRanged(Job job,Mob target){
  var a=job.actor;
  if(job.shot!=null){
   if(job.shot.state()==RangedEvidence.State.DAMAGE_OBSERVED){finish(job,"RANGED_DAMAGE_OBSERVED");return;}
   if(job.arrow==null||!job.arrow.isAlive()||tick>=job.flightUntil){finish(job,"RANGED_NO_CONFIRMED_DAMAGE");return;}
   if(!job.permitted.getAsBoolean()){finish(job,"AUTHORITY_LOST");return;}
   return;
  }
  if(!clearShot(job,target)||!ActorInventory.plainBow(a.getMainHandItem())){finish(job,"RANGED_CONDITION_CHANGED");return;}
  stopGuard(job);
  a.lookAt(target,30.0f,30.0f);
  if(job.drawUntil<0){
   if(a.isUsingItem())a.stopUsingItem();
   a.startUsingItem(InteractionHand.MAIN_HAND);job.drawUntil=tick+20;return;
  }
  if(!a.isUsingItem()||a.getUsedItemHand()!=InteractionHand.MAIN_HAND){finish(job,"RANGED_DRAW_INTERRUPTED");return;}
  if(tick<job.drawUntil)return;
  // Server-side vanilla arrow, with real ammo and durability expenditure.
  var before=a.inventory().stage();var next=a.inventory().stage();ItemStack ammo=ItemStack.EMPTY;
  for(int i=0;i<next.getContainerSize();i++){
   var s=next.getItem(i);
   if(s.is(Items.ARROW)&&s.getComponentsPatch().isEmpty()){ammo=s.copyWithCount(1);s.shrink(1);break;}
  }
  if(ammo.isEmpty()||!StorageExecution.same(before,a.inventory().stage())||!clearShot(job,target)){finish(job,"RANGED_INPUT_STALE");return;}
  var bow=a.getMainHandItem();
  var arrow=new Arrow(job.level,a,ammo,bow.copy());
  if(!arrow.addTag(RANGED_TAG)){finish(job,"RANGED_TAG_REJECTED");return;}
  arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
  var aim=target.getBoundingBox().getCenter().subtract(arrow.position());
  arrow.shoot(aim.x,aim.y,aim.z,3.0f,1.0f);
  job.shot=new RangedEvidence(arrow.getUUID(),target.getUUID(),a.getUUID(),tick+40);
  job.arrow=arrow;job.flightUntil=tick+40;
  a.stopUsingItem();job.drawUntil=-1;
  a.inventory().commit(next);
  if(!StorageExecution.same(next,a.inventory().stage())){finish(job,"RANGED_AMMO_UNCONFIRMED");return;}
  int debit=CraftBackend.plainStock(before).getOrDefault("minecraft:arrow",0)-CraftBackend.plainStock(a.inventory().stage()).getOrDefault("minecraft:arrow",0);
  if(debit!=1){finish(job,"RANGED_AMMO_UNCONFIRMED");return;}
  int priorDamage=bow.getDamageValue(),maxDamage=bow.getMaxDamage();
  bow.hurtAndBreak(1,a,EquipmentSlot.MAINHAND);
  var afterBow=a.getMainHandItem();
  if(priorDamage+1>=maxDamage?!afterBow.isEmpty():!ActorInventory.plainBow(afterBow)||afterBow.getDamageValue()!=priorDamage+1){finish(job,"RANGED_BOW_UNCONFIRMED");return;}
  boolean spawned=job.level.addFreshEntity(arrow);
  if(!job.shot.launched(debit,spawned)){finish(job,"RANGED_LAUNCH_UNCONFIRMED");return;}
  arrows.put(arrow.getUUID(),job);job.attempts++;
  a.present(skylyn.minecraft.core.ActionPresentation.ATTACK,a.getMainHandItem(),target.blockPosition(),9,true);
 }
 // Native impact events fail closed for tagged arrows, even after a session has been lost.
 void impact(ProjectileImpactEvent event){
  var arrow=event.getProjectile();if(!(arrow.level() instanceof ServerLevel)||!arrow.getTags().contains(RANGED_TAG))return;
  var job=arrows.get(arrow.getUUID());
  if(job==null||job.arrow!=arrow||!(event.getRayTraceResult() instanceof EntityHitResult hit)
     ||arrow.getOwner()!=job.actor||!hit.getEntity().isAlive()||hit.getEntity().level()!=job.level||!job.shot.permits(arrow.getUUID(),hit.getEntity().getUUID(),job.actor.getUUID(),tick,job.permitted.getAsBoolean())){
   event.setCanceled(true);arrow.discard();
  }
 }
 void rangedDamage(LivingDamageEvent.Post event){
  if(!(event.getSource().getDirectEntity() instanceof AbstractArrow arrow))return;
  var job=arrows.get(arrow.getUUID());
  if(job==null||job.arrow!=arrow||event.getSource().getEntity()!=job.actor)return;
  if(job.shot.damage(arrow.getUUID(),event.getEntity().getUUID(),job.actor.getUUID(),tick,job.permitted.getAsBoolean(),event.getNewDamage())){
   job.damageDealt+=job.shot.damage();job.observedDamageHits++;
  }
 }
 private void endRanged(Job job,String status){
  if(!job.ranged)return;
  if(job.actor.isUsingItem()&&job.actor.getUsedItemHand()==InteractionHand.MAIN_HAND&&job.actor.getUseItem().is(Items.BOW))job.actor.stopUsingItem();
  if(job.shot!=null){
   job.shot.end(status.equals("AUTHORITY_LOST")||status.equals("STOPPED"));
   job.shotStatus=job.shot.state().name();
  }
  if(job.arrow!=null){arrows.remove(job.arrow.getUUID());job.arrow.discard();}
  rangedReports.put(job.actor.getUUID(),"combat="+job.task+" target="+job.target+" projectile="+(job.shot==null?"none":job.shot.projectile())
    +" launched="+(job.attempts>0)+" state="+job.shotStatus+" damage="+(job.shot==null?0:job.shot.damage())+" status="+status);
  while(rangedReports.size()>MAX_RECORDED_STATUSES)rangedReports.remove(rangedReports.keySet().iterator().next());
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
  job.pursuitProcess=movement.process(job.actor);
  if(job.pursuitProcess==null){finish(job,"PURSUIT_HANDLE_LOST");return;}
  job.pursuing=true;job.pursuits++;
 }

 private void retreat(Job job,String reason){
  if(job.pursuing){if(movement.ownsProcess(job.actor,job.pursuitProcess))movement.stop(job.actor);job.pursuing=false;}
  boolean assigned="PROJECTILE_THREAT".equals(reason)&&movement.assignProjectileRetreat(job.actor);
  if(!assigned)assigned=movement.assignRetreat(job.actor);
  if(assigned){var process=movement.process(job.actor);assigned=process!=null;if(assigned)retreats.put(job.actor.getUUID(),new Retreat(job.actor,reason,job.task,process));}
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
  return job!=null?"ACTIVE phase="+(job.pursuing?"PURSUING":job.ranged?"RANGED":"MELEE")+" pursuits="+job.pursuits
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
  if(retreat!=null){if(movement.ownsProcess(actor,retreat.process()))movement.stop(actor);remember(actor.getUUID(),retreat.reason()+"_RETREAT_CANCELLED");
   evidence.update(actor.getUUID(),retreat.task(),retreat.reason()+"_RETREAT_CANCELLED",tick);}
 }
 private void syncRetreats(){
  var iterator=retreats.entrySet().iterator();
  while(iterator.hasNext()){
   var entry=iterator.next();var retreat=entry.getValue();var receipt=retreat.process().snapshot();
   if(receipt.state()==skylyn.minecraft.core.CapabilityProcess.State.RUNNING&&movement.ownsProcess(retreat.actor(),retreat.process()))continue;
   String movementStatus=receipt.state()==skylyn.minecraft.core.CapabilityProcess.State.OBSERVED&&receipt.confirmed()>0?receipt.detail():"HANDLE_LOST_OR_BLOCKED";
   iterator.remove();
   String result="ARRIVED".equals(movementStatus)?retreat.reason()+"_RETREAT_ARRIVED":
       retreat.reason()+"_RETREAT_FAILED_"+movementStatus;
   remember(entry.getKey(),result);evidence.update(entry.getKey(),retreat.task(),result,tick);
  }
 }
 private void finish(Job job,String status){
  endRanged(job,status);
  if(job.pursuing){if(movement.ownsProcess(job.actor,job.pursuitProcess))movement.stop(job.actor);job.pursuing=false;}
  stopGuard(job);
  if(jobs.get(job.actor.getUUID())==job)jobs.remove(job.actor.getUUID());
  evidence.record(new CombatEvidence.Snapshot(job.task,job.actor.getUUID(),job.target,
      job.startTick,tick,status,job.attempts,job.observedDamageHits,job.damageDealt,job.damageTaken,
      job.pursuits,job.guardStarts,job.additionalVisibleThreats,job.threatDensitySaturated,
      job.incomingProjectileThreats,job.projectileDensitySaturated));
  remember(job.actor.getUUID(),status);
 }
 String rangedReport(SkyLynMod.Actor actor){return rangedReports.get(actor.getUUID());}
 String evidenceStatus(SkyLynMod.Actor actor){return evidence.latest(actor.getUUID()).map(Object::toString).orElse("NO_COMPLETED_MELEE_EVIDENCE");}
 @Override public void close(){
  for(var job:new ArrayList<>(jobs.values()))finish(job,"STOPPED");
  for(var retreat:new ArrayList<>(retreats.values()))if(movement.ownsProcess(retreat.actor(),retreat.process()))movement.stop(retreat.actor());
  jobs.clear();retreats.clear();statuses.clear();evidence.clear();arrows.clear();rangedReports.clear();
 }
}
