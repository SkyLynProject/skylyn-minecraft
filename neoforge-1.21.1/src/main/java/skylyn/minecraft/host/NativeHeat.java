package skylyn.minecraft.host;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import skylyn.minecraft.core.*;

/** Ordinary one-input native furnace rules. Only plain stacks and remainder-free trial fuel families. */
final class NativeHeat {
 private static String item(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
 private static ItemStack stack(String name){var id=ResourceLocation.tryParse(name);return id==null||!BuiltInRegistries.ITEM.containsKey(id)?ItemStack.EMPTY:new ItemStack(BuiltInRegistries.ITEM.get(id));}
 private static boolean fuelFamily(ItemStack s){
  return !s.isEmpty()&&BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("minecraft")&&(s.is(ItemTags.LOGS)||s.is(ItemTags.PLANKS)||s.is(Items.COAL)||s.is(Items.CHARCOAL)||s.is(Items.STICK));
 }
 static Map<String,Integer> fuels(){
  var result=new TreeMap<String,Integer>();
  for(var i:BuiltInRegistries.ITEM){var s=new ItemStack(i);if(!fuelFamily(s))continue;int t=s.getBurnTime(RecipeType.SMELTING);if(t>0)result.put(item(s),t);}
  return Map.copyOf(result);
 }
 static List<RuleCatalog.Recipe> rules(ServerLevel level,RecipeHolder<?> holder,Map<String,Integer> fuels){
  if(holder.value().getClass()!=SmeltingRecipe.class)return List.of();
  var r=(SmeltingRecipe)holder.value();var out=r.getResultItem(level.registryAccess());
  int ticks=r.getCookingTime();
  if(ticks<1||ticks>2000||out.isEmpty()||out.getCount()!=1||!out.getComponentsPatch().isEmpty()||r.getIngredients().size()!=1)return List.of();
  var inputs=new TreeSet<String>();
  for(var s:r.getIngredients().get(0).getItems()){
   if(s.isEmpty()||!s.getComponentsPatch().isEmpty())return List.of();inputs.add(item(s));if(inputs.size()>128)return List.of();
  }
  if(inputs.isEmpty())return List.of();
  var list=new ArrayList<RuleCatalog.Recipe>();
  for(int n=1;n<=8&&n*ticks<=2000;n++){
   final int need=n*ticks;var fuel=new TreeSet<String>();fuels.forEach((key,t)->{if(t>=need)fuel.add(key);});
   if(fuel.isEmpty())break;
   list.add(new RuleCatalog.Recipe(holder.id()+"#"+n,List.of(new RuleCatalog.Ingredient(inputs,n),new RuleCatalog.Ingredient(fuel,1)),item(out),n,"furnace"));
  }
  return list;
 }
 /** Exact rule selected by native manager, not just an output-name guess. */
 static Optional<HeatWork.Spec> verify(ServerLevel level,String reference,String input,String fuel,String output,int count){
  int mark=reference.lastIndexOf('#');if(mark<1||!reference.substring(mark+1).equals(Integer.toString(count)))return Optional.empty();
  var in=stack(input);var fs=stack(fuel);
  if(in.isEmpty()||!fuelFamily(fs)||count<1||count>8)return Optional.empty();
  var found=level.getRecipeManager().getRecipeFor(RecipeType.SMELTING,new SingleRecipeInput(in),level).orElse(null);
  if(found==null||found.value().getClass()!=SmeltingRecipe.class||!found.id().toString().equals(reference.substring(0,mark)))return Optional.empty();
  var recipe=found.value();var made=recipe.assemble(new SingleRecipeInput(in),level.registryAccess());int ticks=recipe.getCookingTime();
  if(made.isEmpty()||made.getCount()!=1||!made.getComponentsPatch().isEmpty()||!item(made).equals(output)||ticks<1||(long)ticks*count>2000||fs.getBurnTime(RecipeType.SMELTING)<ticks*count)return Optional.empty();
  return Optional.of(new HeatWork.Spec(reference,input,fuel,output,count,ticks));
 }
 private static boolean take(net.minecraft.world.SimpleContainer inv,String key,int count){
  for(int i=0;i<inv.getContainerSize()&&count>0;i++){
   var s=inv.getItem(i);if(s.isEmpty()||!s.getComponentsPatch().isEmpty()||!item(s).equals(key))continue;
   int n=Math.min(s.getCount(),count);s.shrink(n);count-=n;
  }return count==0;
 }
 private static boolean matches(ItemStack s,String key,int max){return s.isEmpty()||s.getComponentsPatch().isEmpty()&&item(s).equals(key)&&s.getCount()<=max;}
 /** Caller must first obtain native access. No mutation, inventory credit or recipe inference. */
 static boolean slotsEmpty(FurnaceBlockEntity exact){return exact!=null&&exact.getItem(0).isEmpty()&&exact.getItem(1).isEmpty()&&exact.getItem(2).isEmpty();}
 /** Native furnace slots are the asynchronous state, not a simulated completion timer. */
 static String load(SkyLynMod.Actor a,BlockPos p,FurnaceBlockEntity exact,HeatWork work){
  var spec=work.spec();
  if(!work.actor().equals(a.getUUID())||!(a.level() instanceof ServerLevel l)||FurnaceBackend.access(a,p)!=exact||exact==null||!verify(l,spec.recipe(),spec.input(),spec.fuel(),spec.output(),spec.quantity()).filter(spec::equals).isPresent())return "RULE_OR_FURNACE_CHANGED";
  if(!slotsEmpty(exact))return "FURNACE_OCCUPIED";
  var initial=a.inventory().stage();var staged=a.inventory().stage();
  if(!take(staged,spec.input(),spec.quantity())||!take(staged,spec.fuel(),1))return "MISSING_HEAT_INPUT";
  var in=stack(spec.input());in.setCount(spec.quantity());var fuel=stack(spec.fuel());
  if(!exact.canPlaceItem(0,in)||!exact.canPlaceItem(1,fuel)||FurnaceBackend.access(a,p)!=exact
     ||!StorageExecution.same(initial,a.inventory().stage())||!slotsEmpty(exact))return "HEAT_ADMISSION_CHANGED";
  var trace=TechChainTrace.capture(a);var beforeSlots=TechChainTrace.enabled()?TechChainTrace.furnace(exact):null;
  // No retry after uncertain partial change. Native furnace alone owns fuel burn and output creation.
  try{
   a.inventory().commit(staged);
   if(!StorageExecution.same(staged,a.inventory().stage()))return "HEAT_LOAD_UNKNOWN";
   exact.setItem(0,in);exact.setItem(1,fuel);exact.setChanged();
   if(exact.getItem(0).getCount()!=spec.quantity()||exact.getItem(1).getCount()!=1||!ItemStack.matches(exact.getItem(0),in)||!ItemStack.matches(exact.getItem(1),fuel)||!exact.getItem(2).isEmpty())return "HEAT_LOAD_UNKNOWN";
   if(TechChainTrace.enabled())TechChainTrace.emit(a,"HEAT_LOAD",trace,"batch",work.id().toString(),"site",TechChainTrace.site(p),"recipe",spec.recipe(),
       "input",spec.input(),"fuel",spec.fuel(),"output",spec.output(),"quantity",spec.quantity(),"cook_ticks",spec.cookTicks(),
       "slots_before",beforeSlots,"slots_after",TechChainTrace.furnace(exact));
   return "HEAT_LOADED";
  }catch(RuntimeException e){return "HEAT_LOAD_UNKNOWN";}
 }
 static String inspectCollect(SkyLynMod.Actor a,BlockPos p,FurnaceBlockEntity exact,HeatWork work,long now){
  if(!work.actor().equals(a.getUUID())||!work.due(now))return "HEAT_NOT_READY";
  if(FurnaceBackend.access(a,p)!=exact||exact==null)return "HEAT_FACILITY_CHANGED";
  var spec=work.spec();var in=exact.getItem(0).copy();var out=exact.getItem(2).copy();var fuel=exact.getItem(1).copy();
  boolean valid=matches(in,spec.input(),spec.quantity())&&matches(out,spec.output(),spec.quantity())&&matches(fuel,spec.fuel(),1);
  var state=work.inspect(a.getUUID(),valid,in.getCount(),out.getCount(),fuel.getCount(),now);
  if(state==HeatWork.State.UNKNOWN)return "HEAT_CONTENTS_UNKNOWN";
  if(state!=HeatWork.State.READY)return "HEAT_NOT_READY";
  var initial=a.inventory().stage();var staged=a.inventory().stage();var before=CraftBackend.plainStock(staged);
  if(!staged.addItem(out.copy()).isEmpty()||!fuel.isEmpty()&&!staged.addItem(fuel.copy()).isEmpty())return "HEAT_INVENTORY_FULL";
  if(FurnaceBackend.access(a,p)!=exact||!StorageExecution.same(initial,a.inventory().stage())
     ||!ItemStack.matches(in,exact.getItem(0))||!ItemStack.matches(out,exact.getItem(2))||!ItemStack.matches(fuel,exact.getItem(1)))return "HEAT_TRANSFER_UNKNOWN";
  var trace=TechChainTrace.capture(a);var beforeSlots=TechChainTrace.enabled()?TechChainTrace.furnace(exact):null;
  try{
   var removed=exact.removeItem(2,out.getCount());var refunded=fuel.isEmpty()?ItemStack.EMPTY:exact.removeItem(1,fuel.getCount());exact.setChanged();
   if(!ItemStack.matches(removed,out)||!ItemStack.matches(refunded,fuel)||!exact.getItem(0).isEmpty()||!exact.getItem(1).isEmpty()||!exact.getItem(2).isEmpty())return "HEAT_TRANSFER_UNKNOWN";
   a.inventory().commit(staged);
   var after=CraftBackend.plainStock(a.inventory().stage());
   int gain=after.getOrDefault(spec.output(),0)-before.getOrDefault(spec.output(),0);
   if(!fuel.isEmpty()&&item(fuel).equals(spec.output()))gain-=fuel.getCount();
   if(!StorageExecution.same(staged,a.inventory().stage())||!work.collect(a.getUUID(),gain,removed.getCount()))return "HEAT_TRANSFER_UNKNOWN";
   if(TechChainTrace.enabled())TechChainTrace.emit(a,"HEAT_TAKE",trace,"batch",work.id().toString(),"site",TechChainTrace.site(p),
       "output",spec.output(),"quantity",removed.getCount(),"refund",fuel.getCount(),"slots_before",beforeSlots,"slots_after",TechChainTrace.furnace(exact));
   return "HEAT_COLLECTED";
  }catch(RuntimeException ex){return "HEAT_TRANSFER_UNKNOWN";}
 }
}
