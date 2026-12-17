package skylyn.minecraft.host;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
/** Restricted operator-authorized placement, not player placement parity. */
final class StationBackend {
 static String place(SkyLynMod.Actor a,BlockPos p){return place(a,p,false);}
 static String place(SkyLynMod.Actor a,BlockPos p,boolean furnace){
   var item=furnace?Items.FURNACE:Items.CRAFTING_TABLE;
   var block=furnace?Blocks.FURNACE:Blocks.CRAFTING_TABLE;
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||a.isRemoved()||l.getEntity(a.getUUID())!=a)return "ACTOR_INVALID";
   if(!l.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||l.isOutsideBuildHeight(p)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return "POSITION_INVALID";
   if(!l.getBlockState(p).isAir()||!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP)||!l.getEntities(a,new AABB(p)).isEmpty()||a.getBoundingBox().intersects(new AABB(p)))return "SPACE_INVALID";
   var hit=l.clip(new ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,a));
   if(hit.getType()!=HitResult.Type.MISS)return "OBSTRUCTED";
   var staged=a.inventory().stage();boolean found=false;
   for(int i=0;i<staged.getContainerSize();i++){
     var stack=staged.getItem(i);
     if(stack.is(item)&&stack.getComponentsPatch().isEmpty()){stack.shrink(1);found=true;break;}
   }
   if(!found)return "MISSING_STATION";
   // Consume before world mutation: unknown exceptions must not trigger automatic retries.
   a.inventory().commit(staged);
   try{
     boolean accepted=l.setBlock(p,block.defaultBlockState(),3);
     return accepted&&l.getBlockState(p).is(block)?"PLACED":"PLACEMENT_UNCONFIRMED_ITEM_CONSUMED";
   }catch(RuntimeException ex){return "PLACEMENT_EFFECT_UNKNOWN_ITEM_CONSUMED";}
 }
}
