package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.*;
/** Explicitly designated ordinary single chest; no implicit access to other containers. */
final class StorageExecution {
 record Grant(Knowledge.Scope scope,BlockPos pos,ChestBlockEntity chest,boolean withdraw,boolean deposit,long expires){}
 static Optional<ChestBlockEntity> visible(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
  if(a.level()!=l||WorldObservation.capture(a,p).isEmpty())return Optional.empty();
  var state=l.getBlockState(p);
  if(!state.is(Blocks.CHEST)||state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE||!l.hasChunkAt(p.above())||!l.getBlockState(p.above()).isAir())return Optional.empty();
  if(!(l.getBlockEntity(p) instanceof ChestBlockEntity chest)||chest.getClass()!=ChestBlockEntity.class||chest.isRemoved()||chest.getLootTable()!=null||chest.saveWithoutMetadata(l.registryAccess()).contains("Lock"))return Optional.empty();
  return Optional.of(chest);
 }
 static SimpleContainer snapshot(ChestBlockEntity chest){
  var inv=new SimpleContainer(chest.getContainerSize());
  for(int i=0;i<inv.getContainerSize();i++)inv.setItem(i,chest.getItem(i).copy());
  return inv;
 }
 static boolean same(SimpleContainer a,SimpleContainer b){
  if(a.getContainerSize()!=b.getContainerSize())return false;
  for(int i=0;i<a.getContainerSize();i++)if(!ItemStack.matches(a.getItem(i),b.getItem(i)))return false;
  return true;
 }
 static String key(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
 static boolean valid(SkyLynMod.Actor a,ServerLevel l,Grant g,Knowledge.Scope scope,long now){
  return g.scope().equals(scope)&&now<=g.expires()&&visible(a,l,g.pos()).orElse(null)==g.chest();
 }
 static Optional<StorageAdvisor.Choice> choose(SkyLynMod.Actor a,Grant g,long reserve,long target,boolean deposit){
  var local=a.inventory().stage();var stored=snapshot(g.chest());var options=new ArrayList<StorageAdvisor.Option>();
  var src=reserve<target?stored:local;var dst=reserve<target?local:stored;
  var ls=CraftBackend.plainStock(local);var ss=CraftBackend.plainStock(stored);
  for(int i=0;i<src.getContainerSize();i++){
   var stack=src.getItem(i);var food=FoodExecution.inspect(a,i,stack);if(food.isEmpty())continue;
   var one=stack.copyWithCount(1);
   var trial=new SimpleContainer(dst.getContainerSize());for(int j=0;j<dst.getContainerSize();j++)trial.setItem(j,dst.getItem(j).copy());
   options.add(new StorageAdvisor.Option(key(stack),food.get().nutrition(),ls.getOrDefault(key(stack),0),ss.getOrDefault(key(stack),0),trial.addItem(one).isEmpty()));
  }
  return StorageAdvisor.choose(options,reserve,target,g.withdraw(),deposit&&g.deposit());
 }
 static String transfer(SkyLynMod.Actor a,ServerLevel l,Grant g,Knowledge.Scope scope,long now,StorageAdvisor.Choice choice){
  if(!valid(a,l,g,scope,now))return "STALE_STORAGE";
  boolean take=choice.direction()==StorageAdvisor.Direction.WITHDRAW;
  if(take?!g.withdraw():!g.deposit())return "NOT_AUTHORIZED";
  var localBefore=a.inventory().stage();var chestBefore=snapshot(g.chest());
  var local=a.inventory().stage();var chest=snapshot(g.chest());
  var src=take?chest:local;var dst=take?local:chest;
  ItemStack one=ItemStack.EMPTY;
  for(int i=0;i<src.getContainerSize();i++){var stack=src.getItem(i);if(!stack.isEmpty()&&key(stack).equals(choice.item())&&FoodExecution.inspect(a,i,stack).isPresent()){one=src.removeItem(i,1);break;}}
  if(one.isEmpty()||!dst.addItem(one).isEmpty())return "NO_CAPACITY_OR_STOCK";
  if(!valid(a,l,g,scope,now)||!same(localBefore,a.inventory().stage())||!same(chestBefore,snapshot(g.chest())))return "STALE_STORAGE";
  // Source first: never credit destination before debit. Not crash atomic.
  if(take){write(g.chest(),chest);if(!same(chest,snapshot(g.chest())))return "TRANSFER_UNCONFIRMED";a.inventory().commit(local);}
  else{a.inventory().commit(local);if(!same(local,a.inventory().stage()))return "TRANSFER_UNCONFIRMED";write(g.chest(),chest);}
  return same(local,a.inventory().stage())&&same(chest,snapshot(g.chest()))?"TRANSFER_OBSERVED":"TRANSFER_UNCONFIRMED";
 }
 static void write(ChestBlockEntity chest,SimpleContainer inv){
  for(int i=0;i<inv.getContainerSize();i++)chest.setItem(i,inv.getItem(i).copy());
  chest.setChanged();
 }
}
