package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.PickupAdvisor;
import skylyn.minecraft.core.CapabilityProcess;
import skylyn.minecraft.core.PickupApproachBudget;
import net.minecraft.core.BlockPos;
/** Explicit operator-authorized, local pickup experiment. Server owns all host state. */
final class PickupSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,long epoch,String item,int remaining,CapabilityProcess process){}
 private record Reply(UUID actor,long epoch,Optional<PickupAdvisor.Intent> intent){}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,Future<Reply>> pending=new HashMap<>();
 private final Map<UUID,String> status=new HashMap<>();
 private record Approach(Object handle,UUID drop,BlockPos station,long expires){}
 private final Map<UUID,Approach> approaches=new HashMap<>();
 private final Map<UUID,Long> roaming=new HashMap<>(),nextApproachProbe=new HashMap<>();
 private final Map<UUID,PickupApproachBudget<BlockPos>> attempts=new HashMap<>();
 private final Map<UUID,Integer> emptyPolls=new HashMap<>(),confirmed=new HashMap<>();
 private final Map<UUID,java.util.function.Predicate<ItemEntity>> limits=new HashMap<>();
 private final Map<UUID,Map<UUID,Integer>> budgets=new HashMap<>();
 private final Map<UUID,java.util.function.Predicate<BlockPos>> stationLimits=new HashMap<>();
 // Diagnostic counters only, scoped to the original bounded pickup UUIDs.
 private record StoneTrace(UUID process,Set<UUID> original,Map<UUID,Map<String,Integer>> checks,Map<String,Integer> general){}
 private final Map<UUID,StoneTrace> stoneTraces=new HashMap<>();
 private void stoneCheck(Job j,UUID drop,String reason){
   var trace=stoneTraces.get(j.actor.getUUID());
   if(trace==null)return;
   try{
     if(drop==null)trace.general.merge(reason,1,Integer::sum);
     else if(trace.original.contains(drop))trace.checks.computeIfAbsent(drop,k->new LinkedHashMap<>()).merge(reason,1,Integer::sum);
   }catch(RuntimeException ex){StoneFlowTrace.error("PICKUP_CHECK",ex);}
 }
 private boolean stoneMoveFree(Job j){
   boolean free=!move.active(j.actor);if(!free)stoneCheck(j,null,"MOVE_ACTIVE");return free;
 }
 private boolean stoneApproachFree(Job j){
   boolean free=!approaches.containsKey(j.actor.getUUID());if(!free)stoneCheck(j,null,"APPROACH_ACTIVE");return free;
 }
 private boolean stoneHasAttempts(Job j,PickupApproachBudget<BlockPos> budget,ItemEntity e){
   boolean available=budget.hasAttempts(e.getUUID());
   if(!available)stoneCheck(j,e.getUUID(),"ATTEMPT_BUDGET_EXHAUSTED");return available;
 }
 private boolean stoneStandAllowed(Job j,PickupApproachBudget<BlockPos> budget,ItemEntity e,BlockPos q,BlockPos current){
   if(!budget.mayTry(e.getUUID(),q,current)){stoneCheck(j,e.getUUID(),"STAND_TRIED_OR_BUDGET");return false;}
   boolean allowed=stationLimits.getOrDefault(j.actor.getUUID(),x->true).test(q);
   if(!allowed)stoneCheck(j,e.getUUID(),"STATION_LIMIT_DENIED");return allowed;
 }
 private void traceStoneBegin(SkyLynMod.Actor a,String item,int count,Map<UUID,Integer> observed){
   if(!StoneFlowTrace.enabled()||!StoneFlowTrace.stoneItem(item))return;
   try{
     var j=jobs.get(a.getUUID());if(j==null)return;
     var id=j.process.snapshot().id();
     stoneTraces.put(a.getUUID(),new StoneTrace(id,Set.copyOf(observed.keySet()),new LinkedHashMap<>(),new LinkedHashMap<>()));
     StoneFlowTrace.emit(a,"PICKUP_BEGIN","pickup_process",id,"item",item,"requested",count,"caps",observed);
   }catch(RuntimeException ex){StoneFlowTrace.error("PICKUP_BEGIN",ex);}
 }
 private void traceStoneEnd(Job j,StoneTrace trace,Map<UUID,Integer> caps){
   if(j==null||trace==null)return;
   try{
     var terminal=j.process.snapshot();var outstanding=new ArrayList<Map<String,Object>>();
     if(caps!=null&&j.actor.level() instanceof ServerLevel level)for(var entry:caps.entrySet()){
       var row=new LinkedHashMap<String,Object>();row.put("drop",entry.getKey());row.put("cap",entry.getValue());
       var entity=level.getEntity(entry.getKey());
       if(entity instanceof ItemEntity e&&e.isAlive()){
         row.put("index_state","LIVE");row.put("item",key(e));row.put("quantity",e.getItem().getCount());
         row.put("pickup_delay",e.hasPickUpDelay());row.put("distance_sq",j.actor.distanceToSqr(e));
       }else row.put("index_state",entity==null?"NOT_IN_LEVEL_INDEX":"NOT_LIVE_ITEM");
       outstanding.add(row);
     }
     StoneFlowTrace.emit(j.actor,"PICKUP_END","pickup_process",trace.process,"item",j.item,"state",terminal.state().name(),
       "reason",terminal.detail(),"confirmed",terminal.confirmed(),"transfers",j.process.transferQuantities(),
       "remaining_caps",caps,"checks",trace.checks,"general",trace.general,"outstanding",outstanding);
   }catch(RuntimeException ex){StoneFlowTrace.error("PICKUP_END",ex);}
 }
 private void traceStoneTransfer(Job j,ItemEntity e,int requested,int moved,int sourceBefore,int sourceAfter,int destBefore,int destAfter){
   if(!stoneTraces.containsKey(j.actor.getUUID()))return;
   try{
     StoneFlowTrace.emit(j.actor,"PICKUP_TRANSFER","pickup_process",j.process.snapshot().id(),"drop",e.getUUID(),
       "item",j.item,"requested",requested,"quantity",moved,"source_before",sourceBefore,"source_after",sourceAfter,
       "destination_before",destBefore,"destination_after",destAfter);
   }catch(RuntimeException ex){StoneFlowTrace.error("PICKUP_TRANSFER",ex);}
 }
 void stationLimit(SkyLynMod.Actor a,java.util.function.Predicate<BlockPos> limit){if(active(a))stationLimits.put(a.getUUID(),limit);}
 private final MoveSession move;
 private final ExecutorService worker;
 PickupSession(ExecutorService worker,MoveSession move){this.worker=Objects.requireNonNull(worker);this.move=Objects.requireNonNull(move);}
 private long epoch,tick;
 private int cursor;
 void assign(SkyLynMod.Actor a,String item,int count){
   stop(a);jobs.put(a.getUUID(),new Job(a,++epoch,item,count,new CapabilityProcess(a.getUUID(),"skylyn:pickup",item,tick)));status.put(a.getUUID(),"ACTIVE");
 }
 void assignApproaching(SkyLynMod.Actor a,String item,int count){assign(a,item,count);roaming.put(a.getUUID(),tick+600);attempts.put(a.getUUID(),new PickupApproachBudget<>());}
 void assignScoped(SkyLynMod.Actor a,String item,int count,java.util.function.Predicate<ItemEntity> limit){assignApproaching(a,item,count);limits.put(a.getUUID(),limit);}
 void assignBudgeted(SkyLynMod.Actor a,String item,int count,Map<UUID,Integer> observed,java.util.function.Predicate<ItemEntity> limit){
   assignScoped(a,item,count,limit);budgets.put(a.getUUID(),new HashMap<>(observed));traceStoneBegin(a,item,count,observed);
 }
 private int allowedQuantity(Job j,ItemEntity e){
   var caps=budgets.get(j.actor.getUUID());return caps==null?Integer.MAX_VALUE:caps.getOrDefault(e.getUUID(),0);
 }
 private boolean permitted(Job j,ItemEntity e){var f=limits.get(j.actor.getUUID());return allowedQuantity(j,e)>0&&(f==null||f.test(e));}
 private void clearApproach(SkyLynMod.Actor a){var x=approaches.remove(a.getUUID());if(x!=null){move.stopOwned(a,x.handle());nextApproachProbe.remove(a.getUUID());}}
 void stop(SkyLynMod.Actor a){clearApproach(a);roaming.remove(a.getUUID());nextApproachProbe.remove(a.getUUID());attempts.remove(a.getUUID());limits.remove(a.getUUID());stationLimits.remove(a.getUUID());var remainingCaps=budgets.remove(a.getUUID());emptyPolls.remove(a.getUUID());confirmed.remove(a.getUUID());var removed=jobs.remove(a.getUUID());if(removed!=null)removed.process.cancel(tick,"STOPPED");var f=pending.remove(a.getUUID());if(f!=null)f.cancel(true);status.put(a.getUUID(),"STOPPED");
   traceStoneEnd(removed,stoneTraces.remove(a.getUUID()),remainingCaps);
 }
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 CapabilityProcess process(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?null:j.process;}
 boolean ownsProcess(SkyLynMod.Actor a,CapabilityProcess p){return p!=null&&process(a)==p;}
 private void terminal(Job j,CapabilityProcess.State state,String reason){
   var current=jobs.get(j.actor.getUUID());
   if(current==null||current.epoch!=j.epoch)return;
   int actual=confirmed.getOrDefault(j.actor.getUUID(),0);
   j.process.finish(tick,state,actual,reason);stop(j.actor);status.put(j.actor.getUUID(),reason);
 }

 String status(SkyLynMod.Actor a){return status.getOrDefault(a.getUUID(),"IDLE");}
 private static String key(ItemEntity e){return BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString();}
 private static int countMatching(net.minecraft.world.SimpleContainer inventory,net.minecraft.world.item.ItemStack exemplar){
   int count=0;
   for(int slot=0;slot<inventory.getContainerSize();slot++){
     var stack=inventory.getItem(slot);
     if(!stack.isEmpty()&&net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack,exemplar))count+=stack.getCount();
   }
   return count;
 }
 private boolean live(Job j){return j.actor.isAlive()&&!j.actor.isRemoved()&&j.actor.level() instanceof ServerLevel l&&l.getEntity(j.actor.getUUID())==j.actor;}
 static boolean unrestricted(ItemEntity e){
   // Vanilla 1.21.1 persists pickup target under Owner. Reject restricted drops
   // even if the owner is offline; verify this mapping in the local SDK.
   var tag=e.saveWithoutId(new net.minecraft.nbt.CompoundTag());
   return e.getOwner()==null&&!tag.contains("Owner");
 }
 private boolean eligible(Job j,ItemEntity e){
   if(!e.isAlive()){stoneCheck(j,e.getUUID(),"ENTITY_NOT_LIVE");return false;}
   if(e.hasPickUpDelay()){stoneCheck(j,e.getUUID(),"PICKUP_DELAY");return false;}
   if(!unrestricted(e)){stoneCheck(j,e.getUUID(),"OWNER_RESTRICTED");return false;}
   if(!permitted(j,e)){stoneCheck(j,e.getUUID(),"BUDGET_OR_SCOPE_DENIED");return false;}
   if(!key(e).equals(j.item)){stoneCheck(j,e.getUUID(),"ITEM_MISMATCH");return false;}
   if(!(j.actor.distanceToSqr(e)<=2.25)){stoneCheck(j,e.getUUID(),"OUT_OF_RANGE_IMMEDIATE");return false;}
   if(!j.actor.hasLineOfSight(e)){stoneCheck(j,e.getUUID(),"LINE_OF_SIGHT");return false;}
   return true;
 }
 void tick(){
   tick++;
   for(Job j:List.copyOf(jobs.values()))if(!live(j)){terminal(j,CapabilityProcess.State.BLOCKED,"UNAVAILABLE");}
   for(var entry:List.copyOf(roaming.entrySet())){
     var j=jobs.get(entry.getKey());
     if(j==null){roaming.remove(entry.getKey());attempts.remove(entry.getKey());approaches.remove(entry.getKey());continue;}
     if(tick>entry.getValue()){endScoped(j,"APPROACH_TIMEOUT");continue;}
     var a=approaches.get(entry.getKey());if(a==null)continue;
     var entity=((ServerLevel)j.actor.level()).getEntity(a.drop());
     String release=null;
     if(!(entity instanceof ItemEntity e))release="APPROACH_ENTITY_NOT_IN_INDEX_OR_NOT_ITEM";
     else if(!e.isAlive())release="APPROACH_ENTITY_NOT_LIVE";
     else if(!unrestricted(e))release="APPROACH_OWNER_RESTRICTED";
     else if(!permitted(j,e))release="APPROACH_BUDGET_OR_SCOPE_DENIED";
     else if(!key(e).equals(j.item))release="APPROACH_ITEM_MISMATCH";
     else if(!stationLimits.getOrDefault(j.actor.getUUID(),x->true).test(a.station()))release="APPROACH_STATION_LIMIT_DENIED";
     else if(tick>a.expires())release="APPROACH_EXPIRED";
     else if(eligible(j,e))release="APPROACH_PICKUP_ELIGIBLE";
     else if(!move.owns(j.actor,a.handle()))release="APPROACH_HANDLE_LOST";
     if(release!=null){clearApproach(j.actor);stoneCheck(j,a.drop(),release);}
   }
   // isDone before get: never wait for cognition.
   for(var entry:List.copyOf(pending.entrySet())){
     if(!entry.getValue().isDone())continue;
     pending.remove(entry.getKey());
     try{
       Reply reply=entry.getValue().get();Job j=jobs.get(reply.actor);
       if(j==null||j.epoch!=reply.epoch||!live(j)||reply.intent.isEmpty())continue;
       var i=reply.intent.get();if(tick>i.expires())continue;
       var entity=((ServerLevel)j.actor.level()).getEntity(i.drop());
       if(!(entity instanceof ItemEntity e)){stoneCheck(j,i.drop(),"NOT_IN_LEVEL_INDEX_OR_NOT_ITEM");continue;}
       if(!eligible(j,e))continue;
       var source=e.getItem();int requested=Math.min(allowedQuantity(j,e),Math.min(source.getCount(),j.remaining));
       var offered=source.copyWithCount(requested);
       int before=countMatching(j.actor.inventory().stage(),offered);
       int sourceBefore=source.getCount();
       var staged=j.actor.inventory().stage();
       var remainder=staged.addItem(offered.copy());
       int moved=requested-remainder.getCount();
       if(moved<=0){if(limits.containsKey(j.actor.getUUID()))endScoped(j,"BLOCKED_INVENTORY");else status.put(j.actor.getUUID(),"BLOCKED_INVENTORY");continue;}
       var left=source.copy();left.shrink(moved);
       var planned=skylyn.minecraft.core.TransferEvidence.verify(sourceBefore,left.getCount(),before,countMatching(staged,offered),requested);
       if(planned.status()!=skylyn.minecraft.core.TransferEvidence.Status.CONFIRMED){terminal(j,CapabilityProcess.State.BLOCKED,"TRANSFER_PLAN_INCONSISTENT");continue;}
       var techBefore=TechChainTrace.capture(j.actor);
       int observedSourceAfter,observedDestinationAfter;
       try{
         j.actor.inventory().commit(staged);
         if(countMatching(j.actor.inventory().stage(),offered)-before!=moved){
           terminal(j,CapabilityProcess.State.UNCONFIRMED,"TRANSFER_DESTINATION_UNCONFIRMED");continue;
         }
         // Vanilla pickup packet while the entity still exists; presentation only.
         if(countMatching(j.actor.inventory().stage(),offered)-before==moved)try{j.actor.take(e,moved);}catch(RuntimeException presentationError){/* never interrupt source debit for animation */}
         if(left.isEmpty())e.discard();else e.setItem(left);
         observedSourceAfter=e.isRemoved()?0:e.getItem().getCount();observedDestinationAfter=countMatching(j.actor.inventory().stage(),offered);
         var actual=skylyn.minecraft.core.TransferEvidence.verify(sourceBefore,observedSourceAfter,before,observedDestinationAfter,requested);
         if(actual.status()!=skylyn.minecraft.core.TransferEvidence.Status.CONFIRMED||actual.quantity()!=moved){
           terminal(j,CapabilityProcess.State.UNCONFIRMED,"TRANSFER_EFFECT_UNCONFIRMED");continue;
         }
       }catch(RuntimeException ex){terminal(j,CapabilityProcess.State.UNCONFIRMED,"TRANSFER_EFFECT_UNCONFIRMED");continue;}
       try{j.actor.present(skylyn.minecraft.core.ActionPresentation.PICKUP,offered,e.blockPosition(),12,true);}catch(RuntimeException ignored){/* visual only */}
       var caps=budgets.get(j.actor.getUUID());if(caps!=null)caps.computeIfPresent(e.getUUID(),(k,n)->n<=moved?null:n-moved);
       emptyPolls.remove(j.actor.getUUID());confirmed.merge(j.actor.getUUID(),moved,Integer::sum);
       j.process.transfer(tick,e.getUUID(),moved);
       TechChainTrace.emit(j.actor,"PICKUP",techBefore,"drop_id",e.getUUID().toString(),"item",TechChainTrace.item(offered),
           "count",moved,"source_before",sourceBefore,"source_after",observedSourceAfter,
           "destination_before",before,"destination_after",observedDestinationAfter);
       traceStoneTransfer(j,e,requested,moved,sourceBefore,observedSourceAfter,before,observedDestinationAfter);
       int remaining=j.remaining-moved;
       if(remaining==0){terminal(j,CapabilityProcess.State.OBSERVED,"COMPLETED");}
       else{jobs.put(j.actor.getUUID(),new Job(j.actor,j.epoch,j.item,remaining,j.process));status.put(j.actor.getUUID(),"ACTIVE remaining="+remaining);}
     }catch(InterruptedException ex){Thread.currentThread().interrupt();}
      catch(ExecutionException|CancellationException ex){status.put(entry.getKey(),"PLANNER_ERROR");}
   }
   if(jobs.isEmpty())return;
   var active=List.copyOf(jobs.values());int n=Math.min(4,active.size());
   for(int i=0;i<n;i++){Job j=active.get(Math.floorMod(cursor++,active.size()));if(!pending.containsKey(j.actor.getUUID())&&live(j))observe(j);}
 }
 private void endScoped(Job j,String reason){
   int actual=confirmed.getOrDefault(j.actor.getUUID(),0);
   terminal(j,actual>0?CapabilityProcess.State.OBSERVED:CapabilityProcess.State.BLOCKED,
     actual>0?"PARTIAL_CONFIRMED amount="+actual+" reason="+reason:reason);
 }
 private void observe(Job j){
   var drops=new ArrayList<PickupAdvisor.Drop>();boolean probedApproach=false;
   int inspected=0;
   for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(1.5),x->x.isAlive()&&!x.hasPickUpDelay()&&key(x).equals(j.item))){
     if(allowedQuantity(j,e)<=0){stoneCheck(j,e.getUUID(),"BUDGET_EXHAUSTED");continue;}
     if(!permitted(j,e)){stoneCheck(j,e.getUUID(),"SCOPE_DENIED");continue;}
     if(inspected++>=32){stoneCheck(j,null,"IMMEDIATE_SCAN_LIMIT");break;}
     if(!eligible(j,e))continue;
     drops.add(new PickupAdvisor.Drop(e.getUUID(),key(e),e.getItem().getCount(),j.actor.distanceToSqr(e)));
   }
   if(drops.isEmpty()&&roaming.containsKey(j.actor.getUUID())&&stoneMoveFree(j)&&stoneApproachFree(j)){
     var candidates=new ArrayList<ItemEntity>();
     int scanned=0;
     for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(8),x->x.isAlive()&&!x.hasPickUpDelay()&&key(x).equals(j.item))){
       if(allowedQuantity(j,e)<=0){stoneCheck(j,e.getUUID(),"BUDGET_EXHAUSTED");continue;}
       if(j.actor.distanceToSqr(e)>=64){stoneCheck(j,e.getUUID(),"OUT_OF_RANGE_APPROACH");continue;}
       if(!permitted(j,e)){stoneCheck(j,e.getUUID(),"SCOPE_DENIED");continue;}
       if(scanned++>=32){stoneCheck(j,null,"APPROACH_SCAN_LIMIT");break;}
        // R2: a scoped recovery drop observed from native mining may be approached at a
        // legal reachable stand; actual pickup still requires range and line of sight.
        boolean scopedRecovery=budgets.containsKey(j.actor.getUUID())&&allowedQuantity(j,e)>0;
        if(!j.actor.hasLineOfSight(e)&&!scopedRecovery){stoneCheck(j,e.getUUID(),"LINE_OF_SIGHT");continue;}
       if(!unrestricted(e)){stoneCheck(j,e.getUUID(),"OWNER_RESTRICTED");continue;}
       candidates.add(e);
     }
     candidates.sort(Comparator.comparingDouble(e->j.actor.distanceToSqr(e)));
     var budget=attempts.get(j.actor.getUUID());
     // Try another stand or another authorized drop; never repeat an already attempted stand.
     if(budget!=null&&tick>=nextApproachProbe.getOrDefault(j.actor.getUUID(),0L)){
       nextApproachProbe.put(j.actor.getUUID(),tick+5);probedApproach=true;
       for(var e:candidates.stream().filter(e->stoneHasAttempts(j,budget,e)).limit(4).toList()){
       var current=j.actor.blockPosition();
       var approach=move.approachDrop(j.actor,e,q->stoneStandAllowed(j,budget,e,q,current));
       if(approach.isEmpty()){stoneCheck(j,e.getUUID(),"NO_APPROACH_RETURNED");continue;}
       var result=approach.get();
       if(!budget.record(e.getUUID(),result.station(),current)){move.stopOwned(j.actor,result.handle());stoneCheck(j,e.getUUID(),"APPROACH_RECORD_DENIED");continue;}
       stoneCheck(j,e.getUUID(),"APPROACH_STARTED");
       approaches.put(j.actor.getUUID(),new Approach(result.handle(),e.getUUID(),result.station(),tick+200));status.put(j.actor.getUUID(),"APPROACHING");return;
       }
     }
   }
   if(drops.isEmpty()&&limits.containsKey(j.actor.getUUID())&&stoneMoveFree(j)&&stoneApproachFree(j)){
     boolean settling=false;int inspectedDelayed=0;
     for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(8),x->x.isAlive()&&x.hasPickUpDelay()&&key(x).equals(j.item))){
       if(allowedQuantity(j,e)<=0){stoneCheck(j,e.getUUID(),"BUDGET_EXHAUSTED");continue;}
       if(j.actor.distanceToSqr(e)>64){stoneCheck(j,e.getUUID(),"OUT_OF_RANGE_DELAYED");continue;}
       if(!permitted(j,e)){stoneCheck(j,e.getUUID(),"SCOPE_DENIED");continue;}
       if(inspectedDelayed++>=24){stoneCheck(j,null,"DELAY_SCAN_LIMIT");break;}
       if(!j.actor.hasLineOfSight(e)){stoneCheck(j,e.getUUID(),"LINE_OF_SIGHT");continue;}
       if(!unrestricted(e)){stoneCheck(j,e.getUUID(),"OWNER_RESTRICTED");continue;}
       stoneCheck(j,e.getUUID(),"WAITING_PICKUP_DELAY");settling=true;break;
     }
     if(settling){status.put(j.actor.getUUID(),"WAITING_NATIVE_PICKUP_DELAY");emptyPolls.remove(j.actor.getUUID());return;}
     if(probedApproach&&emptyPolls.merge(j.actor.getUUID(),1,Integer::sum)>=16){endScoped(j,"NO_REACHABLE_DROP");return;}
   }else if(!drops.isEmpty())emptyPolls.remove(j.actor.getUUID());
   var q=new PickupAdvisor.Query(j.actor.getUUID(),j.epoch,tick,j.item,drops);
   if(!drops.isEmpty())pending.put(q.actor(),CompletableFuture.completedFuture(new Reply(q.actor(),q.epoch(),PickupAdvisor.choose(q))));
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);jobs.clear();pending.values().forEach(f->f.cancel(true));pending.clear();status.clear();}
}
