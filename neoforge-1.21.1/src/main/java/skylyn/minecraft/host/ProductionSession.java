package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.*;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.*;
/** One bounded production job per actor. Rule capture is incremental on the host. */
final class ProductionSession implements AutoCloseable {
 private record Layout(int width,int height,List<Integer> positions){}
 private record Plan(ProductionAdvisor.Answer answer,Map<String,Layout> layouts){}
 private static final class Job {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos station;final ProductionTask task;final int quantity;
   final Iterator<? extends RecipeHolder<?>> source;
   final List<RuleCatalog.Recipe> recipes=new ArrayList<>();final Map<String,Layout> layouts=new HashMap<>();
   Future<Plan> future;Plan plan;
   Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,String goal,int q){
     actor=a;level=l;station=p.immutable();task=new ProductionTask(goal,q);quantity=q;
     source=l.getRecipeManager().getRecipes().iterator();
   }
 }
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
 private final ExecutorService worker;
 ProductionSession(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 private int cursor;
 boolean assign(SkyLynMod.Actor a,BlockPos p,String goal,int count){
   stop(a);if(!(a.level() instanceof ServerLevel l)||!CraftBackend.station(a,l,p))return false;
   jobs.put(a.getUUID(),new Job(a,l,p,goal,count));statuses.put(a.getUUID(),"CAPTURING_RULES");return true;
 }
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){j.task.cancel();if(j.future!=null)j.future.cancel(true);}statuses.put(a.getUUID(),"STOPPED");}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return statuses.getOrDefault(a.getUUID(),"IDLE");}
 private void capture(Job j,RecipeHolder<?> holder){
   var recipe=holder.value();
   if(recipe.getClass()!=ShapedRecipe.class&&recipe.getClass()!=ShapelessRecipe.class)return;
   int width=3,height=3;
   if(recipe instanceof ShapedRecipe shaped){width=shaped.getWidth();height=shaped.getHeight();}
   var ingredients=recipe.getIngredients();if(ingredients.size()>9||width<1||height<1||width>3||height>3)return;
   var inputs=new ArrayList<RuleCatalog.Ingredient>();var positions=new ArrayList<Integer>();
   for(int i=0;i<ingredients.size();i++){
     var ingredient=ingredients.get(i);if(ingredient.isEmpty())continue;
     var keys=new HashSet<String>();
     for(var stack:ingredient.getItems()){
       if(!stack.getComponentsPatch().isEmpty())return;
       keys.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
     }
     if(keys.isEmpty())return;
     inputs.add(new RuleCatalog.Ingredient(keys,1));positions.add(i);
   }
   var output=recipe.getResultItem(j.level.registryAccess());
   if(inputs.isEmpty()||output.isEmpty()||!output.getComponentsPatch().isEmpty())return;
   String id=holder.id().toString();
   j.recipes.add(new RuleCatalog.Recipe(id,inputs,BuiltInRegistries.ITEM.getKey(output.getItem()).toString(),output.getCount(),"table"));
   j.layouts.put(id,new Layout(width,height,List.copyOf(positions)));
 }
 void tick(){
   if(jobs.isEmpty())return;
   var list=List.copyOf(jobs.values());var j=list.get(Math.floorMod(cursor++,list.size()));var id=j.actor.getUUID();
   try{
     if(!CraftBackend.station(j.actor,j.level,j.station)){stop(j.actor);statuses.put(id,"STATION_INVALID");return;}
     var inv=j.actor.inventory().snapshot();
     j.task.initialObservation(inv.count(j.task.goal()));
     if(j.task.state()==ProductionTask.State.COMPLETED){jobs.remove(id);statuses.put(id,"COMPLETED");return;}
     if(j.future==null){
       for(int i=0;i<24&&j.source.hasNext();i++)capture(j,j.source.next());
       if(j.source.hasNext())return;
       var rules=new RuleCatalog(UUID.randomUUID().toString(),j.recipes);
       var layouts=Map.copyOf(j.layouts);var stock=new HashMap<String,Integer>();
       // Count only plain stacks, matching backend restrictions.
       var staged=j.actor.inventory().stage();
       for(int i=0;i<staged.getContainerSize();i++){var s=staged.getItem(i);if(!s.isEmpty()&&s.getComponentsPatch().isEmpty())stock.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),s.getCount(),Integer::sum);}
       String goal=j.task.goal();int quantity=j.quantity;
       j.future=worker.submit(()->new Plan(ProductionAdvisor.find(ProductionScope.relevant(rules,goal),Map.copyOf(stock),Set.of("table"),goal,quantity,4096),layouts));
       statuses.put(id,"PLANNING");return;
     }
     if(j.plan==null){
       if(!j.future.isDone())return;
       j.plan=j.future.get();
       if(!j.task.accept(j.task.revision(),j.plan.answer)){jobs.remove(id);statuses.put(id,j.plan.answer.status().name());return;}
     }
     var step=j.task.next().orElseThrow();var layout=j.plan.layouts.get(step.recipe());
     var cells=new ArrayList<String>(Collections.nCopies(layout.width*layout.height,""));
     for(int i=0;i<layout.positions.size();i++)cells.set(layout.positions.get(i),step.consumed().get(i));
     String result=CraftBackend.craft(j.actor,j.level,j.station,new CraftGrid(layout.width,layout.height,cells),step.recipe(),step.output(),step.count());
     j.task.observe(j.task.revision(),result.equals("COMMITTED"),j.actor.inventory().snapshot().count(j.task.goal()));
     statuses.put(id,j.task.state().name()+" "+result);
     if(j.task.state()!=ProductionTask.State.EXECUTING)jobs.remove(id);
   }catch(InterruptedException e){Thread.currentThread().interrupt();}
    catch(ExecutionException|RuntimeException e){stop(j.actor);statuses.put(id,"ERROR "+e.getClass().getSimpleName());}
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();}
}
