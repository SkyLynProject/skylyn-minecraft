package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.*;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.*;
/** One shared L0 recipe snapshot per server recipe manager; individual jobs retain their own stock/intent. */
final class ProductionSession implements AutoCloseable {
 private record Layout(int width,int height,List<Integer> positions){}
 private record Plan(ProductionAdvisor.Answer answer,Map<String,Layout> layouts){}
 private record Catalog(RecipeManager manager,long at,RuleCatalog personal,RuleCatalog table,Map<String,Layout> layouts,Map<String,RecipeHolder<?>> holders){}
 private static final class Capture {
   final ServerLevel level;final RecipeManager manager;final Iterator<? extends RecipeHolder<?>> source;
   final List<RuleCatalog.Recipe> recipes=new ArrayList<>();final Map<String,Layout> layouts=new HashMap<>();
   final Map<String,RecipeHolder<?>> holders=new HashMap<>();
   Capture(ServerLevel l){level=l;manager=l.getRecipeManager();source=manager.getRecipes().iterator();}
 }
 private Catalog catalog;private Capture capturing;private int catalogBuilds;
 String catalogStatus(){return "builds:"+catalogBuilds+",ready:"+(catalog!=null)+",capturing:"+(capturing!=null);}
 void warm(ServerLevel l){if(capturing==null&&(catalog==null||catalog.manager()!=l.getRecipeManager()||l.getGameTime()-catalog.at()>1200))capturing=new Capture(l);}
 private void captureSlice(){
   if(capturing==null)return;var c=capturing;
   if(c.manager!=c.level.getRecipeManager()){capturing=new Capture(c.level);return;}
   for(int i=0;i<64&&c.source.hasNext();i++)capture(c,c.source.next());
   if(c.source.hasNext())return;
   String revision=UUID.randomUUID().toString();
   var personal=c.recipes.stream().filter(r->{var g=c.layouts.get(r.id());return g.width<=2&&g.height<=2;}).toList();
   catalog=new Catalog(c.manager,c.level.getGameTime(),new RuleCatalog(revision+":personal",personal),new RuleCatalog(revision+":table",c.recipes),Map.copyOf(c.layouts),Map.copyOf(c.holders));
   capturing=null;catalogBuilds++;
   SkyLynMod.LOG.info("SKYLYN_CATALOG builds={} table={} personal={}",catalogBuilds,catalog.table.recipes().size(),catalog.personal.recipes().size());
 }
 void invalidateCatalog(){catalog=null;capturing=null;}

