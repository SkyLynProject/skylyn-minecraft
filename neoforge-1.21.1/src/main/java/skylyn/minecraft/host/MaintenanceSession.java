package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.*;
/** Explicit session-local nutrition delegation; no world modification authority. */
final class MaintenanceSession {
 private record Grant(SkyLynMod.Actor actor,Knowledge.Scope scope,long expires,List<NeedScheduler.Objective> objectives){}
 private final Map<UUID,Grant> grants=new LinkedHashMap<>();
 private final DecisionRegister decisions=new DecisionRegister();
 private final CommitmentLedger ledger=new CommitmentLedger(decisions);
 private final NeedScheduler scheduler=new NeedScheduler(decisions,ledger);
 private final IntentRuntime runtime=new IntentRuntime(ledger,decisions);
 private record Pending(UUID task,long generation,FoodExecution.Candidate candidate,long ready){}
 private final Map<UUID,Pending> pending=new HashMap<>();
 private final java.util.function.Predicate<SkyLynMod.Actor> busy,otherBusy;
 private final MoveSession movement;
 private record Escape(UUID task,long generation,Object handle,long expires,boolean projectile){}
 private final Map<UUID,Escape> escapes=new HashMap<>();
 private record Defense(UUID task,int attempts,float lastHealth,float damage,long retryAt){}
 private final Map<UUID,Defense> defenses=new HashMap<>();
 boolean reserved(SkyLynMod.Actor a){return grants.containsKey(a.getUUID());}
 String taskStatus(SkyLynMod.Actor a){
  var g=grants.get(a.getUUID());if(g==null)return "no live grant";
  var tasks=ledger.snapshot().stream().filter(t->t.decision().scope().equals(g.scope())).toList();
  return tasks.stream().skip(Math.max(0,tasks.size()-6)).map(t->t.decision().purpose()+":"+t.id()+":"+t.status()+":gen="+t.generation()+":progress="+t.progress()).collect(java.util.stream.Collectors.joining(" | "));
 }
 private void observedStep(Grant g,CommitmentLedger.Task t,long now,String kind){
  ledger.recordEffect(t.id(),t.generation(),g.actor().getUUID(),UUID.randomUUID(),Map.of(kind,1L),g.scope(),now);
 }

 private void stopEscape(SkyLynMod.Actor a){var e=escapes.remove(a.getUUID());if(e!=null)movement.stopOwned(a,e.handle());}
 private boolean authorized(Grant g,ServerLevel l,long now){
  var a=g.actor();return grants.get(a.getUUID())==g&&a.autonomous&&a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a&&g.scope().world().equals(l.dimension().location().toString())&&now<=g.expires();
 }
 // Called before the movement backend advances, including between 20-tick observations.
 void beforeMovement(){
  for(var g:List.copyOf(grants.values())){
   var a=g.actor();
   if(!(a.level() instanceof ServerLevel l)||!authorized(g,l,l.getGameTime())){revoke(a);continue;}
   var e=escapes.get(a.getUUID());if(e==null)continue;
   long now=l.getGameTime();
   if(now>e.expires()||otherBusy.test(a)||!ledger.get(e.task()).map(t->t.status()==CommitmentLedger.Status.ACTIVE&&t.generation()==e.generation()&&decisions.current(t.decision(),g.scope(),now)).orElse(false))stopEscape(a);
   else if(!movement.owns(a,e.handle()))escapes.remove(a.getUUID());
  }
 }

