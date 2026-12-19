package skylyn.minecraft.host;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import skylyn.minecraft.core.SurvivalPolicy;
import skylyn.minecraft.core.CraftGrid;
final class AutonomySession {
 private final MoveSession move;private final GatherSession gather;private final CombatSession combat;private final PickupSession pickup;
 AutonomySession(MoveSession m,GatherSession g,CombatSession c,PickupSession p){move=m;gather=g;combat=c;pickup=p;}
 void step(SkyLynMod.Actor a,boolean busy){
  if(!a.autonomous||!a.isAlive()||!a.onGround()||!(a.level() instanceof ServerLevel l)||busy)return;
  var enemies=l.getEntitiesOfClass(Mob.class,a.getBoundingBox().inflate(8),m->m instanceof Enemy&&m.isAlive()&&a.hasLineOfSight(m));
  Mob target=null;for(var m:enemies)if(target==null||a.distanceToSqr(m)<a.distanceToSqr(target))target=m;
  String dimension=l.dimension().location().toString();if(!dimension.equals(a.autoDimension)){a.worksite=null;a.chest=null;a.autoDimension=dimension;}
  var inv=a.inventory().snapshot();int wood=(int)Math.min(Integer.MAX_VALUE,inv.count("minecraft:oak_log"));
  boolean table=inv.count("minecraft:crafting_table")>0||a.worksite!=null;
  var action=SurvivalPolicy.choose(false,target!=null,a.getHealth()<=a.getMaxHealth()*.35,target!=null&&a.isWithinMeleeAttackRange(target)&&enemies.size()==1,a.hunger,a.inventory().hasFood(),wood+(inv.count("minecraft:oak_planks")>=4?1:0),table);
  a.autoStatus=action.name();
  if(target==null&&action!=SurvivalPolicy.Action.EAT&&worksite(a,l))return;
  switch(action){
   case FIGHT -> {if(!combat.assign(a,target))move.assignRetreat(a);}
   case RETREAT -> move.assignRetreat(a);
   case EAT -> {int n=a.inventory().eatFood();if(n>0){a.hunger=SurvivalPolicy.eat(a.hunger,n);a.heal(1);}}
   case FOOD -> {
    for(String key:java.util.List.of("minecraft:bread","minecraft:apple","minecraft:carrot","minecraft:potato","minecraft:cooked_beef")){
     boolean found=!l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,a.getBoundingBox().inflate(6),e->e.isAlive()&&a.hasLineOfSight(e)&&net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString().equals(key)).isEmpty();
     if(found){pickup.assign(a,key,1);return;}
    }
    if(inv.count("minecraft:wheat")>=3&&CraftBackend.station(a,l,a.blockPosition().north())){CraftBackend.craft(a,l,a.blockPosition().north(),new CraftGrid(3,1,java.util.List.of("minecraft:wheat","minecraft:wheat","minecraft:wheat")),null,"minecraft:bread",1);return;}
    explore(a,l);
   }
   case WOOD -> gather.assign(a,null,4);
   case PRODUCE -> {
    if(inv.count("minecraft:oak_planks")>=4)CraftBackend.craft(a,l,null,new CraftGrid(2,2,java.util.Collections.nCopies(4,"minecraft:oak_planks")),null,"minecraft:crafting_table",1);
    else CraftBackend.craft(a,l,null,new CraftGrid(1,1,java.util.List.of("minecraft:oak_log")),null,"minecraft:oak_planks",4);
   }
   case EXPLORE -> explore(a,l);
   default -> {}
  }
 }
 private boolean worksite(SkyLynMod.Actor a,ServerLevel l){
  if(!l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING))return false;
  var inv=a.inventory().snapshot();
  if(a.worksite==null&&inv.count("minecraft:crafting_table")>0){
   for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL){
    var p=a.blockPosition().relative(d);
    if(l.hasChunkAt(p)&&l.getWorldBorder().isWithinBounds(p)&&l.getBlockState(p).isAir()&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),net.minecraft.core.Direction.UP)&&l.getEntities(a,new net.minecraft.world.phys.AABB(p)).isEmpty()){
     if(l.setBlockAndUpdate(p,Blocks.CRAFTING_TABLE.defaultBlockState())){a.inventory().take(Items.CRAFTING_TABLE,1);a.worksite=p;a.autoStatus="PLACE_TABLE";return true;}
    }
   }
  }
  if(a.worksite==null||!CraftBackend.station(a,l,a.worksite))return false;
  if(a.hunger<=14&&inv.count("minecraft:wheat")>=3){
   a.autoStatus="CRAFT_BREAD";return CraftBackend.craft(a,l,a.worksite,new CraftGrid(3,1,java.util.Collections.nCopies(3,"minecraft:wheat")),null,"minecraft:bread",1).equals("COMMITTED");
  }
  if(a.hunger<=14)return false;
  if(a.chest==null){
   if(inv.count("minecraft:chest")>0){
    for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL){
     var p=a.blockPosition().relative(d);
     if(l.hasChunkAt(p)&&l.getWorldBorder().isWithinBounds(p)&&l.getBlockState(p).isAir()&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),net.minecraft.core.Direction.UP)&&l.getEntities(a,new net.minecraft.world.phys.AABB(p)).isEmpty()){
      boolean adjacent=false;for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL)if(!l.hasChunkAt(p.relative(side))||l.getBlockState(p.relative(side)).is(Blocks.CHEST))adjacent=true;
      if(!adjacent&&l.setBlockAndUpdate(p,Blocks.CHEST.defaultBlockState())){a.inventory().take(Items.CHEST,1);a.chest=p;a.autoStatus="PLACE_CHEST";return true;}
     }
    }
   }else if(inv.count("minecraft:oak_planks")>=8){
    a.autoStatus="CRAFT_CHEST";return CraftBackend.craft(a,l,a.worksite,new CraftGrid(3,3,java.util.List.of("minecraft:oak_planks","minecraft:oak_planks","minecraft:oak_planks","minecraft:oak_planks","","minecraft:oak_planks","minecraft:oak_planks","minecraft:oak_planks","minecraft:oak_planks")),null,"minecraft:chest",1).equals("COMMITTED");
   }else if(a.hunger>14){
    if(inv.count("minecraft:oak_log")>0)return CraftBackend.craft(a,l,null,new CraftGrid(1,1,java.util.List.of("minecraft:oak_log")),null,"minecraft:oak_planks",4).equals("COMMITTED");
    return gather.assign(a,null,4);
   }
  }
  if(a.chest!=null&&l.hasChunkAt(a.chest)&&a.getEyePosition().distanceToSqr(Vec3.atCenterOf(a.chest))<=9&&l.clip(new net.minecraft.world.level.ClipContext(a.getEyePosition(),Vec3.atCenterOf(a.chest),net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,a)).getBlockPos().equals(a.chest)&&l.getBlockEntity(a.chest) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest){
   if(a.inventory().deposit(chest)){a.autoStatus="DEPOSIT_SURPLUS";return true;}
  }
  return false;
 }
 private void explore(SkyLynMod.Actor a,ServerLevel l){
  var origin=a.blockPosition();
  for(int i=0;i<8;i++){
   var p=origin.offset(a.getRandom().nextInt(13)-6,0,a.getRandom().nextInt(13)-6);
   if(p.equals(origin)||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||!l.getBlockState(p).isAir()||!l.getBlockState(p.above()).isAir()||!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),net.minecraft.core.Direction.UP))continue;
   move.assign(a,p);return;
  }
 }
}
