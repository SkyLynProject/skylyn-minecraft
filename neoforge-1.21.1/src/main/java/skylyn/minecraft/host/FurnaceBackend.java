package skylyn.minecraft.host;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
/** Explicit operator transfers only. Native furnace owns cooking and fuel consumption. */
final class FurnaceBackend {
 static FurnaceBlockEntity access(SkyLynMod.Actor a,BlockPos p){
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||a.isRemoved()||l.getEntity(a.getUUID())!=a||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||!l.getBlockState(p).is(Blocks.FURNACE)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return null;
   if(!l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING))return null;
   var hit=l.clip(new ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,a));
   if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(p))return null;
   return l.getBlockEntity(p) instanceof FurnaceBlockEntity f?f:null;
 }
 static String load(SkyLynMod.Actor a,BlockPos p,int count){
   var f=access(a,p);if(f==null)return "STATION_INVALID";
   if(count<1||count>8)return "COUNT_INVALID";
   if(!f.getItem(0).isEmpty()||!f.getItem(1).isEmpty()||!f.getItem(2).isEmpty())return "FURNACE_NOT_EMPTY";
   var staged=a.inventory().stage();int need=count;boolean fuel=false;
   for(int i=0;i<staged.getContainerSize();i++){
     var s=staged.getItem(i);
     if(!s.getComponentsPatch().isEmpty())continue;
     if(s.is(Items.RAW_IRON)&&need>0){int n=Math.min(need,s.getCount());s.shrink(n);need-=n;}
     else if(s.is(Items.COAL)&&!fuel){s.shrink(1);fuel=true;}
   }
   if(need!=0||!fuel)return "MISSING_INPUT_OR_FUEL";
   // Explicitly authorized empty furnace. No automatic retries after partial mutation.
   a.inventory().commit(staged);
   try{f.setItem(0,new ItemStack(Items.RAW_IRON,count));f.setItem(1,new ItemStack(Items.COAL));f.setChanged();return "LOADED_NOT_COOKED";}
   catch(RuntimeException ex){return "TRANSFER_EFFECT_UNKNOWN";}
 }
 static String collect(SkyLynMod.Actor a,BlockPos p){
   var f=access(a,p);if(f==null)return "STATION_INVALID";
   var output=f.getItem(2).copy();if(output.isEmpty()||!output.is(Items.IRON_INGOT))return "NO_IRON_OUTPUT";
   var staged=a.inventory().stage();
   if(!staged.addItem(output.copy()).isEmpty())return "INVENTORY_FULL";
   // Remove output before crediting inventory; never retry an ambiguous transfer.
   try{f.removeItem(2,output.getCount());f.setChanged();a.inventory().commit(staged);return "COLLECTED "+output.getCount();}
   catch(RuntimeException ex){return "TRANSFER_EFFECT_UNKNOWN";}
 }
}
