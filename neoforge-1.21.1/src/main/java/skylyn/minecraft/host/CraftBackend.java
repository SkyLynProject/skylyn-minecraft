package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import skylyn.minecraft.core.CraftGrid;
/** Restricted native crafting backend. No fake player, no output before recipe match. */
final class CraftBackend {
 static Map<String,Integer> plainStock(net.minecraft.world.SimpleContainer inv){
   var stock=new HashMap<String,Integer>();
   for(int i=0;i<inv.getContainerSize();i++){var stack=inv.getItem(i);if(!stack.isEmpty()&&stack.getComponentsPatch().isEmpty())stock.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);}
   return Map.copyOf(stock);
 }
 static boolean station(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
   if(!a.isAlive()||a.isRemoved()||a.level()!=l||l.getEntity(a.getUUID())!=a||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||!l.getBlockState(p).is(Blocks.CRAFTING_TABLE)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return false;
   var hit=l.clip(new net.minecraft.world.level.ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,a));
   return hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&hit.getBlockPos().equals(p);
 }
 static String craft(SkyLynMod.Actor a,ServerLevel l,BlockPos p,CraftGrid grid,String expectedRecipe,String expectedOutput,int expectedCount){
   return craft(a,l,p,grid,expectedRecipe,expectedOutput,expectedCount,()->true);
 }
 static String craft(SkyLynMod.Actor a,ServerLevel l,BlockPos p,CraftGrid grid,String expectedRecipe,String expectedOutput,int expectedCount,java.util.function.BooleanSupplier stillAuthorized){
   if(!stillAuthorized.getAsBoolean())return "CRAFT_ADMISSION_DENIED";
   if(p==null){if(!a.isAlive()||a.isRemoved()||a.level()!=l||l.getEntity(a.getUUID())!=a||grid.width()>2||grid.height()>2)return "PERSONAL_GRID_INVALID";}
   else if(!station(a,l,p))return "STATION_INVALID";
   var initial=a.inventory().stage();var before=plainStock(initial);
   var staged=a.inventory().stage();var cells=new ArrayList<ItemStack>();
   for(String key:grid.cells()){
     if(key.isEmpty()){cells.add(ItemStack.EMPTY);continue;}
     ItemStack chosen=ItemStack.EMPTY;
     for(int i=0;i<staged.getContainerSize();i++){
       var stack=staged.getItem(i);
       if(!stack.isEmpty()&&stack.getComponentsPatch().isEmpty()&&BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(key)){
         chosen=stack.copyWithCount(1);stack.shrink(1);break;
       }
     }
     if(chosen.isEmpty())return "MISSING_INPUT";
     cells.add(chosen);
   }
   var input=CraftingInput.of(grid.width(),grid.height(),cells);
   var match=l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,l);
   if(match.isEmpty())return "NO_MATCH";
   var holder=match.get();var recipe=holder.value();
   if(expectedRecipe!=null&&!holder.id().toString().equals(expectedRecipe))return "RECIPE_CHANGED";
   if(recipe.getClass()!=ShapedRecipe.class&&recipe.getClass()!=ShapelessRecipe.class)return "UNSUPPORTED_RECIPE";
   var output=recipe.assemble(input,l.registryAccess());
   if(output.isEmpty())return "EMPTY_OUTPUT";
   if(expectedOutput!=null&&(!BuiltInRegistries.ITEM.getKey(output.getItem()).toString().equals(expectedOutput)||output.getCount()!=expectedCount))return "OUTPUT_CHANGED";
   var remainders=recipe.getRemainingItems(input);
   for(var stack:remainders)if(!stack.isEmpty()&&!staged.addItem(stack.copy()).isEmpty())return "NO_REMAINDER_SPACE";
   if(!staged.addItem(output.copy()).isEmpty())return "NO_OUTPUT_SPACE";
   var consumed=new HashMap<String,Integer>();var produced=new HashMap<String,Integer>();
   for(var key:grid.cells())if(!key.isEmpty())consumed.merge(key,1,Integer::sum);
   if(!output.getComponentsPatch().isEmpty())return "UNSUPPORTED_OUTPUT_COMPONENTS";
   produced.merge(BuiltInRegistries.ITEM.getKey(output.getItem()).toString(),output.getCount(),Integer::sum);
   for(var stack:remainders)if(!stack.isEmpty()){
     if(!stack.getComponentsPatch().isEmpty())return "UNSUPPORTED_REMAINDER_COMPONENTS";
     produced.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
   }
   if(!skylyn.minecraft.core.InventoryTransition.matches(before,plainStock(staged),consumed,produced))return "STAGED_EFFECT_INCONSISTENT";
   if(!stillAuthorized.getAsBoolean()||!StorageExecution.same(initial,a.inventory().stage()))return "CRAFT_ADMISSION_CHANGED";
   var trace=TechChainTrace.capture(a);
   a.inventory().commit(staged);
   boolean confirmed=StorageExecution.same(staged,a.inventory().stage())&&skylyn.minecraft.core.InventoryTransition.matches(before,plainStock(a.inventory().stage()),consumed,produced);
   if(confirmed&&TechChainTrace.enabled())TechChainTrace.emit(a,"CRAFT",trace,"recipe",holder.id().toString(),"consumed",consumed,"produced",produced,
       "station",p==null?null:TechChainTrace.site(p),"station_block",p==null?null:BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).toString(),
       "grid",grid.cells());
   return confirmed?"COMMITTED":"EFFECT_UNCONFIRMED";
 }
}