 private static final class Job {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos station;final ProductionTask task;final int quantity;
   Catalog rules;
   Future<Plan> future;Plan plan;int committedSteps; Knowledge.Scope scope; StrategicDecision decision; long intentRevision;
   Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,String goal,int q){
     actor=a;level=l;station=p==null?null:p.immutable();task=new ProductionTask(goal,q);quantity=q;

   }
 }
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
 private final DecisionRegister decisions=new DecisionRegister();
 private final CommitmentLedger ledger=new CommitmentLedger(decisions);
 private final IntentRuntime runtime=new IntentRuntime(ledger,decisions);
 private final ExecutorService worker;
 ProductionSession(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 private final FairWork schedule=new FairWork();
 private static boolean accessible(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
   return a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a&&(p==null||CraftBackend.station(a,l,p));
 }
 boolean assign(SkyLynMod.Actor a,BlockPos p,String goal,int count){
   stop(a);if(!(a.level() instanceof ServerLevel l)||!accessible(a,l,p))return false;
   var j=new Job(a,l,p,goal,count);long now=l.getGameTime();
   j.scope=new Knowledge.Scope("ordinary-crafting",l.dimension().location().toString(),a.getUUID(),0);
   j.decision=new StrategicDecision(UUID.randomUUID(),1,j.scope,"obtain requested inventory stock",a.getUUID()+":inventory",Map.of(goal,count),Set.of(),"craft",Set.of(),Map.of(),Map.of(),0,Map.of(),now+2400,StrategicDecision.Acceptance.CURRENT_STATE);
   decisions.submit(j.decision);
   if(!ledger.commit(j.task.id(),j.decision,Set.of(j.decision.object()),Set.of(a.getUUID()),j.scope,now)||!ledger.activate(j.task.id(),j.scope,now)){ledger.revoke(j.task.id(),"activation failed");return false;}
   jobs.put(a.getUUID(),j);warm(l);statuses.put(a.getUUID(),"WAIT_SHARED_RULES");return true;
 }
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){j.task.cancel();ledger.revoke(j.task.id(),"production stopped");if(j.future!=null)j.future.cancel(true);}statuses.put(a.getUUID(),"STOPPED");}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return statuses.getOrDefault(a.getUUID(),"IDLE");}
 private static AdmissionPolicy.State state(boolean b){return b?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED;}
 private boolean live(Job j){
   return jobs.get(j.actor.getUUID())==j&&decisions.current(j.decision,j.scope,j.level.getGameTime())&&ledger.get(j.task.id()).map(t->t.status()==CommitmentLedger.Status.ACTIVE).orElse(false)&&accessible(j.actor,j.level,j.station);
 }
 private void finish(Job j,String reason,boolean accepted){
   jobs.remove(j.actor.getUUID());if(j.future!=null)j.future.cancel(true);
   if(!accepted)ledger.suspend(j.task.id(),true,reason);
   statuses.put(j.actor.getUUID(),reason);
 }
 private boolean acceptObserved(Job j){
   long now=j.level.getGameTime();var stock=new HashMap<String,Long>();
   CraftBackend.plainStock(j.actor.inventory().stage()).forEach((k,v)->stock.put(k,v.longValue()));
   var t=ledger.get(j.task.id()).orElseThrow();
   var q=new Knowledge.Query(UUID.randomUUID(),j.scope,"observe actor inventory",now);
   var o=new CommitmentLedger.AcceptanceObservation(t.id(),t.generation(),j.decision.object(),new ConditionSolver.State(stock,Set.of()));
   return ledger.accept(t.id(),t.generation(),new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(o),List.of(new Knowledge.Evidence("actor inventory",Knowledge.Kind.OBSERVATION,"plain stock",now)),List.of(),true,now),j.scope,now);
 }
 private String execute(Job j,CraftGrid grid,ProductionAdvisor.Step step){
   long now=j.level.getGameTime();var t=ledger.get(j.task.id()).orElseThrow();
   var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),j.actor.getUUID(),++j.intentRevision,j.decision.purpose(),Set.of("craft"),Set.of(step.recipe()),now);
   if(!runtime.install(intent,j.scope,now))return "INTENT_REJECTED";
   var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"craft",step.recipe());
   String[] effect={"NOT_SUBMITTED"};
   var receipt=runtime.execute(cmd,j.scope,now,new IntentRuntime.Host(){
     public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
       var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
       boolean valid=cmd.equals(request)&&live(j);
       checks.put(AdmissionPolicy.Check.RULE,state(valid&&j.rules.layouts.containsKey(step.recipe())&&j.level.getRecipeManager().byKey(j.rules.holders.get(step.recipe()).id()).orElse(null)==j.rules.holders.get(step.recipe())));
       checks.put(AdmissionPolicy.Check.AUTHORITY,state(valid)); // inherited explicit legacy job delegation, not universal authorization
       checks.put(AdmissionPolicy.Check.ACTOR,state(valid&&j.actor.isAlive()&&j.actor.level()==j.level));
       checks.put(AdmissionPolicy.Check.TASK,state(valid&&ledger.get(t.id()).map(x->x.generation()==t.generation()&&x.status()==CommitmentLedger.Status.ACTIVE).orElse(false)));
       checks.put(AdmissionPolicy.Check.INTENT,state(valid&&runtime.current(j.actor.getUUID(),j.scope,now).filter(intent::equals).isPresent()));
       checks.put(AdmissionPolicy.Check.AFFECTED_OBJECTS,state(valid&&j.decision.object().equals(j.actor.getUUID()+":inventory")));
       checks.put(AdmissionPolicy.Check.OBSERVATION,state(valid&&accessible(j.actor,j.level,j.station)));
       checks.put(AdmissionPolicy.Check.PRECONDITIONS,state(valid&&grid.width()<=(j.station==null?2:3)&&grid.height()<=(j.station==null?2:3)));
       checks.put(AdmissionPolicy.Check.RESOURCE,state(valid));
       // Narrow adapter: own inventory only, ordinary crafting; backend rechecks native match and capacity.
       var stock=CraftBackend.plainStock(j.actor.inventory().stage());var needed=new HashMap<String,Integer>();
       for(var key:grid.cells())if(!key.isEmpty())needed.merge(key,1,Integer::sum);
       if(!needed.entrySet().stream().allMatch(e->stock.getOrDefault(e.getKey(),0)>=e.getValue()))checks.put(AdmissionPolicy.Check.RESOURCE,AdmissionPolicy.State.DENIED);
       return checks;
     }
     public boolean submit(IntentRuntime.Command request){
       if(!cmd.equals(request)||!live(j))return false;
       effect[0]=CraftBackend.craft(j.actor,j.level,j.station,grid,step.recipe(),step.output(),step.count());
       return effect[0].equals("COMMITTED");
     }
   });
   return receipt.outcome()==IntentRuntime.Outcome.SUBMITTED?effect[0]:receipt.outcome()+" "+effect[0];
 }
 private void capture(Capture j,RecipeHolder<?> holder){
   var recipe=holder.value();
   if(recipe.getClass()!=ShapedRecipe.class&&recipe.getClass()!=ShapelessRecipe.class)return;
   int width=3,height=width;
   if(recipe instanceof ShapedRecipe shaped){width=shaped.getWidth();height=shaped.getHeight();}
   var ingredients=recipe.getIngredients();if(recipe instanceof ShapelessRecipe&&ingredients.size()<=4){width=2;height=2;}int limit=3;if(ingredients.size()>limit*limit||width<1||height<1||width>limit||height>limit)return;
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
   j.layouts.put(id,new Layout(width,height,List.copyOf(positions)));j.holders.put(id,holder);
 }
 void tick(){
   try{captureSlice();}catch(RuntimeException ex){invalidateCatalog();SkyLynMod.LOG.warn("SKYLYN_CATALOG capture failed",ex);}
   if(jobs.isEmpty())return;
   // Bound expensive planning submissions/commits, independent of how many actors are waiting.
   for(var j:schedule.slice(List.copyOf(jobs.values()),4))advance(j);
 }
 private void advance(Job j){
   var id=j.actor.getUUID();
   try{
     if(!live(j)){stop(j.actor);statuses.put(id,"STATION_INVALID");return;}
     j.task.initialObservation(CraftBackend.plainStock(j.actor.inventory().stage()).getOrDefault(j.task.goal(),0));
     if(j.task.state()==ProductionTask.State.COMPLETED){boolean ok=acceptObserved(j);finish(j,ok?"COMPLETED":"ACCEPTANCE_UNCONFIRMED",ok);return;}
     if(j.future==null){
       warm(j.level);
       if(catalog==null||catalog.manager()!=j.level.getRecipeManager()){statuses.put(id,"WAIT_SHARED_RULES");return;}
       j.rules=catalog;var rules=j.station==null?catalog.personal:catalog.table;
       var layouts=catalog.layouts;var stock=CraftBackend.plainStock(j.actor.inventory().stage());
       String goal=j.task.goal();int quantity=j.quantity;
       try{j.future=worker.submit(()->new Plan(ProductionAdvisor.find(ProductionScope.relevant(rules,goal),stock,Set.of("table"),goal,quantity,4096),layouts));}
       catch(RejectedExecutionException busy){statuses.put(id,"PLANNER_BUSY");return;}
       statuses.put(id,"PLANNING");return;
     }
     if(j.plan==null){
       if(!j.future.isDone())return;
       j.plan=j.future.get();
       if(!j.task.accept(j.task.revision(),j.plan.answer)){finish(j,j.plan.answer.status().name(),false);return;}
     }
     var step=j.task.next().orElseThrow();var layout=j.plan.layouts.get(step.recipe());
     var holder=j.rules.holders.get(step.recipe());
     if(holder==null||j.level.getRecipeManager().byKey(holder.id()).orElse(null)!=holder){invalidateCatalog();finish(j,"RULE_CHANGED",false);return;}
     var cells=new ArrayList<String>(Collections.nCopies(layout.width*layout.height,""));
     for(int i=0;i<layout.positions.size();i++)cells.set(layout.positions.get(i),step.consumed().get(i));
     String result=execute(j,new CraftGrid(layout.width,layout.height,cells),step);
     j.task.replanAfterObservedStep(j.task.revision(),result.equals("COMMITTED"),CraftBackend.plainStock(j.actor.inventory().stage()).getOrDefault(j.task.goal(),0));
     if(result.equals("COMMITTED")){
       j.committedSteps++;
       j.actor.present(ActionPresentation.CRAFT,j.actor.inventory().presentationStack(step.output()),j.station,14,true);
     }
     if(j.task.state()==ProductionTask.State.PLANNING&&j.committedSteps<64){j.future=null;j.plan=null;statuses.put(id,"REPLANNING");return;}
     if(j.task.state()==ProductionTask.State.PLANNING){finish(j,"STEP_BUDGET_EXHAUSTED",false);return;}
     statuses.put(id,j.task.state().name()+" "+result);
     if(j.task.state()==ProductionTask.State.COMPLETED){boolean ok=acceptObserved(j);finish(j,ok?"COMPLETED":"ACCEPTANCE_UNCONFIRMED",ok);}else if(j.task.state()!=ProductionTask.State.EXECUTING)finish(j,j.task.state().name()+" "+result,false);
   }catch(InterruptedException e){Thread.currentThread().interrupt();}
    catch(ExecutionException|RuntimeException e){stop(j.actor);statuses.put(id,"ERROR "+e.getClass().getSimpleName());}
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();invalidateCatalog();}
}
