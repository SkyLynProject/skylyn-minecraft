package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.PickupAdvisor;
import skylyn.minecraft.core.PickupApproachBudget;
import net.minecraft.core.BlockPos;
/** Explicit operator-authorized, local pickup experiment. Server owns all host state. */
final class PickupSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,long epoch,String item,int remaining){}
 private record Reply(UUID actor,long epoch,Optional<PickupAdvisor.Intent> intent){}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,Future<Reply>> pending=new HashMap<>();
 private final Map<UUID,String> status=new HashMap<>();
 private record Approach(Object handle,UUID drop,long expires){}
 private final Map<UUID,Approach> approaches=new HashMap<>();
 private final Map<UUID,Long> roaming=new HashMap<>();
 private final Map<UUID,PickupApproachBudget<BlockPos>> attempts=new HashMap<>();
 private final Map<UUID,Integer> emptyPolls=new HashMap<>(),confirmed=new HashMap<>();
 private final Map<UUID,java.util.function.Predicate<ItemEntity>> limits=new HashMap<>();
 private final MoveSession move;
 private final ExecutorService worker;
 PickupSession(ExecutorService worker,MoveSession move){this.worker=Objects.requireNonNull(worker);this.move=Objects.requireNonNull(move);}
 private long epoch,tick;
 private int cursor;
 void assign(SkyLynMod.Actor a,String item,int count){
   stop(a);jobs.put(a.getUUID(),new Job(a,++epoch,item,count));status.put(a.getUUID(),"ACTIVE");
 }
 void assignApproaching(SkyLynMod.Actor a,String item,int count){assign(a,item,count);roaming.put(a.getUUID(),tick+600);attempts.put(a.getUUID(),new PickupApproachBudget<>());}
 void assignScoped(SkyLynMod.Actor a,String item,int count,java.util.function.Predicate<ItemEntity> limit){assignApproaching(a,item,count);limits.put(a.getUUID(),limit);}
 private boolean permitted(Job j,ItemEntity e){var f=limits.get(j.actor.getUUID());return f==null||f.test(e);}
 private void clearApproach(SkyLynMod.Actor a){var x=approaches.remove(a.getUUID());if(x!=null)move.stopOwned(a,x.handle());}
 void stop(SkyLynMod.Actor a){clearApproach(a);roaming.remove(a.getUUID());attempts.remove(a.getUUID());limits.remove(a.getUUID());emptyPolls.remove(a.getUUID());confirmed.remove(a.getUUID());jobs.remove(a.getUUID());var f=pending.remove(a.getUUID());if(f!=null)f.cancel(true);status.put(a.getUUID(),"STOPPED");}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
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
   return e.isAlive()&&!e.hasPickUpDelay()&&unrestricted(e)&&permitted(j,e)&&key(e).equals(j.item)
      &&j.actor.distanceToSqr(e)<=2.25&&j.actor.hasLineOfSight(e);
 }
 void tick(){
   tick++;
   for(Job j:List.copyOf(jobs.values()))if(!live(j)){stop(j.actor);status.put(j.actor.getUUID(),"UNAVAILABLE");}
   for(var entry:List.copyOf(roaming.entrySet())){
     var j=jobs.get(entry.getKey());
     if(j==null){roaming.remove(entry.getKey());attempts.remove(entry.getKey());approaches.remove(entry.getKey());continue;}
     if(tick>entry.getValue()){endScoped(j,"APPROACH_TIMEOUT");continue;}
     var a=approaches.get(entry.getKey());if(a==null)continue;
     var entity=((ServerLevel)j.actor.level()).getEntity(a.drop());
     if(!(entity instanceof ItemEntity e)||!e.isAlive()||!unrestricted(e)||!permitted(j,e)||!key(e).equals(j.item)||!j.actor.hasLineOfSight(e)||tick>a.expires()||eligible(j,e)||!move.owns(j.actor,a.handle()))clearApproach(j.actor);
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
       if(!(entity instanceof ItemEntity e)||!eligible(j,e))continue;
       var source=e.getItem();int requested=Math.min(source.getCount(),j.remaining);
       var offered=source.copyWithCount(requested);
       int before=countMatching(j.actor.inventory().stage(),offered);
       int sourceBefore=source.getCount();
       var staged=j.actor.inventory().stage();
       var remainder=staged.addItem(offered.copy());
       int moved=requested-remainder.getCount();
       if(moved<=0){if(limits.containsKey(j.actor.getUUID()))endScoped(j,"BLOCKED_INVENTORY");else status.put(j.actor.getUUID(),"BLOCKED_INVENTORY");continue;}
       var left=source.copy();left.shrink(moved);
       var planned=skylyn.minecraft.core.TransferEvidence.verify(sourceBefore,left.getCount(),before,countMatching(staged,offered),requested);
       if(planned.status()!=skylyn.minecraft.core.TransferEvidence.Status.CONFIRMED){stop(j.actor);status.put(j.actor.getUUID(),"TRANSFER_PLAN_INCONSISTENT");continue;}
       try{
         j.actor.inventory().commit(staged);
         // Vanilla pickup packet while the entity still exists; presentation only.
         if(countMatching(j.actor.inventory().stage(),offered)-before==moved)try{j.actor.take(e,moved);}catch(RuntimeException presentationError){/* never interrupt source debit for animation */}
         if(left.isEmpty())e.discard();else e.setItem(left);
         var actual=skylyn.minecraft.core.TransferEvidence.verify(sourceBefore,e.isRemoved()?0:e.getItem().getCount(),before,countMatching(j.actor.inventory().stage(),offered),requested);
         if(actual.status()!=skylyn.minecraft.core.TransferEvidence.Status.CONFIRMED||actual.quantity()!=moved){
           stop(j.actor);status.put(j.actor.getUUID(),"TRANSFER_EFFECT_UNCONFIRMED");continue;
         }
       }catch(RuntimeException ex){stop(j.actor);status.put(j.actor.getUUID(),"TRANSFER_EFFECT_UNCONFIRMED");continue;}
       j.actor.present(skylyn.minecraft.core.ActionPresentation.PICKUP,offered,e.blockPosition(),12,true);
       emptyPolls.remove(j.actor.getUUID());confirmed.merge(j.actor.getUUID(),moved,Integer::sum);
       int remaining=j.remaining-moved;
       if(remaining==0){clearApproach(j.actor);roaming.remove(j.actor.getUUID());attempts.remove(j.actor.getUUID());jobs.remove(j.actor.getUUID());limits.remove(j.actor.getUUID());emptyPolls.remove(j.actor.getUUID());confirmed.remove(j.actor.getUUID());status.put(j.actor.getUUID(),"COMPLETED");}
       else{jobs.put(j.actor.getUUID(),new Job(j.actor,j.epoch,j.item,remaining));status.put(j.actor.getUUID(),"ACTIVE remaining="+remaining);}
     }catch(InterruptedException ex){Thread.currentThread().interrupt();}
      catch(ExecutionException|CancellationException ex){status.put(entry.getKey(),"PLANNER_ERROR");}
   }
   if(jobs.isEmpty())return;
   var active=List.copyOf(jobs.values());int n=Math.min(4,active.size());
   for(int i=0;i<n;i++){Job j=active.get(Math.floorMod(cursor++,active.size()));if(!pending.containsKey(j.actor.getUUID())&&live(j))observe(j);}
 }
 private void endScoped(Job j,String reason){
   int actual=confirmed.getOrDefault(j.actor.getUUID(),0);stop(j.actor);
   status.put(j.actor.getUUID(),actual>0?"PARTIAL_CONFIRMED amount="+actual+" reason="+reason:reason);
 }
 private void observe(Job j){
   var drops=new ArrayList<PickupAdvisor.Drop>();
   int inspected=0;
   for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(1.5),x->x.isAlive()&&!x.hasPickUpDelay()&&key(x).equals(j.item))){
     if(inspected++>=32)break;
     if(!eligible(j,e))continue;
     drops.add(new PickupAdvisor.Drop(e.getUUID(),key(e),e.getItem().getCount(),j.actor.distanceToSqr(e)));
   }
   if(drops.isEmpty()&&roaming.containsKey(j.actor.getUUID())&&!move.active(j.actor)&&!approaches.containsKey(j.actor.getUUID())){
     var candidates=new ArrayList<ItemEntity>();
     int scanned=0;
     for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(8),x->x.isAlive()&&!x.hasPickUpDelay()&&key(x).equals(j.item))){
       if(scanned++>=32)break;
       if(j.actor.distanceToSqr(e)<64&&unrestricted(e)&&permitted(j,e)&&j.actor.hasLineOfSight(e))candidates.add(e);
     }
     candidates.sort(Comparator.comparingDouble(e->j.actor.distanceToSqr(e)));
     var budget=attempts.get(j.actor.getUUID());
     // Try another stand or another authorized drop; never repeat an already attempted stand.
     if(budget!=null)for(var e:candidates.stream().limit(4).toList()){
       var current=j.actor.blockPosition();
       var approach=move.approachDrop(j.actor,e,q->budget.mayTry(e.getUUID(),q,current));
       if(approach.isEmpty())continue;
       var result=approach.get();
       if(!budget.record(e.getUUID(),result.station(),current)){move.stopOwned(j.actor,result.handle());continue;}
       approaches.put(j.actor.getUUID(),new Approach(result.handle(),e.getUUID(),tick+200));status.put(j.actor.getUUID(),"APPROACHING");return;
     }
   }
   if(drops.isEmpty()&&limits.containsKey(j.actor.getUUID())&&!move.active(j.actor)&&!approaches.containsKey(j.actor.getUUID())){
     if(emptyPolls.merge(j.actor.getUUID(),1,Integer::sum)>=16){endScoped(j,"NO_REACHABLE_DROP");return;}
   }else if(!drops.isEmpty())emptyPolls.remove(j.actor.getUUID());
   var q=new PickupAdvisor.Query(j.actor.getUUID(),j.epoch,tick,j.item,drops);
   if(!drops.isEmpty())pending.put(q.actor(),CompletableFuture.completedFuture(new Reply(q.actor(),q.epoch(),PickupAdvisor.choose(q))));
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);jobs.clear();pending.values().forEach(f->f.cancel(true));pending.clear();status.clear();}
}
