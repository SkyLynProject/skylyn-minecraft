package skylyn.minecraft.host;
import java.util.*;
import skylyn.minecraft.core.Runtime;
import skylyn.minecraft.core.MovePlanner;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Server-thread-owned experimental L2/L4 bridge. Flat, loaded terrain only. */
final class MoveSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor, Runtime.Lease lease, BlockPos target) {}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Runtime runtime=new Runtime(4,64,MovePlanner::plan);
 private long tick;
 void assign(SkyLynMod.Actor actor,BlockPos target){
   stop(actor);
   var lease=runtime.authorize(actor.getUUID(),UUID.randomUUID(),1);
   jobs.put(actor.getUUID(),new Job(actor,lease,target.immutable()));
 }
 void stop(SkyLynMod.Actor actor){
   jobs.remove(actor.getUUID());runtime.revoke(actor.getUUID());
   actor.getNavigation().stop();actor.getMoveControl().setWantedPosition(actor.getX(),actor.getY(),actor.getZ(),0);
 }
 private boolean live(Job j){
   return j.actor.isAlive()&&!j.actor.isRemoved()&&j.actor.level() instanceof ServerLevel level
     &&level.getEntity(j.actor.getUUID())==j.actor;
 }
 private boolean arrived(Job j){
   return j.actor.blockPosition().equals(j.target);
 }
 void tick(MinecraftServer server){
   tick++;
   for(Job j:List.copyOf(jobs.values())){
     if(!live(j)||arrived(j)){stop(j.actor);continue;}
     if(tick%4==0){
       BlockPos p=j.actor.blockPosition();
       runtime.offer(new Runtime.Observation(j.lease,tick,p.getX(),p.getY(),p.getZ(),j.actor.onGround(),j.target.getX(),j.target.getY(),j.target.getZ()));
     }
   }
   runtime.drain(tick,16,2_000_000,new Runtime.Host(){
     public boolean valid(Runtime.Intent i){
       Job j=jobs.get(i.lease().actor());
       if(j==null||!j.lease.equals(i.lease())||!live(j)||arrived(j))return false;
       BlockPos p=j.actor.blockPosition();
       return p.getY()==j.target.getY()&&i.dx()==Integer.compare(j.target.getX(),p.getX())&&i.dz()==Integer.compare(j.target.getZ(),p.getZ())&&j.actor.onGround();
     }
     public Runtime.Result submit(Runtime.Intent i){
       Job j=jobs.get(i.lease().actor());var a=j.actor;
       BlockPos p=a.blockPosition().offset(i.dx(),0,i.dz());
       ServerLevel level=(ServerLevel)a.level();
       if(!level.hasChunkAt(p)||!level.getWorldBorder().isWithinBounds(p)
         ||!level.getBlockState(p).isAir()||!level.getBlockState(p.above()).isAir()
         ||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),net.minecraft.core.Direction.UP))
         return Runtime.Result.REJECTED;
       Vec3 dest=Vec3.atBottomCenterOf(p);
       // Native collision and physics remain on server thread. No synchronous A*.
       a.getMoveControl().setWantedPosition(dest.x,dest.y,dest.z,1.0);
       return Runtime.Result.SUBMITTED;
     }
   },(i,result)->{});
 }
 @Override public void close(){for(Job j:List.copyOf(jobs.values()))stop(j.actor);runtime.close();}
}
