package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.GameRules;
import skylyn.minecraft.core.*;
/** Narrow mature-crop adapter. Explicit one-cell grant; expected yield supplied as a hypothesis. */
final class CropSource {
 record Grant(UUID id,Knowledge.Scope scope,BlockPos pos,BlockState state,BlockState support,String expected,long expires,String seed){}
 static boolean visibleMature(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
  if(a.level()!=l||!a.isAlive()||a.isRemoved()||l.getEntity(a.getUUID())!=a||!l.hasChunkAt(p)||!l.hasChunkAt(p.below())||!l.getWorldBorder().isWithinBounds(p)||!l.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING))return false;
  if(HumanProtection.protectedAt(l,p)||HumanProtection.protectedAt(l,p.below()))return false;
  for(var direction:net.minecraft.core.Direction.values()){
   var adjacent=p.relative(direction);
   if(!l.hasChunkAt(adjacent)||HumanProtection.protectedAt(l,adjacent))return false;
  }
  if(WorldObservation.capture(a,p).isEmpty())return false;
  var state=l.getBlockState(p);
  return state.getBlock() instanceof CropBlock crop&&BuiltInRegistries.BLOCK.getKey(crop).getNamespace().equals("minecraft")
   &&crop.isMaxAge(state)&&!state.hasBlockEntity()&&!state.requiresCorrectToolForDrops()&&state.getFluidState().isEmpty()&&state.getDestroySpeed(l,p)==0;
 }
 static boolean valid(SkyLynMod.Actor a,ServerLevel l,Grant g,Knowledge.Scope scope,long now){
  return g.scope().equals(scope)&&now>=0&&now<=g.expires()&&visibleMature(a,l,g.pos())
   &&l.getBlockState(g.pos()).equals(g.state())&&l.getBlockState(g.pos().below()).equals(g.support());
 }
 static boolean renewalSupported(BlockState state,String seed){
  if(seed==null)return false;
  var item=BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(seed));
  return item instanceof net.minecraft.world.item.BlockItem blockItem&&blockItem.getBlock()==state.getBlock()
    &&state.getBlock() instanceof CropBlock crop&&!crop.isMaxAge(crop.defaultBlockState());
 }
 static String harvest(SkyLynMod.Actor a,ServerLevel l,Grant g,Knowledge.Scope scope,long now){
  if(!valid(a,l,g,scope,now))return "STALE_SOURCE";
  // One native loot evaluation after consuming the one-shot grant; never reroll automatically.
  var initial=a.inventory().stage();
  var drops=Block.getDrops(g.state(),l,g.pos(),null,a,ItemStack.EMPTY);
  if(!valid(a,l,g,scope,now)||!sameInventory(initial,a.inventory().stage()))return "HARVEST_UNCONFIRMED";
  var produced=new HashMap<String,Integer>();var staged=a.inventory().stage();var before=CraftBackend.plainStock(staged);
  for(var stack:drops){
   if(stack.isEmpty())continue;
   if(!stack.getComponentsPatch().isEmpty())return "UNSUPPORTED_LOOT";
   produced.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Math::addExact);
   if(g.seed()==null&&!staged.addItem(stack.copy()).isEmpty())return "INVENTORY_FULL";
  }
  if(g.seed()!=null){
   if(!renewalSupported(g.state(),g.seed()))return "UNSUPPORTED_RENEWAL";
   var renewal=RenewalAdvisor.partition(produced,Map.of(g.seed(),1));
   if(!renewal.renewable())return "RENEWAL_INPUT_MISSING";
   // Rebuild staging from original inventory, keeping one sampled seed for the next crop.
   staged=a.inventory().stage();
   boolean reserved=false;
   for(var stack:drops){
    if(stack.isEmpty())continue;
    var copy=stack.copy();
    if(!reserved&&BuiltInRegistries.ITEM.getKey(copy.getItem()).toString().equals(g.seed())){copy.shrink(1);reserved=true;}
    if(!copy.isEmpty()&&!staged.addItem(copy).isEmpty())return "INVENTORY_FULL";
   }
   produced=new HashMap<>(renewal.surplus());
  }
  if(produced.getOrDefault(g.expected(),0)<1)return "YIELD_HYPOTHESIS_NOT_OBSERVED";
  if(!InventoryTransition.matches(before,CraftBackend.plainStock(staged),Map.of(),produced))return "STAGED_EFFECT_INCONSISTENT";
  if(!valid(a,l,g,scope,now))return "STALE_SOURCE";
  // Native destruction without world drops, then transfer exactly the sampled loot.
  // Not atomic and not player break-event parity. Never retry an uncertain mutation.
  if(g.seed()!=null){
   var young=g.state().getBlock().defaultBlockState();
   if(!young.canSurvive(l,g.pos()))return "RENEWAL_CONDITIONS_MISSING";
   if(!l.setBlock(g.pos(),young,Block.UPDATE_ALL))return valid(a,l,g,scope,now)&&sameInventory(initial,a.inventory().stage())?"NATIVE_REJECTED":"HARVEST_UNCONFIRMED";
   if(!l.getBlockState(g.pos()).equals(young)||!l.getBlockState(g.pos().below()).equals(g.support())||!sameInventory(initial,a.inventory().stage()))return "HARVEST_UNCONFIRMED";
   a.inventory().commit(staged);
   return InventoryTransition.matches(before,CraftBackend.plainStock(a.inventory().stage()),Map.of(),produced)?"RENEWAL_OBSERVED":"HARVEST_UNCONFIRMED";
  }
  if(!l.destroyBlock(g.pos(),false,a))return valid(a,l,g,scope,now)&&sameInventory(initial,a.inventory().stage())?"NATIVE_REJECTED":"HARVEST_UNCONFIRMED";
  if(!l.getBlockState(g.pos()).isAir()||!l.getBlockState(g.pos().below()).equals(g.support())||!sameInventory(initial,a.inventory().stage()))return "HARVEST_UNCONFIRMED";
  a.inventory().commit(staged);
  return InventoryTransition.matches(before,CraftBackend.plainStock(a.inventory().stage()),Map.of(),produced)?"HARVEST_OBSERVED":"HARVEST_UNCONFIRMED";
 }
 private static boolean sameInventory(net.minecraft.world.SimpleContainer a,net.minecraft.world.SimpleContainer b){
  if(a.getContainerSize()!=b.getContainerSize())return false;
  for(int i=0;i<a.getContainerSize();i++)if(!ItemStack.matches(a.getItem(i),b.getItem(i)))return false;
  return true;
 }
}
