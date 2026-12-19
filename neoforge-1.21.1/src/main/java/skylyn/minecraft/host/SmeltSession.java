package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import skylyn.minecraft.core.*;
/** Owner-thread batch coordinator. Native furnace ticks independently. */
final class SmeltSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,BlockPos pos,FurnaceBlockEntity furnace,ResourceClaims.Claim claim,FacilityBatch batch,int count){}
 private final ResourceClaims claims=new ResourceClaims();
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
 private long tick;private int cursor;
 private String key(SkyLynMod.Actor a,BlockPos p){return a.level().dimension().location()+":"+p.asLong();}
 boolean reserved(SkyLynMod.Actor a,BlockPos p){return jobs.values().stream().anyMatch(j->j.claim.resource().equals(key(a,p)));}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?statuses.getOrDefault(a.getUUID(),"IDLE"):j.batch.state().name();}
 boolean assign(SkyLynMod.Actor a,BlockPos p,int count){
   stop(a);var f=FurnaceBackend.access(a,p);if(f==null||count<1||count>8)return false;
   var claim=claims.acquire(key(a,p),a.getUUID(),UUID.randomUUID(),tick,2400);
   if(claim.isEmpty())return false;
   var batch=new FacilityBatch(count,tick+2399);
   String result;
   try{result=FurnaceBackend.load(a,p,count);}catch(RuntimeException ex){result="TRANSFER_EFFECT_UNKNOWN";}
   batch.loaded(result.equals("LOADED_NOT_COOKED"));
   if(batch.state()!=FacilityBatch.State.WAIT_OUTPUT){claims.release(claim.get());statuses.put(a.getUUID(),result);return false;}
   a.present(ActionPresentation.SMELT,new net.minecraft.world.item.ItemStack(Items.RAW_IRON),p,14,true);jobs.put(a.getUUID(),new Job(a,p.immutable(),f,claim.get(),batch,count));return true;
 }
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){j.batch.cancel();claims.release(j.claim);statuses.put(a.getUUID(),"CANCELLED_MATERIALS_LEFT_IN_FURNACE");}}
 private void finish(Job j,String status){jobs.remove(j.actor.getUUID());claims.release(j.claim);statuses.put(j.actor.getUUID(),status);}
 void tick(){
   tick++;if(jobs.isEmpty())return;
   var list=List.copyOf(jobs.values());var j=list.get(Math.floorMod(cursor++,list.size()));
   try{
     var f=FurnaceBackend.access(j.actor,j.pos);
     if(f!=j.furnace||!claims.valid(j.claim,tick)){finish(j,"UNKNOWN_FACILITY_OR_AUTHORIZATION");return;}
     var output=f.getItem(2);
     if(!output.isEmpty()&&!output.is(Items.IRON_INGOT)){finish(j,"UNKNOWN_OUTPUT");return;}
     var input=f.getItem(0);
     if(!input.isEmpty()&&!input.is(Items.RAW_IRON)){finish(j,"UNKNOWN_INPUT");return;}
     if(input.getCount()+output.getCount()!=j.count){finish(j,"UNKNOWN_BATCH_CONTENTS");return;}
     j.batch.observe(output.getCount(),true,tick);
     if(j.batch.state()==FacilityBatch.State.UNKNOWN){finish(j,"UNKNOWN_BATCH");return;}
     if(j.batch.state()==FacilityBatch.State.READY){
       long before=j.actor.inventory().snapshot().count("minecraft:iron_ingot");
       String result=FurnaceBackend.collect(j.actor,j.pos);
       if(result.equals("INVENTORY_FULL"))return;
       long delta=j.actor.inventory().snapshot().count("minecraft:iron_ingot")-before;
       j.batch.collected(result.equals("COLLECTED "+j.count)&&delta==j.count?j.count:0);
       if(j.batch.state()==FacilityBatch.State.COMPLETE)j.actor.present(ActionPresentation.SMELT,j.actor.inventory().presentationStack("minecraft:iron_ingot"),j.pos,14,true);
       finish(j,j.batch.state().name());
     }
   }catch(RuntimeException ex){finish(j,"UNKNOWN_EXECUTION_EFFECT");}
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();}
}
