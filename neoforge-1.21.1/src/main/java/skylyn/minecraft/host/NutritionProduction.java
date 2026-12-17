package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.*;
import skylyn.minecraft.core.*;
/** Detached bounded planning; host retains layouts and current native rule identities. */
final class NutritionProduction {
 record Layout(int width,int height,List<Integer> positions){}
 record Ready(ProductionAdvisor.Step step,CraftGrid grid,BlockPos station){}
 record Poll(String status,Optional<Ready> ready,Optional<AcquisitionAdvisor.Source> source){}
 private record Answer(EffectProductionAdvisor.Result production,AcquisitionAdvisor.Result acquisition){}
 private static final class Search {
  final UUID task;final long generation;final BlockPos station;Map<String,Integer> stock;int hunger;int examined;
  final Iterator<? extends RecipeHolder<?>> iterator;
  final List<RuleCatalog.Recipe> recipes=new ArrayList<>();
  final Map<String,Layout> layouts=new HashMap<>();
  final Map<String,RecipeHolder<?>> holders=new HashMap<>();
  final Map<String,EffectProductionAdvisor.Resource> foods=new HashMap<>();
  List<AcquisitionAdvisor.Source> sources=List.of();Future<Answer> future;
  Search(UUID task,long generation,BlockPos station,Map<String,Integer> stock,int hunger,ServerLevel l){
   this.task=task;this.generation=generation;this.station=station;this.stock=stock;this.hunger=hunger;
   iterator=l.getRecipeManager().getRecipes().iterator();
  }
 }
 private final ExecutorService worker;
 private final Map<UUID,Search> searches=new HashMap<>();
 private int captureBudget;
 NutritionProduction(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 void beginSample(){captureBudget=96;}
 void cancel(UUID actor){var s=searches.remove(actor);if(s!=null&&s.future!=null)s.future.cancel(true);}
 private static Poll status(String s){return new Poll(s,Optional.empty(),Optional.empty());}
 private static void capture(Search s,SkyLynMod.Actor a,ServerLevel l,RecipeHolder<?> holder){
  var r=holder.value();if(r.getClass()!=ShapedRecipe.class&&r.getClass()!=ShapelessRecipe.class)return;
  int limit=s.station==null?2:3;
  int w=limit,h=limit;
  if(r instanceof ShapedRecipe shaped){w=shaped.getWidth();h=shaped.getHeight();}
  if(w<1||h<1||w>limit||h>limit||r.getIngredients().size()>w*h)return;
  var ingredients=new ArrayList<RuleCatalog.Ingredient>();var positions=new ArrayList<Integer>();
  for(int i=0;i<r.getIngredients().size();i++){
   var ingredient=r.getIngredients().get(i);if(ingredient.isEmpty())continue;
   var keys=new HashSet<String>();
   for(var stack:ingredient.getItems()){
    if(!stack.getComponentsPatch().isEmpty())return;
    keys.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    if(keys.size()>128)return;
   }
   if(keys.isEmpty())return;
   positions.add(r instanceof ShapedRecipe?i:ingredients.size());ingredients.add(new RuleCatalog.Ingredient(keys,1));
  }
  var out=r.getResultItem(l.registryAccess());if(out.isEmpty()||!out.getComponentsPatch().isEmpty()||ingredients.isEmpty())return;
  String id=holder.id().toString(),key=BuiltInRegistries.ITEM.getKey(out.getItem()).toString();
  s.recipes.add(new RuleCatalog.Recipe(id,ingredients,key,out.getCount(),"grid"));
  s.layouts.put(id,new Layout(w,h,List.copyOf(positions)));s.holders.put(id,holder);
  FoodExecution.inspect(a,0,out).ifPresent(food->s.foods.put(key,new EffectProductionAdvisor.Resource(key,food.nutrition(),food.duration())));
 }
 Poll poll(SkyLynMod.Actor a,ServerLevel l,UUID task,long generation,BlockPos station,List<AcquisitionAdvisor.Source> sources,boolean reserve){
  UUID id=a.getUUID();var stock=CraftBackend.plainStock(a.inventory().stage());
  if(station!=null&&!CraftBackend.station(a,l,station)){cancel(id);return status("STATION_UNAVAILABLE");}
  var s=searches.get(id);
  if(s!=null&&(!s.task.equals(task)||s.generation!=generation||!Objects.equals(s.station,station))){cancel(id);s=null;}
  if(s==null){
   if(searches.size()>=4)return status("PRODUCTION_QUEUE_FULL");
   s=new Search(task,generation,station,stock,a.hunger,l);searches.put(id,s);
  }
  if(!s.stock.equals(stock)||!s.sources.equals(sources)){
   if(s.future!=null)s.future.cancel(true);
   s.future=null;s.stock=stock;s.hunger=a.hunger;s.sources=List.copyOf(sources);
  }
  try{
   if(s.future==null){
    int slice=Math.min(24,captureBudget);
    while(slice-->0&&s.iterator.hasNext()){
     if(s.recipes.size()>=2048||s.examined++>=8192){cancel(id);return status("CATALOG_LIMIT");}
     captureBudget--;capture(s,a,l,s.iterator.next());
    }
    if(s.iterator.hasNext())return status("CAPTURING_RULES");
    var rules=new RuleCatalog(UUID.randomUUID().toString(),s.recipes);
    var foods=List.copyOf(s.foods.values());var snapshot=s.stock;int hunger=s.hunger;
    var available=s.sources;
    var effects=new HashMap<String,Integer>();var inv=a.inventory().stage();
    for(int i=0;i<inv.getContainerSize();i++){var stack=inv.getItem(i);FoodExecution.inspect(a,i,stack).ifPresent(food->effects.put(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),food.nutrition()));}
    var known=Map.copyOf(effects);
    s.future=worker.submit(()->{
     if(reserve){
      var result=ReserveProductionAdvisor.find(rules,snapshot,Set.of("grid"),foods,available,known);
      return new Answer(new EffectProductionAdvisor.Result(result.plan(),result.limited(),0),new AcquisitionAdvisor.Result(result.source(),result.limited()));
     }
     var plan=EffectProductionAdvisor.find(rules,snapshot,Set.of("grid"),foods,hunger,16,20,32,128);
     var acquisition=plan.plan().isEmpty()&&!available.isEmpty()?AcquisitionAdvisor.find(rules,snapshot,Set.of("grid"),foods,available,hunger,16,20):new AcquisitionAdvisor.Result(Optional.empty(),false);
     return new Answer(plan,acquisition);
    });
    return status("PLANNING");
   }
   if(!s.future.isDone())return status("PLANNING");
   var answer=s.future.get();s.future=null;var result=answer.production();
   if(result.plan().isEmpty()){
    if(answer.acquisition().next().isPresent()){
     // Captured rule identity is checked before permitting a counterfactual acquisition.
     for(var holder:s.holders.values())if(l.getRecipeManager().byKey(holder.id()).orElse(null)!=holder){cancel(id);return status("RULE_CHANGED");}
     return new Poll(answer.acquisition().limited()?"SOURCE_CANDIDATE_LIMITED":"SOURCE_CANDIDATE",Optional.empty(),answer.acquisition().next());
    }
    cancel(id);return status(result.limited()||answer.acquisition().limited()?"SEARCH_LIMIT":"NO_PLAN_IN_CAPTURED_MODEL");
   }
   var plan=result.plan().get();if(plan.steps().isEmpty()){cancel(id);return status("OBSERVE_STOCK");}
   // Reject if any native rule in the selected path changed during asynchronous planning.
   for(var step:plan.steps()){
    var holder=s.holders.get(step.recipe());
    if(holder==null||l.getRecipeManager().byKey(holder.id()).orElse(null)!=holder){cancel(id);return status("RULE_CHANGED");}
   }
   var step=plan.steps().get(0);var layout=s.layouts.get(step.recipe());
   if(layout==null||layout.positions().size()!=step.consumed().size()){cancel(id);return status("LAYOUT_UNSUPPORTED");}
   var cells=new ArrayList<String>(Collections.nCopies(layout.width()*layout.height(),""));
   for(int i=0;i<layout.positions().size();i++)cells.set(layout.positions().get(i),step.consumed().get(i));
   return new Poll(result.limited()?"CANDIDATE_LIMITED":"CANDIDATE",Optional.of(new Ready(step,new CraftGrid(layout.width(),layout.height(),cells),station)),Optional.empty());
  }catch(InterruptedException ex){Thread.currentThread().interrupt();cancel(id);return status("PLANNER_INTERRUPTED");}
   catch(ExecutionException|RuntimeException ex){cancel(id);return status("PLANNER_ERROR");}
 }
}
