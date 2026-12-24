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
 private record Catalog(RecipeManager manager,long at,RuleCatalog personal,RuleCatalog table,Map<String,Layout> layouts,Map<String,RecipeHolder<?>> holders,List<RuleCatalog.Recipe> heat,RecipeNeedAdvisor.Index advice){}
 private static final class Capture {
   final ServerLevel level;final RecipeManager manager;final Iterator<? extends RecipeHolder<?>> source;
   final List<RuleCatalog.Recipe> recipes=new ArrayList<>(),heat=new ArrayList<>();final Map<String,Integer> fuels;final Map<String,Layout> layouts=new HashMap<>();
   final Map<String,RecipeHolder<?>> holders=new HashMap<>();
   Capture(ServerLevel l){level=l;manager=l.getRecipeManager();source=manager.getRecipes().iterator();fuels=NativeHeat.fuels();}
 }
 private Catalog catalog;private Capture capturing;private int catalogBuilds;
 String catalogStatus(){return "builds:"+catalogBuilds+",ready:"+(catalog!=null)+",capturing:"+(capturing!=null);}
 void warm(ServerLevel l){if(capturing==null&&(catalog==null||catalog.manager()!=l.getRecipeManager()||l.getGameTime()-catalog.at()>1200)){
   if(catalog==null||catalog.manager()!=l.getRecipeManager())advisory.cancelAll();capturing=new Capture(l);
 }}
 private void captureSlice(){
   if(capturing==null)return;var c=capturing;
   if(c.manager!=c.level.getRecipeManager()){capturing=new Capture(c.level);return;}
   for(int i=0;i<64&&c.source.hasNext();i++)capture(c,c.source.next());
   if(c.source.hasNext())return;
   boolean unchanged=catalog!=null&&catalog.manager()==c.manager
      &&catalog.table().recipes().equals(c.recipes)&&catalog.heat().equals(c.heat)&&catalog.layouts().equals(c.layouts)
      &&catalog.holders().size()==c.holders.size()&&c.holders.entrySet().stream().allMatch(e->catalog.holders().get(e.getKey())==e.getValue());
   String revision=unchanged?catalog.advice().revision():UUID.randomUUID().toString();
   if(!unchanged)advisory.cancelAll();
   var personal=c.recipes.stream().filter(r->{var g=c.layouts.get(r.id());return g.width<=2&&g.height<=2;}).toList();
   var small=new RuleCatalog(revision+":personal",personal);var table=new RuleCatalog(revision+":table",c.recipes);
   catalog=new Catalog(c.manager,c.level.getGameTime(),small,table,Map.copyOf(c.layouts),Map.copyOf(c.holders),List.copyOf(c.heat),new RecipeNeedAdvisor.Index(table,small,c.heat));
   capturing=null;catalogBuilds++;
   SkyLynMod.LOG.info("SKYLYN_CATALOG builds={} table={} personal={} unchanged={} revision={}",catalogBuilds,catalog.table.recipes().size(),catalog.personal.recipes().size(),unchanged,revision);
 }
 void invalidateCatalog(){catalog=null;capturing=null;advisory.cancelAll();}
 RecipeNeedAdvisor.Index adviceView(ServerLevel l){
   warm(l);return capturing==null&&catalog!=null&&catalog.manager()==l.getRecipeManager()?catalog.advice():null;
 }
 private final AdviceRuntime advisory=new AdviceRuntime(2,16);
 AdviceRuntime.Metrics adviceMetrics(){return advisory.metrics();}
 Future<AdviceRuntime.Result> advise(AdviceRuntime.Scope scope,RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots,Map<String,Integer> floors,boolean partial){
   var input=Map.copyOf(stock);var evidence=List.copyOf(sources);var goals=List.copyOf(roots);var protectedCounts=Map.copyOf(floors);
   return advisory.submit(scope,TimeUnit.MILLISECONDS.toNanos(250),
     deadline->MinecraftKnowledge.bounded(index,input,evidence,table,furnace,goals,protectedCounts,partial,9600,deadline-TimeUnit.MILLISECONDS.toNanos(10)));
 }
 /** Execute one exact L0 step under the caller's live settlement task and input-floor guard.
  * Native match, identity, layout, output, capacity and actual inventory deltas are rechecked. */
 String craftAdvised(SkyLynMod.Actor a,BlockPos p,String revision,RecipeNeedAdvisor.Step step,java.util.function.BooleanSupplier taskLive,java.util.function.Predicate<Map<String,Integer>> spend){
   if(!taskLive.getAsBoolean()||step.mode()!=RecipeNeedAdvisor.Mode.CRAFT)return "AID_TASK_STALE";
   if(!(a.level() instanceof ServerLevel l)||!accessible(a,l,p)||capturing!=null||catalog==null||catalog.manager()!=l.getRecipeManager()||!catalog.advice().revision().equals(revision))return "AID_RULE_CHANGED";
   var holder=catalog.holders().get(step.reference());var layout=catalog.layouts().get(step.reference());
   if(holder==null||layout==null||l.getRecipeManager().byKey(holder.id()).orElse(null)!=holder)return "AID_RULE_CHANGED";
   if(p==null&&(layout.width()>2||layout.height()>2))return "AID_STATION_REQUIRED";
   var recipe=catalog.table().recipes().stream().filter(x->x.id().equals(step.reference())).findFirst().orElse(null);
   if(recipe==null)return "AID_RULE_CHANGED";
   var chosen=RecipeNeedAdvisor.bindCraft(recipe,step).orElse(null);
   if(chosen==null||chosen.size()!=layout.positions().size())return "AID_LAYOUT_CHANGED";
   var cells=new ArrayList<String>(Collections.nCopies(layout.width()*layout.height(),""));var consumed=new HashMap<String,Integer>();
   for(int i=0;i<chosen.size();i++){cells.set(layout.positions().get(i),chosen.get(i));consumed.merge(chosen.get(i),1,Integer::sum);}
   if(!spend.test(Map.copyOf(consumed)))return "AID_INPUT_RESERVED";
   var grid=new CraftGrid(layout.width(),layout.height(),cells);
   return admittedCraft(a,l,p,grid,step.reference(),step.item(),step.quantity(),
       ()->taskLive.getAsBoolean(),()->capturing==null&&catalog!=null&&catalog.manager()==l.getRecipeManager()&&catalog.advice().revision().equals(revision)&&l.getRecipeManager().byKey(holder.id()).orElse(null)==holder,spend);
 }
 /** Shared native submission gate. Callers retain their real task/intent owners;
  * this adapter must not manufacture a strategic decision to authorize an aid step. */
 private String admittedCraft(SkyLynMod.Actor a,ServerLevel l,BlockPos p,CraftGrid grid,String recipe,String output,int quantity,
       java.util.function.BooleanSupplier taskLive,java.util.function.BooleanSupplier ruleLive,java.util.function.Predicate<Map<String,Integer>> spend){
   var needed=new HashMap<String,Integer>();
   for(String key:grid.cells())if(!key.isEmpty())needed.merge(key,1,Integer::sum);
   var inputs=Map.copyOf(needed);
   java.util.function.BooleanSupplier guard=()->{
     boolean task=taskLive.getAsBoolean();
     boolean actor=a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a;
     boolean site=actor&&accessible(a,l,p);
     var stock=CraftBackend.plainStock(a.inventory().stage());
     var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
     checks.put(AdmissionPolicy.Check.RULE,state(ruleLive.getAsBoolean()));
     checks.put(AdmissionPolicy.Check.AUTHORITY,state(task));
     checks.put(AdmissionPolicy.Check.ACTOR,state(actor));
     checks.put(AdmissionPolicy.Check.TASK,state(task));
     checks.put(AdmissionPolicy.Check.INTENT,state(task));
     checks.put(AdmissionPolicy.Check.AFFECTED_OBJECTS,state(actor));
     checks.put(AdmissionPolicy.Check.OBSERVATION,state(site));
     checks.put(AdmissionPolicy.Check.PRECONDITIONS,state(site&&grid.width()<=(p==null?2:3)&&grid.height()<=(p==null?2:3)));
     checks.put(AdmissionPolicy.Check.RESOURCE,state(task&&inputs.entrySet().stream().allMatch(e->stock.getOrDefault(e.getKey(),0)>=e.getValue())&&spend.test(inputs)));
     return AdmissionPolicy.evaluate(checks).allowed();
   };
   return CraftBackend.craft(a,l,p,grid,recipe,output,quantity,guard);
 }

 private static final class Job {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos station;final ProductionTask task;final int quantity;
   Catalog rules;
   final DecisionRegister decisions=new DecisionRegister();
   final CommitmentLedger ledger=new CommitmentLedger(decisions);
   final IntentRuntime runtime=new IntentRuntime(ledger,decisions);
   Future<Plan> future;Plan plan;int committedSteps; Knowledge.Scope scope; StrategicDecision decision; long intentRevision;
   Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,String goal,int q){
     actor=a;level=l;station=p==null?null:p.immutable();task=new ProductionTask(goal,q);quantity=q;

   }
 }
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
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
   j.decisions.submit(j.decision);
   if(!j.ledger.commit(j.task.id(),j.decision,Set.of(j.decision.object()),Set.of(a.getUUID()),j.scope,now)||!j.ledger.activate(j.task.id(),j.scope,now)){j.ledger.revoke(j.task.id(),"activation failed");return false;}
   jobs.put(a.getUUID(),j);warm(l);statuses.put(a.getUUID(),"WAIT_SHARED_RULES");return true;
 }
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){j.task.cancel();j.ledger.revoke(j.task.id(),"production stopped");if(j.future!=null)j.future.cancel(true);}statuses.put(a.getUUID(),"STOPPED");}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return statuses.getOrDefault(a.getUUID(),"IDLE");}
 private static AdmissionPolicy.State state(boolean b){return b?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED;}
 private boolean live(Job j){
   return jobs.get(j.actor.getUUID())==j&&j.decisions.current(j.decision,j.scope,j.level.getGameTime())&&j.ledger.get(j.task.id()).map(t->t.status()==CommitmentLedger.Status.ACTIVE).orElse(false)&&accessible(j.actor,j.level,j.station);
 }
 private void finish(Job j,String reason,boolean accepted){
   jobs.remove(j.actor.getUUID());if(j.future!=null)j.future.cancel(true);
   if(!accepted)j.ledger.suspend(j.task.id(),true,reason);
   statuses.put(j.actor.getUUID(),reason);
 }
 private boolean acceptObserved(Job j){
   long now=j.level.getGameTime();var stock=new HashMap<String,Long>();
   CraftBackend.plainStock(j.actor.inventory().stage()).forEach((k,v)->stock.put(k,v.longValue()));
   var t=j.ledger.get(j.task.id()).orElseThrow();
   var q=new Knowledge.Query(UUID.randomUUID(),j.scope,"observe actor inventory",now);
   var o=new CommitmentLedger.AcceptanceObservation(t.id(),t.generation(),j.decision.object(),new ConditionSolver.State(stock,Set.of()));
   return j.ledger.accept(t.id(),t.generation(),new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(o),List.of(new Knowledge.Evidence("actor inventory",Knowledge.Kind.OBSERVATION,"plain stock",now)),List.of(),true,now),j.scope,now);
 }
 private String execute(Job j,CraftGrid grid,ProductionAdvisor.Step step){
   long now=j.level.getGameTime();var t=j.ledger.get(j.task.id()).orElseThrow();
   var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),j.actor.getUUID(),++j.intentRevision,j.decision.purpose(),Set.of("craft"),Set.of(step.recipe()),now);
   if(!j.runtime.install(intent,j.scope,now))return "INTENT_REJECTED";
   var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"craft",step.recipe());
   String[] effect={"NOT_SUBMITTED"};
   var receipt=j.runtime.execute(cmd,j.scope,now,new IntentRuntime.Host(){
     public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
       var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
       boolean valid=cmd.equals(request)&&live(j);
       checks.put(AdmissionPolicy.Check.RULE,state(valid&&j.rules.layouts.containsKey(step.recipe())&&j.level.getRecipeManager().byKey(j.rules.holders.get(step.recipe()).id()).orElse(null)==j.rules.holders.get(step.recipe())));
       checks.put(AdmissionPolicy.Check.AUTHORITY,state(valid)); // inherited explicit legacy job delegation, not universal authorization
       checks.put(AdmissionPolicy.Check.ACTOR,state(valid&&j.actor.isAlive()&&j.actor.level()==j.level));
       checks.put(AdmissionPolicy.Check.TASK,state(valid&&j.ledger.get(t.id()).map(x->x.generation()==t.generation()&&x.status()==CommitmentLedger.Status.ACTIVE).orElse(false)));
       checks.put(AdmissionPolicy.Check.INTENT,state(valid&&j.runtime.current(j.actor.getUUID(),j.scope,now).filter(intent::equals).isPresent()));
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
       effect[0]=admittedCraft(j.actor,j.level,j.station,grid,step.recipe(),step.output(),step.count(),
         ()->live(j)&&j.runtime.current(j.actor.getUUID(),j.scope,j.level.getGameTime()).filter(intent::equals).isPresent(),
         ()->j.rules.holders.containsKey(step.recipe())&&j.level.getRecipeManager().byKey(j.rules.holders.get(step.recipe()).id()).orElse(null)==j.rules.holders.get(step.recipe()),used->true);
       return effect[0].equals("COMMITTED");
     }
   });
   return receipt.outcome()==IntentRuntime.Outcome.SUBMITTED?effect[0]:receipt.outcome()+" "+effect[0];
 }
 private void capture(Capture j,RecipeHolder<?> holder){
   var recipe=holder.value();
   if(recipe.getClass()==SmeltingRecipe.class){j.heat.addAll(NativeHeat.rules(j.level,holder,j.fuels));return;}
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
       keys.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());if(keys.size()>128)return;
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
   advisory.expireQueued();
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
       if(capturing!=null||catalog==null||catalog.manager()!=j.level.getRecipeManager()){statuses.put(id,"WAIT_SHARED_RULES");return;}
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
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();advisory.close();invalidateCatalog();}
}