 private final NutritionProduction production;
 private final Map<UUID,net.minecraft.core.BlockPos> stations=new HashMap<>();
 private final Map<String,CropSource.Grant> crops=new LinkedHashMap<>();
 private int plotScanBudget;
 private final Map<UUID,PlotDiscovery.Grant> plots=new HashMap<>();
 private final Map<UUID,Set<String>> attemptedPlotCells=new HashMap<>();
 boolean plot(SkyLynMod.Actor a,net.minecraft.core.BlockPos min,net.minecraft.core.BlockPos max,String expected,String seed){
  var g=grants.get(a.getUUID());
  if(g==null||!(a.level() instanceof ServerLevel l)||!authorized(g,l,l.getGameTime())||plots.containsKey(a.getUUID()))return false;
  PlotAdvisor.Region region;
  try{region=new PlotAdvisor.Region(PlotDiscovery.cell(min),PlotDiscovery.cell(max));}catch(IllegalArgumentException ex){return false;}
  var e=net.minecraft.resources.ResourceLocation.tryParse(expected);var k=net.minecraft.resources.ResourceLocation.tryParse(seed);
  if(e==null||k==null||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(e)||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(k)||e.toString().equals("minecraft:air"))return false;
  if(plots.values().stream().anyMatch(x->x.scope().world().equals(g.scope().world())&&x.region().overlaps(region)))return false;
  if(crops.values().stream().anyMatch(x->x.scope().world().equals(g.scope().world())&&region.contains(PlotDiscovery.cell(x.pos()))))return false;
  plots.put(a.getUUID(),new PlotDiscovery.Grant(g.scope(),region,e.toString(),k.toString(),g.expires()));attemptedPlotCells.put(a.getUUID(),new HashSet<>());return true;
 }
 void revokePlot(SkyLynMod.Actor a){
  var plot=plots.remove(a.getUUID());attemptedPlotCells.remove(a.getUUID());
  if(plot!=null)crops.values().removeIf(x->x.scope().equals(plot.scope())&&plot.region().contains(PlotDiscovery.cell(x.pos())));
  production.cancel(a.getUUID());
 }
 private void discoverPlot(Grant g,ServerLevel l,long now){
  var a=g.actor();var plot=plots.get(a.getUUID());if(plot==null||!plot.scope().equals(g.scope()))return;
  var attempted=attemptedPlotCells.get(a.getUUID());if(attempted==null||attempted.size()>=64||plotScanBudget<=0)return;
  plotScanBudget--;
  for(var p:PlotDiscovery.discover(a,l,plot,now,16)){
   String key=cropKey(g.scope().world(),p);
   if(attempted.contains(key)||crops.containsKey(key))continue;
   if(cropSource(a,p,plot.expected(),plot.seed()))attempted.add(key);
   if(attempted.size()>=64)break;
  }
 }
 private static String cropKey(String world,net.minecraft.core.BlockPos p){return world+":"+p.asLong();}
 boolean cropSource(SkyLynMod.Actor a,net.minecraft.core.BlockPos p,String expected){return cropSource(a,p,expected,null);}
 boolean cropSource(SkyLynMod.Actor a,net.minecraft.core.BlockPos p,String expected,String seed){
  var g=grants.get(a.getUUID());
  if(g==null||!a.autonomous||!(a.level() instanceof ServerLevel l)||l.getGameTime()>g.expires()||!CropSource.visibleMature(a,l,p))return false;
  var itemId=net.minecraft.resources.ResourceLocation.tryParse(expected);
  if(itemId==null||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(itemId)||itemId.toString().equals("minecraft:air"))return false;
  if(seed!=null){
   var seedId=net.minecraft.resources.ResourceLocation.tryParse(seed);
   if(seedId==null||!CropSource.renewalSupported(l.getBlockState(p),seedId.toString()))return false;
   seed=seedId.toString();
  }
  String key=cropKey(g.scope().world(),p);
  if(attemptedPlotCells.getOrDefault(a.getUUID(),Set.of()).contains(key)||crops.containsKey(key)||crops.size()>=64||crops.values().stream().filter(x->x.scope().equals(g.scope())).count()>=16)return false;
  crops.put(key,new CropSource.Grant(UUID.randomUUID(),g.scope(),p.immutable(),l.getBlockState(p),l.getBlockState(p.below()),itemId.toString(),g.expires(),seed));
  production.cancel(a.getUUID());return true;
 }
 void withdrawCrop(ServerLevel l,net.minecraft.core.BlockPos p){
  var removed=crops.remove(cropKey(l.dimension().location().toString(),p));
  if(removed!=null)production.cancel(removed.scope().observer());
  for(var plot:plots.values())if(plot.scope().world().equals(l.dimension().location().toString())&&plot.region().contains(PlotDiscovery.cell(p))){
   var attempted=attemptedPlotCells.get(plot.scope().observer());
   if(attempted!=null){if(attempted.size()>=64){var owner=grants.get(plot.scope().observer());if(owner!=null)revokePlot(owner.actor());break;}attempted.add(cropKey(plot.scope().world(),p));}
  }
 }
 private List<AcquisitionAdvisor.Source> cropCandidates(Grant g,ServerLevel l,long now){
  var list=new ArrayList<AcquisitionAdvisor.Source>();
  for(var entry:crops.entrySet()){
   var source=entry.getValue();
   if(!CropSource.valid(g.actor(),l,source,g.scope(),now))continue;
   var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(source.expected()));
   var food=FoodExecution.inspect(g.actor(),0,new net.minecraft.world.item.ItemStack(item))
    .map(f->new EffectProductionAdvisor.Resource(source.expected(),f.nutrition(),f.duration()));
   list.add(new AcquisitionAdvisor.Source(entry.getKey(),source.expected(),food));
  }
  return List.copyOf(list);
 }

 private final Map<UUID,StorageExecution.Grant> storage=new HashMap<>();
 boolean storage(SkyLynMod.Actor a,net.minecraft.core.BlockPos p,boolean withdraw,boolean deposit){
  var g=grants.get(a.getUUID());
  if(g==null||!(a.level() instanceof ServerLevel l)||!authorized(g,l,l.getGameTime())||(!withdraw&&!deposit))return false;
  var chest=StorageExecution.visible(a,l,p);if(chest.isEmpty())return false;
  if(storage.values().stream().anyMatch(x->!x.scope().observer().equals(a.getUUID())&&x.scope().world().equals(g.scope().world())&&x.pos().equals(p)))return false;
  revokeStorage(a);storage.put(a.getUUID(),new StorageExecution.Grant(g.scope(),p.immutable(),chest.get(),withdraw,deposit,g.expires()));return true;
 }
 void revokeStorage(SkyLynMod.Actor a){
  storage.remove(a.getUUID());
  var g=grants.get(a.getUUID());if(g==null)return;
  for(var t:ledger.snapshot())if(t.decision().scope().equals(g.scope())&&t.decision().desiredConditions().contains("surplus-stored"))ledger.revoke(t.id(),"storage authorization withdrawn");
 }
 private final CooperationLedger aidAgreements=new CooperationLedger();
 private final Map<UUID,AidCommitment> aidAttempts=new HashMap<>();
 // Operator explicitly authorizes both endpoints for a single immediate transfer.
 String aidTransfer(SkyLynMod.Actor donor,SkyLynMod.Actor recipient,String item){
  var d=grants.get(donor.getUUID());var r=grants.get(recipient.getUUID());
  if(d==null||r==null||donor==recipient||!(donor.level() instanceof ServerLevel l))return "NOT_AUTHORIZED";
  long now=l.getGameTime();
  if(!aidEligible(d,r,l,now))return "NOT_AVAILABLE";
  var from=donor.inventory().stage();var to=recipient.inventory().stage();
  var beforeFrom=donor.inventory().stage();var beforeTo=recipient.inventory().stage();
  int nutrition=0;net.minecraft.world.item.ItemStack one=net.minecraft.world.item.ItemStack.EMPTY;
  for(int i=0;i<from.getContainerSize();i++){
   var stack=from.getItem(i);var food=FoodExecution.inspect(donor,i,stack);
   if(food.isPresent()&&net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item)){
    nutrition=food.get().nutrition();one=from.removeItem(i,1);break;
   }
  }
  if(one.isEmpty()||reserve(donor)-nutrition<RESERVE_TARGET||reserve(recipient)>=RESERVE_TARGET||!to.addItem(one).isEmpty())return "NO_FEASIBLE_AID";
  // Bound session history; fail closed rather than discard replay protection.
  if(aidAttempts.size()>=256)return "AID_HISTORY_FULL";
  UUID id=UUID.randomUUID();
  var terms=new CooperationLedger.Terms(id,donor.getUUID(),recipient.getUUID(),CooperationLedger.Kind.OFFER,d.scope().world(),"operator-authorized nutrition aid",Map.of(item,1L),Set.of("inventory:"+donor.getUUID(),"inventory:"+recipient.getUUID()),now);
  if(!aidAgreements.propose(donor.getUUID(),terms,now)||!aidAgreements.respond(recipient.getUUID(),id,1,true,now))return "AGREEMENT_REJECTED";
  var attempt=new AidCommitment();aidAttempts.put(id,attempt);
  if(!attempt.submit(aidAgreements.current(id,2,d.scope().world(),now),aidEligible(d,r,l,now)&&StorageExecution.same(beforeFrom,donor.inventory().stage())&&StorageExecution.same(beforeTo,recipient.inventory().stage())))return "STALE_AID";
  try{
   donor.inventory().commit(from);
   if(!StorageExecution.same(from,donor.inventory().stage())){attempt.finish(false,false);revoke(donor);revoke(recipient);return "AID_UNCONFIRMED "+id;}
   recipient.inventory().commit(to);
   boolean observed=StorageExecution.same(from,donor.inventory().stage())&&StorageExecution.same(to,recipient.inventory().stage());
   attempt.finish(observed,false);if(!observed){revoke(donor);revoke(recipient);}
   production.cancel(donor.getUUID());production.cancel(recipient.getUUID());
   return attempt.state()+" "+id;
  }catch(RuntimeException ex){attempt.finish(false,false);revoke(donor);revoke(recipient);return "AID_UNCONFIRMED "+id;}
  finally{aidAgreements.withdraw(donor.getUUID(),id,2);}
 }
 private boolean aidEligible(Grant d,Grant r,ServerLevel l,long now){
  var a=d.actor();var b=r.actor();
  return authorized(d,l,now)&&authorized(r,l,now)&&aidDisclosure.contains(a.getUUID())&&aidDisclosure.contains(b.getUUID())
   &&a.distanceToSqr(b)<=9&&a.hasLineOfSight(b)&&b.hasLineOfSight(a)
   &&!busy.test(a)&&!busy.test(b)&&!pending.containsKey(a.getUUID())&&!pending.containsKey(b.getUUID())
   &&ledger.snapshot().stream().noneMatch(t->t.status()==CommitmentLedger.Status.ACTIVE&&(t.decision().scope().equals(d.scope())||t.decision().scope().equals(r.scope())))
   &&SafetyExecution.observe(a,l,movement).clear()&&SafetyExecution.observe(b,l,movement).clear();
 }
 private final Set<UUID> aidDisclosure=new HashSet<>();
 boolean aidDisclosure(SkyLynMod.Actor a,boolean enabled){
  var g=grants.get(a.getUUID());
  if(!enabled){aidDisclosure.remove(a.getUUID());return true;}
  if(g==null||!(a.level() instanceof ServerLevel l)||!authorized(g,l,l.getGameTime()))return false;
  aidDisclosure.add(a.getUUID());return true;
 }
 String aidAdvice(SkyLynMod.Actor recipient){
  var g=grants.get(recipient.getUUID());
  if(g==null||!aidDisclosure.contains(recipient.getUUID())||!(recipient.level() instanceof ServerLevel l)||!authorized(g,l,l.getGameTime()))return "NO_DISCLOSURE_AUTHORITY";
  var donors=new ArrayList<AidAdvisor.Participant>();var supplies=new ArrayList<AidAdvisor.Supply>();
  var target=new AidAdvisor.Participant(recipient.getUUID(),reserve(recipient),RESERVE_TARGET,RESERVE_TARGET,true);
  for(var d:grants.values()){
   var a=d.actor();
   if(a==recipient||!aidDisclosure.contains(a.getUUID())||!authorized(d,l,l.getGameTime())||a.distanceToSqr(recipient)>9||!recipient.hasLineOfSight(a)||!a.hasLineOfSight(recipient))continue;
   donors.add(new AidAdvisor.Participant(a.getUUID(),reserve(a),RESERVE_TARGET,RESERVE_TARGET,true));
   var inv=a.inventory().stage();
   for(int i=0;i<inv.getContainerSize();i++){
    var stack=inv.getItem(i);var food=FoodExecution.inspect(a,i,stack);if(food.isEmpty())continue;
    var trial=recipient.inventory().stage();
    supplies.add(new AidAdvisor.Supply(a.getUUID(),net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),food.get().nutrition(),trial.addItem(stack.copyWithCount(1)).isEmpty()));
   }
  }
  var advice=AidAdvisor.rank(target,donors,supplies,4);
  return advice.isEmpty()?"NO_OBSERVED_AID_CANDIDATE":advice.toString();
 }
 private static final long RESERVE_TARGET=ReserveAdvisor.target(1200,200,4);
 private long reserve(SkyLynMod.Actor a){
  var inv=a.inventory().stage();var effects=new HashMap<String,Integer>();
  for(int i=0;i<inv.getContainerSize();i++){
   var stack=inv.getItem(i);
   FoodExecution.inspect(a,i,stack).ifPresent(food->effects.put(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),food.nutrition()));
  }
  return ReserveAdvisor.units(CraftBackend.plainStock(inv),effects);
 }
 private boolean needsProduction(SkyLynMod.Actor a,CommitmentLedger.Task t){
  return t.decision().desiredConditions().contains("reserve-ready")?reserve(a)<RESERVE_TARGET:a.hunger<16;
 }
 private record Budget(UUID task,int steps,long retryAt){}
 private final Map<UUID,Budget> budgets=new HashMap<>();
 MaintenanceSession(java.util.function.Predicate<SkyLynMod.Actor> busy,java.util.function.Predicate<SkyLynMod.Actor> otherBusy,MoveSession movement,java.util.concurrent.ExecutorService worker){this.busy=busy;this.otherBusy=otherBusy;this.movement=movement;production=new NutritionProduction(worker);}
 boolean station(SkyLynMod.Actor a,net.minecraft.core.BlockPos p){
  var g=grants.get(a.getUUID());
  if(g==null||!a.autonomous||!(a.level() instanceof ServerLevel l)||l.getGameTime()>g.expires()||!CraftBackend.station(a,l,p))return false;
  stations.put(a.getUUID(),p.immutable());production.cancel(a.getUUID());return true;
 }
 void personalGrid(SkyLynMod.Actor a){stations.remove(a.getUUID());production.cancel(a.getUUID());}

 private final ResourceOfferLedger offers=new ResourceOfferLedger(128);
 private record Source(ResourceOfferLedger.Offer offer,net.minecraft.world.item.ItemStack expected){}
 private final Map<UUID,Source> sources=new HashMap<>();
 private long epoch,revision;
 boolean offer(SkyLynMod.Actor a,net.minecraft.world.entity.item.ItemEntity e){
  var g=grants.get(a.getUUID());
  if(g==null||!a.autonomous||!(a.level() instanceof ServerLevel l)||!OfferedResource.visible(a,l,e)||FoodExecution.inspect(a,0,e.getItem()).isEmpty())return false;
  long now=l.getGameTime();if(now>g.expires())return false;
  var offer=new ResourceOfferLedger.Offer(UUID.randomUUID(),e.getUUID(),a.getUUID(),g.scope(),Math.min(g.expires(),now+600));
  if(!offers.designate(offer,now))return false;
  sources.put(e.getUUID(),new Source(offer,e.getItem().copy()));return true;
 }
 void withdraw(UUID source){offers.revokeSource(source);sources.remove(source);}

 boolean grant(SkyLynMod.Actor a){return grant(a,false);}
 boolean grant(SkyLynMod.Actor a,boolean defense){
  revoke(a);
  if(grants.size()>=64||!(a.level() instanceof ServerLevel l)||!a.isAlive())return false;
  var scope=new Knowledge.Scope("maintenance-nutrition",l.dimension().location().toString(),a.getUUID(),++epoch);
  String object=a.getUUID()+":self";
  var hunger=new NeedAdvisor.Target(UUID.randomUUID(),object,"hunger",NeedAdvisor.Relation.AT_LEAST,16,20,5);
  var objectives=new ArrayList<NeedScheduler.Objective>();
  objectives.add(new NeedScheduler.Objective(hunger,"maintain nutrition",Map.of(),Set.of("hunger>=16"),Set.of(object)));
  if(defense){
   var reserve=new NeedAdvisor.Target(UUID.randomUUID(),object,"nutrition-reserve",NeedAdvisor.Relation.AT_LEAST,RESERVE_TARGET,RESERVE_TARGET,2);
   objectives.add(new NeedScheduler.Objective(reserve,"maintain nutritional reserve",Map.of(),Set.of("reserve-ready"),Set.of(object)));
   var surplus=new NeedAdvisor.Target(UUID.randomUUID(),object,"storage-surplus",NeedAdvisor.Relation.AT_MOST,0,1,1);
   objectives.add(new NeedScheduler.Objective(surplus,"store surplus nutrition",Map.of(),Set.of("surplus-stored"),Set.of(object)));
   var safety=new NeedAdvisor.Target(UUID.randomUUID(),object,"unresolved-exposure",NeedAdvisor.Relation.AT_MOST,0,1,10);
   objectives.add(new NeedScheduler.Objective(safety,"resolve immediate exposure",Map.of(),Set.of("exposure-clear"),Set.of(object)));
  }
  grants.put(a.getUUID(),new Grant(a,scope,l.getGameTime()+2400,List.copyOf(objectives)));return true;
 }
 void revoke(SkyLynMod.Actor a){
  stopEscape(a);defenses.remove(a.getUUID());revokeStorage(a);revokePlot(a);aidDisclosure.remove(a.getUUID());
  crops.values().removeIf(x->x.scope().observer().equals(a.getUUID()));production.cancel(a.getUUID());stations.remove(a.getUUID());budgets.keySet().removeIf(task->ledger.get(task).map(t->t.actors().contains(a.getUUID())).orElse(true));offers.revokeRecipient(a.getUUID());sources.values().removeIf(x->x.offer().recipient().equals(a.getUUID()));pending.remove(a.getUUID());a.autonomous=false;a.autoStatus="DIAGNOSTIC_REVOKED";var g=grants.remove(a.getUUID());if(g!=null)scheduler.tick(g.scope(),0,0,Set.of(),List.of(),Map.of());
 }
 void tick(){
  production.beginSample();plotScanBudget=4;
  for(var g:List.copyOf(grants.values())){
   var a=g.actor();
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||a.isRemoved()||l.getEntity(a.getUUID())!=a||!g.scope().world().equals(l.dimension().location().toString())||l.getGameTime()>g.expires()||!a.autonomous){revoke(a);continue;}
   long now=l.getGameTime();
   crops.values().removeIf(x->x.scope().equals(g.scope())&&(now>x.expires()||!l.hasChunkAt(x.pos())||!l.hasChunkAt(x.pos().below())||!l.getBlockState(x.pos().below()).equals(x.support())||(x.seed()==null?!l.getBlockState(x.pos()).equals(x.state()):l.getBlockState(x.pos()).getBlock()!=x.state().getBlock())||HumanProtection.protectedAt(l,x.pos())||HumanProtection.protectedAt(l,x.pos().below())));
   sources.values().removeIf(x->x.offer().recipient().equals(a.getUUID())&&!offers.current(x.offer(),g.scope(),now));
   // Experimental metabolism: one point per 200 authorized loaded ticks (20-tick sampling).
   a.hungerTicks+=20;if(a.hungerTicks>=200){a.hungerTicks=0;a.hunger=Math.max(0,a.hunger-1);}
   boolean defense=g.objectives().stream().anyMatch(o->o.target().metric().equals("unresolved-exposure"));
   var frame=defense?SafetyExecution.observe(a,l,movement):null;
   var obs=new HashMap<UUID,Knowledge.Result<NeedAdvisor.Observation>>();
   var ids=new HashSet<UUID>();
   for(var o:g.objectives()){
    var t=o.target();ids.add(t.id());double value=t.metric().equals("hunger")?a.hunger:t.metric().equals("nutrition-reserve")?reserve(a):t.metric().equals("storage-surplus")?(hasStorageSurplus(a)?1:0):frame.clear()?0:1;
    var q=new Knowledge.Query(UUID.randomUUID(),g.scope(),t.metric(),now);
    obs.put(t.id(),new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new NeedAdvisor.Observation(t.object(),t.metric(),value)),List.of(new Knowledge.Evidence("actor self state",Knowledge.Kind.OBSERVATION,t.metric()+"="+value,now)),List.of(),true,now));
   }
   // Acceptance is independent of who restored the state.
   for(var t:ledger.snapshot())if(t.status()==CommitmentLedger.Status.ACTIVE&&t.decision().scope().equals(g.scope())){
    var conditions=new HashSet<String>();
    for(var o:g.objectives())if(NeedAdvisor.assess(o.target(),obs.get(o.target().id()),g.scope(),now).status()==NeedAdvisor.Status.SATISFIED)conditions.addAll(o.conditions());
    var q=new Knowledge.Query(UUID.randomUUID(),g.scope(),"maintenance acceptance",now);
    var state=new CommitmentLedger.AcceptanceObservation(t.id(),t.generation(),t.decision().object(),new ConditionSolver.State(Map.of(),conditions));
    ledger.accept(t.id(),t.generation(),new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(state),List.of(new Knowledge.Evidence("actor self state",Knowledge.Kind.OBSERVATION,conditions.toString(),now)),List.of(),true,now),g.scope(),now);
   }
   var result=scheduler.tick(g.scope(),now,g.expires(),ids,g.objectives(),obs,defense);
   a.autoStatus="MAINTENANCE_"+result.status()+result.task().map(id->" task="+id).orElse("");
   if(result.status()==NeedScheduler.Status.ACTIVE&&result.task().isPresent()){
    var task=ledger.get(result.task().get()).orElseThrow();
    if(task.decision().desiredConditions().contains("exposure-clear")){
     pending.remove(a.getUUID());production.cancel(a.getUUID());
     executeSafety(g,l,task,now,frame);
    }else{
     stopEscape(a);defenses.remove(a.getUUID());
     if(task.decision().desiredConditions().contains("surplus-stored")){
      pending.remove(a.getUUID());production.cancel(a.getUUID());if(!transferStorage(g,l,task,now,true))a.autoStatus="STORAGE_WAITING_CAPACITY_OR_ACCESS";
     }else if(task.decision().desiredConditions().contains("reserve-ready")){
      pending.remove(a.getUUID());if(live(g,l,task.id(),task.generation(),now)&&needsProduction(a,task)&&!transferStorage(g,l,task,now,false))produce(g,l,task,now);
     }else executeFood(g,l,task.id(),now);
    }
   }else{
    stopEscape(a);defenses.remove(a.getUUID());pending.remove(a.getUUID());production.cancel(a.getUUID());
    budgets.keySet().removeIf(task->ledger.get(task).map(t->t.status()==CommitmentLedger.Status.ACCEPTED||t.status()==CommitmentLedger.Status.REVOKED).orElse(true));
   }
  }
 }
 private boolean live(Grant g,ServerLevel l,UUID task,long generation,long now){
  var a=g.actor();return grants.get(a.getUUID())==g&&a.autonomous&&a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a&&now<=g.expires()&&!busy.test(a)&&ledger.get(task).map(t->t.generation()==generation&&t.status()==CommitmentLedger.Status.ACTIVE&&decisions.current(t.decision(),g.scope(),now)).orElse(false);
 }
 private void executeSafety(Grant g,ServerLevel l,CommitmentLedger.Task t,long now,SafetyExecution.Frame frame){
  var a=g.actor();var id=a.getUUID();
  if(frame==null||frame.clear()){stopEscape(a);return;}
  var old=defenses.get(id);
  if(old==null||!old.task().equals(t.id()))old=new Defense(t.id(),0,a.getHealth(),0,0);
  var state=new Defense(t.id(),old.attempts(),a.getHealth(),old.damage()+Math.max(0,old.lastHealth()-a.getHealth()),old.retryAt());
  defenses.put(id,state);
  var escape=escapes.get(id);
  if(escape!=null&&movement.owns(a,escape.handle())&&(frame.saturated()||frame.projectiles()>0&&!escape.projectile()))stopEscape(a);
  else if(escape!=null&&movement.owns(a,escape.handle())){
   a.autoStatus="SAFETY_RETREAT_ACTIVE task="+t.id();return;
  }
  if(!live(g,l,t.id(),t.generation(),now)){a.autoStatus="SAFETY_EXTERNAL_BUSY";return;}
  if(now<state.retryAt()){a.autoStatus="SAFETY_REOBSERVE";return;}
  var action=SafetyExecution.advise(a,frame,state.damage(),state.attempts());
  if(action==SafetyAdvisor.Action.HOLD_UNCERTAIN){a.autoStatus="SAFETY_OBSERVATION_LIMIT";return;}
  if(action==SafetyAdvisor.Action.CLEAR)return;
  String operation=action==SafetyAdvisor.Action.DEFEND?"defend":"retreat";
  String target=action==SafetyAdvisor.Action.DEFEND?"entity:"+frame.attacker().orElseThrow().getUUID():"self:movement";
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),id,++revision,t.decision().purpose(),Set.of(operation),Set.of(target),now);
  if(!runtime.install(intent,g.scope(),now))return;
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,operation,target);
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   private boolean valid(IntentRuntime.Command request){
    if(!cmd.equals(request)||!live(g,l,t.id(),t.generation(),now))return false;
    var current=SafetyExecution.observe(a,l,movement);
    return SafetyExecution.advise(a,current,state.damage(),state.attempts())==action
      &&(action!=SafetyAdvisor.Action.DEFEND||current.attacker().equals(frame.attacker()));
   }
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean ok=valid(request);
    for(var k:AdmissionPolicy.Check.values())checks.put(k,ok?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);
    return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!valid(request))return false;
    if(action==SafetyAdvisor.Action.DEFEND){
     effect[0]=SafetyExecution.defend(a,l,frame.attacker().orElseThrow());
     if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);
     return effect[0].equals("DAMAGE_OBSERVED")||effect[0].equals("ATTACK_NO_OBSERVED_DAMAGE");
    }
    var handle=movement.retreatOwned(a,action==SafetyAdvisor.Action.EVADE_PROJECTILE);
    if(handle.isEmpty()){effect[0]="NO_RETREAT_CANDIDATE";return false;}
    escapes.put(id,new Escape(t.id(),t.generation(),handle.get(),Math.min(g.expires(),now+200),action==SafetyAdvisor.Action.EVADE_PROJECTILE));
    effect[0]="MOVEMENT_ASSIGNED";return true;
   }
  });
  a.autoStatus="SAFETY_"+receipt.outcome()+" "+effect[0]+" task="+t.id();
  defenses.put(id,new Defense(t.id(),state.attempts()+(action==SafetyAdvisor.Action.DEFEND?1:0),a.getHealth(),state.damage()+Math.max(0,state.lastHealth()-a.getHealth()),now+(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED?20:60)));
  if(receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED){stopEscape(a);ledger.suspend(t.id(),true,"uncertain defense effect");}
 }
 private boolean hasStorageSurplus(SkyLynMod.Actor a){
  var grant=storage.get(a.getUUID());var liveGrant=grants.get(a.getUUID());if(grant==null||liveGrant==null||!grant.scope().equals(liveGrant.scope())||!grant.deposit())return false;
  long current=reserve(a);var inv=a.inventory().stage();
  for(int i=0;i<inv.getContainerSize();i++){
   var food=FoodExecution.inspect(a,i,inv.getItem(i));
   if(food.isPresent()&&current-food.get().nutrition()>=RESERVE_TARGET)return true;
  }
  return false;
 }
 private Optional<StorageAdvisor.Choice> storageChoice(Grant g,ServerLevel l,long now,boolean deposit){
  var a=g.actor();var source=storage.get(a.getUUID());
  if(source==null||!StorageExecution.valid(a,l,source,g.scope(),now))return Optional.empty();
  long current=reserve(a);
  if(deposit&&current<RESERVE_TARGET)return Optional.empty();
  return StorageExecution.choose(a,source,current,RESERVE_TARGET,deposit);
 }
 private boolean transferStorage(Grant g,ServerLevel l,CommitmentLedger.Task t,long now,boolean deposit){
  var a=g.actor();var id=a.getUUID();var source=storage.get(id);
  if(!live(g,l,t.id(),t.generation(),now))return false;
  var choice=storageChoice(g,l,now,deposit);if(choice.isEmpty())return false;
  var selected=choice.get();
  String operation=deposit?"deposit":"withdraw",target="storage:"+source.pos().asLong();
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),id,++revision,t.decision().purpose(),Set.of(operation),Set.of(target),now);
  if(!runtime.install(intent,g.scope(),now))return true;
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,operation,target);
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   private boolean valid(IntentRuntime.Command request){return cmd.equals(request)&&live(g,l,t.id(),t.generation(),now)&&storage.get(id)==source&&storageChoice(g,l,now,deposit).filter(selected::equals).isPresent();}
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean ok=valid(request);for(var k:AdmissionPolicy.Check.values())checks.put(k,ok?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!valid(request))return false;
    effect[0]=StorageExecution.transfer(a,l,source,g.scope(),now,selected);
    if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);
    return effect[0].equals("TRANSFER_OBSERVED");
   }
  });
  a.autoStatus="STORAGE_"+receipt.outcome()+" "+effect[0];
  if(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED){production.cancel(id);observedStep(g,t,now,"confirmed-storage-steps");}
  else if(receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED){ledger.suspend(t.id(),true,"uncertain storage effect");revokeStorage(a);}
  return true;
 }
 private void executeFood(Grant g,ServerLevel l,UUID task,long now){
  var a=g.actor();var t=ledger.get(task).orElseThrow();var id=a.getUUID();
  if(!live(g,l,task,t.generation(),now)||a.hunger>=16){pending.remove(id);production.cancel(id);return;}
  var p=pending.get(id);
  if(p==null){
   var choice=FoodExecution.choose(a,16);
   if(choice.isEmpty()){acquire(g,l,t,now);return;}
   production.cancel(id);
   pending.put(id,new Pending(task,t.generation(),choice.get(),now+choice.get().duration()));a.autoStatus="NUTRITION_PREPARING";return;
  }
  if(!p.task().equals(task)||p.generation()!=t.generation()||!FoodExecution.valid(a,p.candidate())){pending.remove(id);return;}
  if(now<p.ready()){a.autoStatus="NUTRITION_PREPARING";return;}
  pending.remove(id);
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),task,t.generation(),id,++revision,t.decision().purpose(),Set.of("use-food"),Set.of("slot:"+p.candidate().slot()),now);
  if(!runtime.install(intent,g.scope(),now))return;
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"use-food","slot:"+p.candidate().slot());
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean valid=cmd.equals(request)&&live(g,l,task,t.generation(),now)&&FoodExecution.valid(a,p.candidate());
    // Narrow self-use: exact slot, ordinary food component, current session grant and task.
    for(var k:AdmissionPolicy.Check.values())checks.put(k,valid?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);
    return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!cmd.equals(request)||!live(g,l,task,t.generation(),now))return false;
    effect[0]=FoodExecution.finish(a,l,p.candidate());if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);return effect[0].equals("NUTRITION_OBSERVED");
   }
  });
  a.autoStatus=receipt.outcome()+" "+effect[0];
  if(receipt.outcome()!=IntentRuntime.Outcome.SUBMITTED)ledger.suspend(task,true,"food submission not confirmed: "+effect[0]);
  else observedStep(g,t,now,"confirmed-use-steps");
 }
 private void acquire(Grant g,ServerLevel l,CommitmentLedger.Task t,long now){
  var a=g.actor();var id=a.getUUID();var candidates=new HashMap<String,Source>();var options=new ArrayList<RestorationAdvisor.Option>();
  for(var source:sources.values()){
   var offer=source.offer();
   if(!offers.current(offer,g.scope(),now))continue;
   var entity=l.getEntity(offer.source());
   if(!(entity instanceof net.minecraft.world.entity.item.ItemEntity e)||!OfferedResource.valid(a,l,e,source.expected())||!OfferedResource.capacity(a,source.expected()))continue;
   var food=FoodExecution.inspect(a,0,e.getItem()).orElseThrow();
   String key=offer.source().toString();candidates.put(key,source);
   options.add(new RestorationAdvisor.Option(key,food.nutrition(),food.duration(),true));
  }
  var choice=RestorationAdvisor.choose(a.hunger,16,20,options);
  if(choice.isEmpty()){if(!transferStorage(g,l,t,now,false))produce(g,l,t,now);return;}
  production.cancel(id);
  var source=candidates.get(choice.get().id());var offer=source.offer();
  String target="drop:"+offer.source();
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),id,++revision,t.decision().purpose(),Set.of("transfer-offered-resource"),Set.of(target),now);
  if(!runtime.install(intent,g.scope(),now))return;
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"transfer-offered-resource",target);
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    var entity=l.getEntity(offer.source());
    boolean valid=cmd.equals(request)&&live(g,l,t.id(),t.generation(),now)&&offers.current(offer,g.scope(),now)&&entity instanceof net.minecraft.world.entity.item.ItemEntity e&&OfferedResource.valid(a,l,e,source.expected())&&OfferedResource.capacity(a,source.expected());
    for(var k:AdmissionPolicy.Check.values())checks.put(k,valid?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);
    return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!cmd.equals(request)||!live(g,l,t.id(),t.generation(),now)||!(l.getEntity(offer.source()) instanceof net.minecraft.world.entity.item.ItemEntity e)||!OfferedResource.valid(a,l,e,source.expected())||!OfferedResource.capacity(a,source.expected())||!offers.consume(offer,g.scope(),now))return false;
    sources.remove(offer.source(),source);
    effect[0]=OfferedResource.transfer(a,l,e,source.expected());
    if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);
    return effect[0].equals("TRANSFER_OBSERVED");
   }
  });
  a.autoStatus=receipt.outcome()+" "+effect[0];
  if(receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED)ledger.suspend(t.id(),true,"uncertain resource transfer");
  else if(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED)observedStep(g,t,now,"confirmed-transfer-steps");
 }
 private boolean reserveInputsSafe(SkyLynMod.Actor a,NutritionProduction.Ready r){
  var inv=a.inventory().stage();
  for(int i=0;i<inv.getContainerSize();i++){
   var stack=inv.getItem(i);
   if(FoodExecution.inspect(a,i,stack).isPresent()&&r.grid().cells().contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()))return false;
  }
  return true;
 }
 private boolean craftLive(Grant g,ServerLevel l,CommitmentLedger.Task t,NutritionProduction.Ready r,long now){
  var a=g.actor();var station=stations.get(a.getUUID());
  return live(g,l,t.id(),t.generation(),now)&&needsProduction(a,t)&&Objects.equals(station,r.station())
    &&(station==null?r.grid().width()<=2&&r.grid().height()<=2:CraftBackend.station(a,l,station))
    &&r.grid().available(CraftBackend.plainStock(a.inventory().stage()))
    &&(!t.decision().desiredConditions().contains("reserve-ready")||reserveInputsSafe(a,r));
 }
 private void produce(Grant g,ServerLevel l,CommitmentLedger.Task t,long now){
  var a=g.actor();var id=a.getUUID();
  var budget=budgets.get(t.id());if(budget==null||!budget.task().equals(t.id()))budget=new Budget(t.id(),0,0);
  if(budget.steps()>=16){production.cancel(id);a.autoStatus="NUTRITION_PRODUCTION_STEP_LIMIT";return;}
  if(now<budget.retryAt()){a.autoStatus="NUTRITION_PRODUCTION_WAITING_REOBSERVATION";return;}
  discoverPlot(g,l,now);
  var poll=production.poll(a,l,t.id(),t.generation(),stations.get(id),cropCandidates(g,l,now),t.decision().desiredConditions().contains("reserve-ready"));
  a.autoStatus="NUTRITION_"+poll.status();
  if(poll.source().isPresent()){harvest(g,l,t,now,poll.source().get(),budget);return;}
  if(poll.ready().isEmpty()){
   if(!Set.of("CAPTURING_RULES","PLANNING","PRODUCTION_QUEUE_FULL").contains(poll.status()))budgets.put(t.id(),new Budget(t.id(),budget.steps(),now+100));
   return;
  }
  var r=poll.ready().get();String target="recipe:"+r.step().recipe();
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),id,++revision,t.decision().purpose(),Set.of("craft"),Set.of(target),now);
  if(!runtime.install(intent,g.scope(),now)){production.cancel(id);return;}
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"craft",target);
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean valid=cmd.equals(request)&&craftLive(g,l,t,r,now);
    for(var k:AdmissionPolicy.Check.values())checks.put(k,valid?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);
    return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!cmd.equals(request)||!craftLive(g,l,t,r,now))return false;
    effect[0]=CraftBackend.craft(a,l,r.station(),r.grid(),r.step().recipe(),r.step().output(),r.step().count());
    if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);
    return effect[0].equals("COMMITTED");
   }
  });
  a.autoStatus=receipt.outcome()+" "+effect[0];
  if(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED){observedStep(g,t,now,"confirmed-production-steps");budgets.put(t.id(),new Budget(t.id(),budget.steps()+1,0));}
  else {
   production.cancel(id);
   if(receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED)ledger.suspend(t.id(),true,"uncertain production effect");
   else budgets.put(t.id(),new Budget(t.id(),budget.steps(),now+100));
  }
 }
 private void harvest(Grant g,ServerLevel l,CommitmentLedger.Task t,long now,AcquisitionAdvisor.Source candidate,Budget budget){
  var a=g.actor();var id=a.getUUID();var source=crops.get(candidate.id());
  if(source==null||!source.expected().equals(candidate.item())||!CropSource.valid(a,l,source,g.scope(),now)){production.cancel(id);return;}
  String target="crop:"+candidate.id();
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),t.id(),t.generation(),id,++revision,t.decision().purpose(),Set.of("harvest"),Set.of(target),now);
  if(!runtime.install(intent,g.scope(),now)){production.cancel(id);return;}
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"harvest",target);
  String[] effect={"NOT_SUBMITTED"};
  var receipt=runtime.execute(cmd,g.scope(),now,new IntentRuntime.Host(){
   private boolean valid(IntentRuntime.Command request){
    return cmd.equals(request)&&live(g,l,t.id(),t.generation(),now)&&needsProduction(a,t)&&crops.get(candidate.id())==source&&CropSource.valid(a,l,source,g.scope(),now);
   }
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean ok=valid(request);
    for(var k:AdmissionPolicy.Check.values())checks.put(k,ok?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED);
    return checks;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!valid(request)||!crops.remove(candidate.id(),source))return false;
    effect[0]=CropSource.harvest(a,l,source,g.scope(),now);
    if(effect[0].contains("UNCONFIRMED"))throw new IllegalStateException(effect[0]);
    if(effect[0].equals("RENEWAL_OBSERVED")){crops.put(candidate.id(),new CropSource.Grant(UUID.randomUUID(),source.scope(),source.pos(),source.state(),source.support(),source.expected(),source.expires(),source.seed()));production.cancel(id);return true;}
    return effect[0].equals("HARVEST_OBSERVED");
   }
  });
  a.autoStatus=receipt.outcome()+" "+effect[0];
  if(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED){observedStep(g,t,now,"confirmed-harvest-steps");budgets.put(t.id(),new Budget(t.id(),budget.steps()+1,0));}
  else{
   production.cancel(id);
   if(receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED)ledger.suspend(t.id(),true,"uncertain harvest effect");
   else budgets.put(t.id(),new Budget(t.id(),budget.steps(),now+100));
  }
 }
 void close(){for(var g:List.copyOf(grants.values()))revoke(g.actor());}
}
