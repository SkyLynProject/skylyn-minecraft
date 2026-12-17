package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.PickupAdvisor;
/** Explicit operator-authorized, local pickup experiment. Server owns all host state. */
final class PickupSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,long epoch,String item,int remaining){}
 private record Reply(UUID actor,long epoch,Optional<PickupAdvisor.Intent> intent){}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,Future<Reply>> pending=new HashMap<>();
 private final Map<UUID,String> status=new HashMap<>();
 private final ExecutorService worker;
 PickupSession(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 private long epoch,tick;
 private int cursor;
 void assign(SkyLynMod.Actor a,String item,int count){
   stop(a);jobs.put(a.getUUID(),new Job(a,++epoch,item,count));status.put(a.getUUID(),"ACTIVE");
 }
 void stop(SkyLynMod.Actor a){jobs.remove(a.getUUID());status.put(a.getUUID(),"STOPPED");}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return status.getOrDefault(a.getUUID(),"IDLE");}
 private static String key(ItemEntity e){return BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString();}
 private boolean live(Job j){return j.actor.isAlive()&&!j.actor.isRemoved()&&j.actor.level() instanceof ServerLevel l&&l.getEntity(j.actor.getUUID())==j.actor;}
 private boolean unrestricted(ItemEntity e){
   // Vanilla 1.21.1 persists pickup target under Owner. Reject restricted drops
   // even if the owner is offline; verify this mapping in the local SDK.
   var tag=e.saveWithoutId(new net.minecraft.nbt.CompoundTag());
   return e.getOwner()==null&&!tag.contains("Owner");
 }
 private boolean eligible(Job j,ItemEntity e){
   return e.isAlive()&&!e.hasPickUpDelay()&&unrestricted(e)&&key(e).equals(j.item)
      &&j.actor.distanceToSqr(e)<=2.25&&j.actor.hasLineOfSight(e);
 }
 void tick(){
   tick++;
   for(Job j:List.copyOf(jobs.values()))if(!live(j)){jobs.remove(j.actor.getUUID());status.put(j.actor.getUUID(),"UNAVAILABLE");}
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
       var remainder=j.actor.inventory().insert(offered);
       int moved=requested-remainder.getCount();
       if(moved<=0){status.put(j.actor.getUUID(),"BLOCKED_INVENTORY");continue;}
       var left=source.copy();left.shrink(moved);
       if(left.isEmpty())e.discard();else e.setItem(left);
       int remaining=j.remaining-moved;
       if(remaining==0){jobs.remove(j.actor.getUUID());status.put(j.actor.getUUID(),"COMPLETED");}
       else{jobs.put(j.actor.getUUID(),new Job(j.actor,j.epoch,j.item,remaining));status.put(j.actor.getUUID(),"ACTIVE remaining="+remaining);}
     }catch(InterruptedException ex){Thread.currentThread().interrupt();}
      catch(ExecutionException|CancellationException ex){status.put(entry.getKey(),"PLANNER_ERROR");}
   }
   if(tick%4!=0||jobs.isEmpty())return;
   var active=List.copyOf(jobs.values());Job j=active.get(Math.floorMod(cursor++,active.size()));
   if(pending.containsKey(j.actor.getUUID())||!live(j))return;
   var drops=new ArrayList<PickupAdvisor.Drop>();
   int inspected=0;
   for(var e:j.actor.level().getEntitiesOfClass(ItemEntity.class,j.actor.getBoundingBox().inflate(1.5),x->x.isAlive()&&!x.hasPickUpDelay()&&key(x).equals(j.item))){
     if(inspected++>=32)break;
     if(!eligible(j,e))continue;
     drops.add(new PickupAdvisor.Drop(e.getUUID(),key(e),e.getItem().getCount(),j.actor.distanceToSqr(e)));
   }
   var q=new PickupAdvisor.Query(j.actor.getUUID(),j.epoch,tick,j.item,drops);
   try{pending.put(q.actor(),worker.submit(()->new Reply(q.actor(),q.epoch(),PickupAdvisor.choose(q))));}
   catch(RejectedExecutionException ignored){}
 }
 @Override public void close(){jobs.clear();pending.values().forEach(f->f.cancel(true));pending.clear();status.clear();}
}
