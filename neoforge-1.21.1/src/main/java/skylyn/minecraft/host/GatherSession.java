package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import skylyn.minecraft.core.GatherFlow;
/** Local, explicitly authorized oak-log objective. No hidden terrain or arbitrary resource inference. */
final class GatherSession implements AutoCloseable {
 private static final String LOG="minecraft:oak_log";
 private static final class Job {
   final SkyLynMod.Actor a;final ServerLevel level;final BlockPos origin,station;final GatherFlow flow;
   final int logs;final String item;int scan;BlockPos target;long pickupStart;
   Job(SkyLynMod.Actor a,ServerLevel l,BlockPos station,int logs,long tick,String item){
     this.a=a;level=l;origin=a.blockPosition();this.station=station;this.logs=logs;this.item=item;
     flow=new GatherFlow(station==null?logs:1,tick);
   }
 }
 private final MoveSession move;private final MiningSession mine;private final PickupSession pickup;private final ProductionSession production;
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();private final Map<UUID,String> statuses=new HashMap<>();
 private long tick;private int cursor;
 GatherSession(MoveSession m,MiningSession n,PickupSession p,ProductionSession c){move=m;mine=n;pickup=p;production=c;}
 boolean assign(SkyLynMod.Actor a,BlockPos station,int logs){
   return assign(a,station,logs,LOG);
 }
 boolean assign(SkyLynMod.Actor a,BlockPos station,int logs,String item){
   if(!skylyn.minecraft.core.AcquisitionRules.supported(item)||logs<1||logs>64||station!=null&&!item.equals(LOG))return false;
   stop(a);if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||!a.onGround())return false;
   if(station!=null&&!CraftBackend.station(a,l,station))return false;
   jobs.put(a.getUUID(),new Job(a,l,station,logs,tick,item));return true;
 }
 void stop(SkyLynMod.Actor a){
   var j=jobs.remove(a.getUUID());if(j!=null){j.flow.cancel();halt(a);statuses.put(a.getUUID(),"CANCELLED");}
 }
 private void halt(SkyLynMod.Actor a){move.stop(a);mine.stop(a);pickup.stop(a);production.stop(a);}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?statuses.getOrDefault(a.getUUID(),"IDLE"):j.flow.phase().name();}
 private boolean live(Job j){return j.a.isAlive()&&!j.a.isRemoved()&&j.a.level()==j.level&&j.level.getEntity(j.a.getUUID())==j.a;}
 private boolean visible(Job j,BlockPos p){
   var from=j.a.blockPosition();
   for(int x=Math.min(from.getX(),p.getX())>>4;x<=(Math.max(from.getX(),p.getX())>>4);x++)for(int z=Math.min(from.getZ(),p.getZ())>>4;z<=(Math.max(from.getZ(),p.getZ())>>4);z++)if(!j.level.hasChunkAt(new BlockPos(x*16,p.getY(),z*16)))return false;
   var hit=j.level.clip(new net.minecraft.world.level.ClipContext(j.a.getEyePosition(),Vec3.atCenterOf(p),net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,j.a));
   return hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&hit.getBlockPos().equals(p);
 }
 private boolean walkable(Job j,BlockPos p){return j.level.hasChunkAt(p)&&j.level.getWorldBorder().isWithinBounds(p)&&j.level.getBlockState(p).isAir()&&j.level.getBlockState(p.above()).isAir()&&j.level.getBlockState(p.below()).isFaceSturdy(j.level,p.below(),net.minecraft.core.Direction.UP);}
 private void phase(Job j,GatherFlow.Phase p){j.flow.advance(j.flow.revision(),p,tick);}
 private void find(Job j){
   if(j.a.inventory().snapshot().count(j.item)>=j.logs){
     if(j.station==null){j.flow.observe(j.a.inventory().snapshot().count(j.item));return;}
     if(production.assign(j.a,j.station,"minecraft:wooden_pickaxe",1))phase(j,GatherFlow.Phase.PRODUCE);else j.flow.block();return;
   }
   // Fixed bounded local scan, one horizontal layer; only line-of-sight targets admitted.
   for(int n=0;n<48&&j.scan<17*17*3;n++){
     int index=j.scan++;
     var p=j.origin.offset(index%17-8,index/289-1,(index/17)%17-8);
     if(!j.level.hasChunkAt(p)||!j.level.getWorldBorder().isWithinBounds(p)||!skylyn.minecraft.core.AcquisitionRules.matches(j.item,net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(j.level.getBlockState(p).getBlock()).toString())||!visible(j,p))continue;
     j.target=p;
     if(mine.assign(j.a,p)){phase(j,GatherFlow.Phase.MINE);return;}
     if(j.station!=null)continue;
     for(var d:List.of(net.minecraft.core.Direction.NORTH,net.minecraft.core.Direction.SOUTH,net.minecraft.core.Direction.WEST,net.minecraft.core.Direction.EAST)){
       var dest=p.relative(d);
       if(MoveSession.supported(j.a.blockPosition(),dest)&&walkable(j,dest)&& !dest.equals(j.a.blockPosition())){
         move.assign(j.a,dest);phase(j,GatherFlow.Phase.APPROACH);return;
       }
     }
   }
   if(j.scan>=17*17*3)j.flow.block();
 }
 void tick(){
   tick++;if(jobs.isEmpty())return;
   var list=List.copyOf(jobs.values());var j=list.get(Math.floorMod(cursor++,list.size()));var id=j.a.getUUID();
   if(!live(j))j.flow.block();
   j.flow.checkTimeout(tick);
   if(!j.flow.terminal()){
     j.flow.observe(j.a.inventory().snapshot().count(j.station==null?j.item:"minecraft:wooden_pickaxe"));
     if(j.flow.terminal()){halt(j.a);jobs.remove(id);statuses.put(id,j.flow.phase().name());return;}
     switch(j.flow.phase()){
       case FIND -> find(j);
       case APPROACH -> {if(!move.active(j.a)){if(move.status(j.a).equals("ARRIVED")&&mine.assign(j.a,j.target))phase(j,GatherFlow.Phase.MINE);else phase(j,GatherFlow.Phase.FIND);}}
       case MINE -> {
         String s=mine.status(j.a);
         if(s.equals("BLOCK_REMOVED_LOOT_UNVERIFIED")){pickup.assign(j.a,j.item,1);j.pickupStart=tick;phase(j,GatherFlow.Phase.PICKUP);}
         else if(!s.equals("PLANNING")&&!s.startsWith("MINING"))j.flow.block();
       }
       case PICKUP -> {
         String s=pickup.status(j.a);
         if(s.equals("COMPLETED")){j.scan=0;phase(j,GatherFlow.Phase.FIND);}
         else if(tick-j.pickupStart>160||s.equals("BLOCKED_INVENTORY"))j.flow.block();
       }
       case PRODUCE -> {
         String s=production.status(j.a);
         if(s.startsWith("BLOCKED")||s.startsWith("ERROR")||s.equals("NOT_FOUND")||s.equals("BUDGET_EXHAUSTED")||s.equals("STATION_INVALID"))j.flow.block();
       }
       default -> {}
     }
   }
   if(j.flow.terminal()){halt(j.a);jobs.remove(id);statuses.put(id,j.flow.phase().name());}
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.a);statuses.clear();}
}
