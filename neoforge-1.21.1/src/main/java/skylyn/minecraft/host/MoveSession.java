package skylyn.minecraft.host;

import skylyn.minecraft.core.ProjectileAdvisor;
import net.minecraft.world.entity.projectile.AbstractArrow;
import java.util.*;
import java.util.concurrent.*;
import skylyn.minecraft.core.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;

/** Owner-thread movement coordinator; workers receive immutable voxel evidence only. */
final class MoveSession implements AutoCloseable {
 private static final int SCAN_BUDGET=192, SEARCH_BUDGET=12000, SENSOR_RADIUS=8, MAX_MEMORY_CELLS=16384, MAX_VISIBLE_HOSTILES=32, MAX_PROJECTILE_CANDIDATES=32;
 private static final int BASE_THREAT_RADIUS=4, LOW_HEALTH_THREAT_RADIUS=6;
 private static final double MAX_APPROACH_DISTANCE_SQR=64.0;
 private static final int[][] APPROACH_OFFSETS={{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{-1,1},{1,-1},{1,1}};
 private static final int[][] RETREAT_OFFSETS={{-7,0},{-6,-3},{-5,-5},{-3,-6},{0,-7},{3,-6},{5,-5},{6,-3},{7,0},{6,3},{5,5},{3,6},{0,7},{-3,6},{-5,5},{-6,3}};
 private static final long MEMORY_TTL=600;
 private record VoxelObservation(boolean air,boolean standing,boolean hazardous,long observedAt){}
 private record ThreatObservation(List<BlockPos> hostiles,boolean saturated){ThreatObservation{hostiles=List.copyOf(hostiles);}}
 record VisibleThreatCount(int count,boolean saturated){}
 record ProjectileThreatCount(int count,boolean saturated){}
 private enum EdgeCheck { CLEAR, BLOCKED, THREAT_DENSITY_LIMIT }
 private static final class Job {
 final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos target;final UUID ignoredThreat;final long deadline;
 Scan scan;Future<VoxelSearch.Answer> future;BlockPos origin,stepOrigin,step;long stepDeadline,waitSince=-1;String reservedCell;int uninterruptedTransitions,peerWaits,driveTicks,waitTicks;double traveled;Vec3 lastPosition;boolean shortcutChecked;
 final ArrayDeque<Cell> route=new ArrayDeque<>();final LinkedHashMap<Cell,VoxelObservation> memory=new LinkedHashMap<>();final Set<Cell> visitedWaypoints=new HashSet<>();Cell pendingWaypoint;int failures;
 Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,UUID ignored,long t){actor=a;level=l;target=p.immutable();ignoredThreat=ignored;deadline=t+2400;}
 }
 private static final class Scan {
 final BlockPos origin;final int x,y,z,w,h,d;int index;
 final Set<Cell> observed=new HashSet<>(),air=new HashSet<>(),standing=new HashSet<>(),hazardous=new HashSet<>(),standingChecked=new HashSet<>();
 Scan(BlockPos a){origin=a.immutable();x=a.getX()-SENSOR_RADIUS;y=a.getY()-2;z=a.getZ()-SENSOR_RADIUS;
 w=SENSOR_RADIUS*2+1;h=6;d=SENSOR_RADIUS*2+1;}
 int size(){return w*h*d;}
 }
 private final ExecutorService worker;private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();private final ContinuousRoute.Reservations transit=new ContinuousRoute.Reservations();private long tick;private int cursor;
 MoveSession(ThreadPoolExecutor pool){worker=pool;}
 static boolean supported(BlockPos a,BlockPos b){return a.distSqr(b)<=1024&&Math.abs(a.getY()-b.getY())<=8;}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return active(a)?"ACTIVE":statuses.getOrDefault(a.getUUID(),"IDLE");}
 String diagnostic(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?status(a):
    "target="+j.target.toShortString()+" phase="+(j.step!=null?"DRIVE":j.waitSince>=0?"PEER_WAIT":j.future!=null?"SEARCH":j.route.isEmpty()?"OBSERVE":"ROUTE")+" edges="+j.route.size()+" continuous="+j.uninterruptedTransitions+" retries="+j.failures+" peer_waits="+j.peerWaits;}
 private static Cell cell(BlockPos p){return new Cell(p.getX(),p.getY(),p.getZ());}
 private static BlockPos pos(Cell c){return new BlockPos(c.x(),c.y(),c.z());}
 private static boolean known(ServerLevel l,BlockPos p){return !l.isOutsideBuildHeight(p)&&l.hasChunkAt(p)&&l.getWorldBorder().isWithinBounds(p);}
 // Air in the voxel solver means body clearance, not a literal air block.
 private static boolean clearBody(ServerLevel l,BlockPos p,BlockState state){
   return state.isAir()||state.getFluidState().isEmpty()&&state.getCollisionShape(l,p).isEmpty();
 }
 private static boolean air(ServerLevel l,BlockPos p){return known(l,p)&&clearBody(l,p,l.getBlockState(p));}
 private static boolean hazardous(BlockState state){
   return state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
       ||state.is(net.minecraft.world.level.block.Blocks.CACTUS)
       ||state.is(net.minecraft.world.level.block.Blocks.CAMPFIRE)
       ||state.is(net.minecraft.world.level.block.Blocks.SOUL_CAMPFIRE)
       ||state.is(net.minecraft.world.level.block.Blocks.FIRE)
       ||state.is(net.minecraft.world.level.block.Blocks.SOUL_FIRE)
       ||state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
       ||state.is(net.minecraft.world.level.block.Blocks.WITHER_ROSE)
       ||state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
       ||state.getFluidState().is(FluidTags.LAVA)||state.getFluidState().is(FluidTags.WATER);
 }
 private static boolean visibleCell(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
   if(!known(l,p))return false;
   var hit=l.clip(new net.minecraft.world.level.ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,a));
   return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS
       ||hit instanceof net.minecraft.world.phys.BlockHitResult block&&block.getBlockPos().equals(p);
 }
 private static boolean occupiable(ServerLevel l,BlockPos p){return air(l,p)&&air(l,p.above())&&known(l,p.below())
     &&!l.getBlockState(p.below()).is(net.minecraft.world.level.block.Blocks.FARMLAND)&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP);}
 static boolean stand(ServerLevel l,BlockPos p){return occupiable(l,p)&&!hazardous(l.getBlockState(p))
     &&!hazardous(l.getBlockState(p.above()))&&!hazardous(l.getBlockState(p.below()));}
 private static ThreatObservation observeHostiles(ServerLevel level,SkyLynMod.Actor actor,UUID ignoredThreat){
   var candidates=level.getEntitiesOfClass(Mob.class,actor.getBoundingBox().inflate(SENSOR_RADIUS),mob->mob.isAlive()&&mob instanceof Enemy
       &&(ignoredThreat==null||!mob.getUUID().equals(ignoredThreat)));
   if(candidates.size()>MAX_VISIBLE_HOSTILES)return new ThreatObservation(List.of(),true);
   var visible=new ArrayList<BlockPos>();
   for(var mob:candidates){
     if(actor.distanceToSqr(mob)>SENSOR_RADIUS*SENSOR_RADIUS||!actor.hasLineOfSight(mob))continue;
     visible.add(mob.blockPosition().immutable());
   }
   return new ThreatObservation(visible,false);
 }
 VisibleThreatCount visibleThreats(SkyLynMod.Actor actor,UUID ignoredThreat){
   if(!(actor.level() instanceof ServerLevel level))return new VisibleThreatCount(0,true);
   var observed=observeHostiles(level,actor,ignoredThreat);
   return new VisibleThreatCount(observed.hostiles().size(),observed.saturated());
 }
 ProjectileThreatCount incomingProjectiles(SkyLynMod.Actor actor){
   if(!(actor.level() instanceof ServerLevel level))return new ProjectileThreatCount(0,true);
   var candidates=level.getEntitiesOfClass(Projectile.class,actor.getBoundingBox().inflate(SENSOR_RADIUS),
       projectile->projectile.isAlive()&&projectile.getOwner()!=actor);
   if(candidates.size()>MAX_PROJECTILE_CANDIDATES)return new ProjectileThreatCount(0,true);
   int count=0;
   for(var projectile:candidates){
     if(actor.distanceToSqr(projectile)>SENSOR_RADIUS*SENSOR_RADIUS||!actor.hasLineOfSight(projectile))continue;
     var velocity=projectile.getDeltaMovement();
     if(velocity.lengthSqr()<=1.0E-4||velocity.dot(actor.getEyePosition().subtract(projectile.position()))<=0.0)continue;
     // Only known arrow-like projectiles use the short linear estimate.
     // Unknown estimates and other projectile mechanisms retain the directional fallback.
     if(projectile instanceof AbstractArrow && velocity.dot(actor.getBoundingBox().getCenter().subtract(projectile.getBoundingBox().getCenter()))/velocity.lengthSqr()<=5.0){
       var estimate=ProjectileAdvisor.estimate(projectileBounds(projectile.getBoundingBox()),
           new ProjectileAdvisor.Vec(velocity.x,velocity.y,velocity.z),
           projectileBounds(actor.getBoundingBox()),5.0,0.75);
       if(estimate.kind()==ProjectileAdvisor.Kind.NO_LINEAR_CONTACT)continue;
     }
     count++;
   }
   return new ProjectileThreatCount(count,false);
 }
 private static ProjectileAdvisor.Bounds projectileBounds(net.minecraft.world.phys.AABB box){
   return new ProjectileAdvisor.Bounds(new ProjectileAdvisor.Vec(box.minX,box.minY,box.minZ),
       new ProjectileAdvisor.Vec(box.maxX,box.maxY,box.maxZ));
 }
 private static int threatRadius(SkyLynMod.Actor actor){return actor.getHealth()<=actor.getMaxHealth()*0.35f?LOW_HEALTH_THREAT_RADIUS:BASE_THREAT_RADIUS;}
 private static List<VoxelTerrain.ThreatSource> threatSources(List<BlockPos> hostiles,SkyLynMod.Actor actor){
   int radius=threatRadius(actor);var sources=new ArrayList<VoxelTerrain.ThreatSource>();
   for(var hostile:hostiles)sources.add(new VoxelTerrain.ThreatSource(cell(hostile),radius));
   return List.copyOf(sources);
 }
 private static BlockPos sourcePos(VoxelTerrain.ThreatSource source){return pos(source.position());}
 private static boolean insideThreat(BlockPos p,VoxelTerrain.ThreatSource threat){
   var source=sourcePos(threat);int dx=p.getX()-source.getX(),dy=p.getY()-source.getY(),dz=p.getZ()-source.getZ();
   return Math.abs(dy)<=1&&dx*dx+dz*dz<=threat.radius()*threat.radius();
 }
 private static long threatDistance(BlockPos p,VoxelTerrain.ThreatSource threat){
   var source=sourcePos(threat);
   long dx=p.getX()-source.getX(),dy=p.getY()-source.getY(),dz=p.getZ()-source.getZ();return dx*dx+dz*dz+4L*dy*dy;
 }
 private static boolean threatSafeEdge(BlockPos from,BlockPos to,List<VoxelTerrain.ThreatSource> sources){
   boolean fromThreatened=false,toThreatened=false,movingAway=false;
   for(var source:sources){
     fromThreatened|=insideThreat(from,source);toThreatened|=insideThreat(to,source);
     long before=threatDistance(from,source),after=threatDistance(to,source);
     if(after<before)return false;if(after>before)movingAway=true;
   }
   return !toThreatened||fromThreatened&&movingAway;
 }
 private static boolean outsideThreats(BlockPos candidate,List<VoxelTerrain.ThreatSource> sources){
   for(var source:sources)if(insideThreat(candidate,source))return false;
   return true;
 }
 private static boolean geometry(ServerLevel l,BlockPos a,BlockPos b,SkyLynMod.Actor actor){
 int dy=b.getY()-a.getY();boolean source=a.equals(actor.blockPosition())||occupiable(l,a);
 return Math.abs(a.getX()-b.getX())+Math.abs(a.getZ()-b.getZ())==1&&Math.abs(dy)<=1&&source&&stand(l,b)&&(dy==0||air(l,(dy>0?a:b).above(2)));
 }
 private static EdgeCheck edge(ServerLevel l,BlockPos a,BlockPos b,SkyLynMod.Actor actor,UUID ignoredThreat){
 if(!geometry(l,a,b,actor))return EdgeCheck.BLOCKED;
 var threats=observeHostiles(l,actor,ignoredThreat);if(threats.saturated())return EdgeCheck.THREAT_DENSITY_LIMIT;
 return threatSafeEdge(a,b,threatSources(threats.hostiles(),actor))?EdgeCheck.CLEAR:EdgeCheck.BLOCKED;
 }
 private String transitKey(Job j,BlockPos p){return j.level.dimension().location()+":"+p.asLong();}
 private boolean peerBlocked(Job j,BlockPos p){
   return !transit.free(transitKey(j,p),j.actor.getUUID(),tick)||
       !j.level.getEntitiesOfClass(SkyLynMod.Actor.class,new net.minecraft.world.phys.AABB(p),a->a!=j.actor&&a.isAlive()).isEmpty();
 }
 private void releaseStep(Job j){if(j.reservedCell!=null){transit.release(j.reservedCell,j.actor.getUUID());j.reservedCell=null;}}
 /** L0 fast path for directly visible level terrain. Every candidate edge is still checked at L4. */
 private boolean shortcut(Job j){
   if(j.shortcutChecked||!j.actor.onGround())return false;j.shortcutChecked=true;
   var start=cell(j.actor.blockPosition());var goal=cell(j.target);
   var seen=observeHostiles(j.level,j.actor,j.ignoredThreat);if(seen.saturated())return false;
   var threats=threatSources(seen.hostiles(),j.actor);
   List<Cell> best=List.of();
   for(boolean xFirst:new boolean[]{true,false}){
     var path=ContinuousRoute.prefix(start,goal,xFirst,7);
     var accepted=new ArrayList<Cell>();
     for(int i=1;i<path.size();i++){
       var a=pos(path.get(i-1));var b=pos(path.get(i));
       if(!geometry(j.level,a,b,j.actor)||!visibleCell(j.actor,j.level,b)||!visibleCell(j.actor,j.level,b.above())||!threatSafeEdge(a,b,threats)||peerBlocked(j,b)||j.visitedWaypoints.contains(path.get(i)))break;
       accepted.add(path.get(i));
     }
     if(accepted.size()>best.size())best=List.copyOf(accepted);
   }
   if(best.isEmpty()||best.size()<2&&!best.get(0).equals(goal))return false;
   j.route.addAll(best);
   var endpoint=best.get(best.size()-1);if(!endpoint.equals(goal))j.pendingWaypoint=endpoint;
   return true;
 }
 boolean destinationAvailable(SkyLynMod.Actor a,BlockPos p){
   if(!(a.level() instanceof ServerLevel l))return false;
   if(!transit.free(l.dimension().location()+":"+p.asLong(),a.getUUID(),tick))return false;
   for(var j:jobs.values())if(j.actor!=a&&j.level==l&&j.target.equals(p))return false;
   return l.getEntitiesOfClass(SkyLynMod.Actor.class,new net.minecraft.world.phys.AABB(p),peer->peer!=a&&peer.isAlive()).isEmpty();
 }
 /** Issue the next already accepted edge immediately; sensing is never a per-step barrier. */
 private boolean beginNext(Job j){
   if(j.route.isEmpty()||!j.actor.onGround())return false;
   var from=j.actor.blockPosition();var next=pos(j.route.peekFirst());
   var checked=edge(j.level,from,next,j.actor,j.ignoredThreat);
   if(checked==EdgeCheck.THREAT_DENSITY_LIMIT){finish(j,"THREAT_DENSITY_LIMIT");return false;}
   if(checked!=EdgeCheck.CLEAR){retry(j);return false;}
   String key=transitKey(j,next);
   if(peerBlocked(j,next)||!transit.acquire(key,j.actor.getUUID(),tick,tick+65)){
     if(j.waitSince<0){j.waitSince=tick;j.peerWaits++;halt(j.actor);}
     if(tick-j.waitSince>=20)retry(j);
     return false;
   }
   j.waitSince=-1;j.reservedCell=key;j.route.removeFirst();j.stepOrigin=from.immutable();j.step=next;j.stepDeadline=tick+60;
   var v=Vec3.atBottomCenterOf(next);j.actor.getMoveControl().setWantedPosition(v.x,v.y,v.z,1.10);
   if(next.getY()>from.getY())j.actor.getJumpControl().jump();
   return true;
 }
 private boolean start(SkyLynMod.Actor actor,ServerLevel level,BlockPos target,UUID ignoredThreat){
   if(!supported(actor.blockPosition(),target)){statuses.put(actor.getUUID(),"UNSUPPORTED_RANGE");return false;}
   jobs.put(actor.getUUID(),new Job(actor,level,target,ignoredThreat,tick));statuses.put(actor.getUUID(),"ACTIVE");return true;
 }
 /** Start only when no other movement owns this actor. Opaque handle prevents cancelling replacement jobs. */
 Optional<Object> approachDrop(SkyLynMod.Actor actor,net.minecraft.world.entity.item.ItemEntity drop){
   if(active(actor)||!(actor.level() instanceof ServerLevel level)||drop.level()!=level||!drop.isAlive()||!actor.hasLineOfSight(drop)||actor.distanceToSqr(drop)>64)return Optional.empty();
   var threats=observeHostiles(level,actor,null);if(threats.saturated())return Optional.empty();
   var sources=threatSources(threats.hostiles(),actor);
   BlockPos best=null;double cost=Double.POSITIVE_INFINITY;
   for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)for(int dy=-1;dy<=1;dy++){
     var q=drop.blockPosition().offset(dx,dy,dz);
     if(!supported(actor.blockPosition(),q)||!stand(level,q)||!visibleCell(actor,level,q)||!outsideThreats(q,sources))continue;
     double x=q.getX()+.5-drop.getX(),y=q.getY()-drop.getY(),z=q.getZ()+.5-drop.getZ();
     if(x*x+y*y+z*z>2.25)continue;
     double d=actor.blockPosition().distSqr(q);
     if(d<cost){cost=d;best=q;}
   }
   if(best==null||!start(actor,level,best,null))return Optional.empty();
   return Optional.of(jobs.get(actor.getUUID()));
 }
 Optional<Object> retreatOwned(SkyLynMod.Actor actor,boolean projectile){
   if(active(actor))return Optional.empty();
   boolean started=projectile?assignProjectileRetreat(actor):assignRetreat(actor);
   return started?Optional.ofNullable(jobs.get(actor.getUUID())):Optional.empty();
 }
 boolean owns(SkyLynMod.Actor actor,Object handle){return jobs.get(actor.getUUID())==handle;}
 void stopOwned(SkyLynMod.Actor actor,Object handle){if(owns(actor,handle))stop(actor);}
 void assign(SkyLynMod.Actor actor,BlockPos target){
   stop(actor);
   if(actor.level() instanceof ServerLevel level)start(actor,level,target,null);else statuses.put(actor.getUUID(),"UNSUPPORTED_RANGE");
 }
 boolean assignApproach(SkyLynMod.Actor actor,Mob target){
   stop(actor);
   if(!(actor.level() instanceof ServerLevel level)||target.level()!=level||!target.isAlive()||!(target instanceof Enemy)
       ||actor.distanceToSqr(target)>MAX_APPROACH_DISTANCE_SQR||!actor.hasLineOfSight(target)){
     statuses.put(actor.getUUID(),"APPROACH_TARGET_UNAVAILABLE");return false;
   }
   var observed=observeHostiles(level,actor,target.getUUID());
   if(observed.saturated()){statuses.put(actor.getUUID(),"APPROACH_THREAT_DENSITY_LIMIT");return false;}
   var threats=threatSources(observed.hostiles(),actor);var origin=actor.blockPosition();var targetPos=target.blockPosition();
   BlockPos best=null;double bestTravel=Double.POSITIVE_INFINITY;double bestTargetDistance=Double.MAX_VALUE;
   for(var offset:APPROACH_OFFSETS)for(int dy=-1;dy<=1;dy++){
     var candidate=targetPos.offset(offset[0],dy,offset[1]);
     if(candidate.equals(origin)||!supported(origin,candidate)||!known(level,candidate)||!stand(level,candidate)
         ||!visibleCell(actor,level,candidate)||!outsideThreats(candidate,threats))continue;
     double travel=origin.distSqr(candidate);double dx=candidate.getX()+0.5-target.getX(),deltaY=candidate.getY()-target.getY(),dz=candidate.getZ()+0.5-target.getZ();
     double targetDistance=dx*dx+deltaY*deltaY+dz*dz;
     if(targetDistance<bestTargetDistance||targetDistance==bestTargetDistance&&travel<bestTravel){
       best=candidate.immutable();bestTravel=travel;bestTargetDistance=targetDistance;
     }
   }
   if(best==null){statuses.put(actor.getUUID(),"APPROACH_POSITION_UNAVAILABLE");return false;}
   return start(actor,level,best,target.getUUID());
 }
 boolean assignProjectileRetreat(SkyLynMod.Actor actor){
   stop(actor);
   if(!(actor.level() instanceof ServerLevel level)||!actor.onGround()){
     statuses.put(actor.getUUID(),"PROJECTILE_ESCAPE_UNAVAILABLE");return false;
   }
   var observed=observeHostiles(level,actor,null);
   if(observed.saturated()){statuses.put(actor.getUUID(),"THREAT_DENSITY_LIMIT");return false;}
   var candidates=level.getEntitiesOfClass(Projectile.class,actor.getBoundingBox().inflate(SENSOR_RADIUS),
       projectile->projectile.isAlive()&&projectile.getOwner()!=actor);
   if(candidates.size()>MAX_PROJECTILE_CANDIDATES){statuses.put(actor.getUUID(),"PROJECTILE_DENSITY_LIMIT");return false;}
   var flights=new ArrayList<EvasionAdvisor.Flight>();
   for(var projectile:candidates){
     if(actor.distanceToSqr(projectile)>SENSOR_RADIUS*SENSOR_RADIUS||!actor.hasLineOfSight(projectile))continue;
     var v=projectile.getDeltaMovement();
     if(v.lengthSqr()<=1.0E-4)continue;
     flights.add(new EvasionAdvisor.Flight(projectileBounds(projectile.getBoundingBox()),
         new ProjectileAdvisor.Vec(v.x,v.y,v.z)));
   }
   var bounds=projectileBounds(actor.getBoundingBox());
   var before=EvasionAdvisor.exposure(bounds,flights,5.0,0.75);
   var origin=actor.blockPosition();var threats=threatSources(observed.hostiles(),actor);
   BlockPos best=null;int bestExposure=Integer.MAX_VALUE;double bestTravel=Double.POSITIVE_INFINITY;
   for(var offset:APPROACH_OFFSETS){
     var candidate=origin.offset(offset[0],0,offset[1]);
     if(!known(level,candidate)||!stand(level,candidate)||!visibleCell(actor,level,candidate)
         ||!threatSafeEdge(origin,candidate,threats)||!outsideThreats(candidate,threats))continue;
     // Cardinal neighbors only; do not propose diagonal corner cutting.
     if(Math.abs(offset[0])+Math.abs(offset[1])!=1)continue;
     double dx=candidate.getX()+0.5-actor.getX(),dz=candidate.getZ()+0.5-actor.getZ();
     var shifted=EvasionAdvisor.translate(bounds,new ProjectileAdvisor.Vec(dx,0,dz));
     var after=EvasionAdvisor.exposure(shifted,flights,5.0,0.75);
     double travel=dx*dx+dz*dz;
     if(EvasionAdvisor.improves(before,after)&&(after.possible()<bestExposure
         ||after.possible()==bestExposure&&travel<bestTravel)){
       best=candidate.immutable();bestExposure=after.possible();bestTravel=travel;
     }
   }
   if(best==null){statuses.put(actor.getUUID(),"PROJECTILE_ESCAPE_UNAVAILABLE");return false;}
   assign(actor,best);return active(actor);
 }
 boolean assignRetreat(SkyLynMod.Actor actor){
   stop(actor);
   if(!(actor.level() instanceof ServerLevel level)){statuses.put(actor.getUUID(),"RETREAT_TARGET_UNAVAILABLE");return false;}
   var observed=observeHostiles(level,actor,null);
   if(observed.saturated()||observed.hostiles().isEmpty()){statuses.put(actor.getUUID(),"RETREAT_TARGET_UNAVAILABLE");return false;}
   var threats=threatSources(observed.hostiles(),actor);var origin=actor.blockPosition();BlockPos best=null;double bestTravel=Double.POSITIVE_INFINITY,bestClearance=-1;
   for(var offset:RETREAT_OFFSETS)for(int dy=-1;dy<=1;dy++){
     var candidate=origin.offset(offset[0],dy,offset[1]);
     if(!supported(origin,candidate)||!known(level,candidate)||!stand(level,candidate)||!visibleCell(actor,level,candidate)
         ||!threatSafeEdge(origin,candidate,threats))continue;
     boolean outsideAll=true;long clearance=Long.MAX_VALUE;
     for(var threat:threats){if(insideThreat(candidate,threat)){outsideAll=false;break;}clearance=Math.min(clearance,threatDistance(candidate,threat));}
     if(!outsideAll)continue;
     double travel=origin.distSqr(candidate);
     if(travel<bestTravel||travel==bestTravel&&clearance>bestClearance){best=candidate.immutable();bestTravel=travel;bestClearance=clearance;}
   }
   if(best==null){statuses.put(actor.getUUID(),"RETREAT_TARGET_UNAVAILABLE");return false;}
   assign(actor,best);
   return active(actor);
 }
 private void halt(SkyLynMod.Actor a){a.getNavigation().stop();a.getMoveControl().setWantedPosition(a.getX(),a.getY(),a.getZ(),0);}
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){releaseStep(j);if(j.future!=null)j.future.cancel(true);}halt(a);statuses.put(a.getUUID(),"STOPPED");}
 private void finish(Job j,String s){
   SkyLynMod.LOG.info("SKYLYN_MOVE actor="+j.actor.getUUID()+" target="+j.target.toShortString()+" result="+s+" continuous="+j.uninterruptedTransitions+" retries="+j.failures+" peer_waits="+j.peerWaits+" drive_ticks="+j.driveTicks+" wait_ticks="+j.waitTicks+" distance="+Math.round(j.traveled*100)/100.0);
   stop(j.actor);statuses.put(j.actor.getUUID(),s);
 }
 private boolean live(Job j){return j.actor.isAlive()&&!j.actor.isRemoved()&&j.actor.level()==j.level&&j.level.getEntity(j.actor.getUUID())==j.actor;}
 private boolean centered(Job j,BlockPos p){var a=j.actor;return a.onGround()&&a.blockPosition().equals(p)&&Math.abs(a.getX()-p.getX()-.5)<.3&&Math.abs(a.getZ()-p.getZ()-.5)<.3;}
 private void retry(Job j){halt(j.actor);releaseStep(j);j.step=null;j.route.clear();j.pendingWaypoint=null;j.scan=null;j.waitSince=-1;j.shortcutChecked=false;if(j.future!=null){j.future.cancel(true);j.future=null;}if(++j.failures>=4)finish(j,"BLOCKED_RETRY_LIMIT");}
 private void capture(Job j){
 var p=j.actor.blockPosition();if(!j.actor.onGround())return;
 if(!supported(p,j.target)){finish(j,"OUT_OF_RANGE");return;}
 if(j.scan==null||!j.scan.origin.equals(p))j.scan=new Scan(p);
 var s=j.scan;
 for(int n=0;n<SCAN_BUDGET&&s.index<s.size();n++,s.index++){
 int i=s.index;var q=new BlockPos(s.x+i%s.w,s.y+(i/s.w)%s.h,s.z+i/(s.w*s.h));
 int dx=q.getX()-p.getX(),dy=q.getY()-p.getY(),dz=q.getZ()-p.getZ();
 if(dx*dx+dy*dy+dz*dz>SENSOR_RADIUS*SENSOR_RADIUS)continue;
 if(visibleCell(j.actor,j.level,q)){
   var c=cell(q);s.observed.add(c);
   var state=j.level.getBlockState(q);
   if(clearBody(j.level,q,state))s.air.add(c);
   if(hazardous(state))s.hazardous.add(c);
 }
 }
 if(s.index<s.size())return;
 var observedThreats=observeHostiles(j.level,j.actor,j.ignoredThreat);
 if(observedThreats.saturated()){finish(j,"THREAT_DENSITY_LIMIT");return;}
 var threats=threatSources(observedThreats.hostiles(),j.actor);
 s.observed.add(cell(p));s.air.remove(cell(p));s.hazardous.remove(cell(p));if(known(j.level,p)){var state=j.level.getBlockState(p);if(clearBody(j.level,p,state)||hazardous(state))s.air.add(cell(p));if(hazardous(state))s.hazardous.add(cell(p));}
 var head=p.above();s.observed.add(cell(head));s.air.remove(cell(head));s.hazardous.remove(cell(head));if(known(j.level,head)){var state=j.level.getBlockState(head);if(clearBody(j.level,head,state)||hazardous(state))s.air.add(cell(head));if(hazardous(state))s.hazardous.add(cell(head));}
 var currentSupport=p.below();s.observed.add(cell(currentSupport));s.air.remove(cell(currentSupport));s.hazardous.remove(cell(currentSupport));if(known(j.level,currentSupport)){var state=j.level.getBlockState(currentSupport);if(clearBody(j.level,currentSupport,state))s.air.add(cell(currentSupport));if(hazardous(state))s.hazardous.add(cell(currentSupport));}
 if(j.actor.isOnFire())s.hazardous.add(cell(p));
 s.standingChecked.add(cell(p));if(s.air.contains(cell(p))&&s.air.contains(cell(head))&&known(j.level,currentSupport)
     &&j.level.getBlockState(currentSupport).isFaceSturdy(j.level,currentSupport,Direction.UP))s.standing.add(cell(p));
 for(var c:s.observed){
   if(!s.air.contains(c)){s.standingChecked.add(c);continue;}
   var q=pos(c);var below=q.below();var above=cell(q.above());
   var support=cell(below);
   if(s.observed.contains(above)&&s.air.contains(above)&&s.observed.contains(support)){
     s.standingChecked.add(c);
     if(!s.air.contains(support)&&j.level.getBlockState(below).isFaceSturdy(j.level,below,Direction.UP))s.standing.add(c);
   }
 }
 for(var c:s.observed){
   var previous=j.memory.get(c);boolean seenAir=s.air.contains(c);boolean seenHazard=s.hazardous.contains(c);
   boolean seenStanding=s.standingChecked.contains(c)?s.standing.contains(c):seenAir&&previous!=null&&previous.standing();
   j.memory.remove(c);j.memory.put(c,new VoxelObservation(seenAir,seenStanding,seenHazard,tick));
 }
 j.memory.entrySet().removeIf(entry->tick-entry.getValue().observedAt()>MEMORY_TTL);
 while(j.memory.size()>MAX_MEMORY_CELLS){var oldest=j.memory.keySet().iterator();if(!oldest.hasNext())break;oldest.next();oldest.remove();}
 var known=new HashSet<Cell>();var airCells=new HashSet<Cell>();var standing=new HashSet<Cell>();var hazards=new HashSet<Cell>();
 var occupied=new HashSet<Cell>();
 for(var peer:j.level.getEntitiesOfClass(SkyLynMod.Actor.class,j.actor.getBoundingBox().inflate(SENSOR_RADIUS),a->a!=j.actor&&a.isAlive()))occupied.add(cell(peer.blockPosition()));
 for(var entry:j.memory.entrySet()){
   var c=entry.getKey();var evidence=entry.getValue();known.add(c);
   if(evidence.air())airCells.add(c);if(evidence.standing()&&(c.equals(cell(p))||p.distSqr(pos(c))>64||!occupied.contains(c)&&transit.free(transitKey(j,pos(c)),j.actor.getUUID(),tick)))standing.add(c);if(evidence.hazardous())hazards.add(c);
 }
 var terrain=new VoxelTerrain(airCells,standing,known,hazards,threats);var start=cell(p);var goal=cell(j.target);var visited=Set.copyOf(j.visitedWaypoints);
 try{j.future=worker.submit(()->VoxelSearch.findTowardFrontier(terrain,start,goal,SEARCH_BUDGET,visited));j.origin=p.immutable();j.scan=null;}catch(RejectedExecutionException ex){/* retry admission next turn */}
 }
 void tick(MinecraftServer server){
 tick++;transit.expire(tick);
 // Every actor consumes its ready route at native tick cadence. Full scans remain globally budgeted.
 for(var j:List.copyOf(jobs.values())){
   if(!live(j)||tick>j.deadline){finish(j,"INVALID_OR_TIMEOUT");continue;}
   var current=j.actor.position();if(j.lastPosition!=null){double dx=current.x-j.lastPosition.x,dz=current.z-j.lastPosition.z;j.traveled+=Math.sqrt(dx*dx+dz*dz);}
   j.lastPosition=current;if(j.step!=null)j.driveTicks++;else j.waitTicks++;
   if(centered(j,j.target)||j.step==null&&j.actor.onGround()&&j.actor.blockPosition().equals(j.target)){finish(j,"ARRIVED");continue;}
   if(j.step!=null){
     var next=j.route.peekFirst();boolean reached=ContinuousRoute.advance(cell(j.stepOrigin),cell(j.step),next,cell(j.actor.blockPosition()),j.actor.onGround(),centered(j,j.step));
     if(reached){
       releaseStep(j);
       if(j.route.isEmpty()&&j.pendingWaypoint!=null){j.visitedWaypoints.add(j.pendingWaypoint);j.pendingWaypoint=null;}
       j.step=null;
       if(!j.route.isEmpty()){if(beginNext(j))j.uninterruptedTransitions++;}
       else {halt(j.actor);j.shortcutChecked=false;}
       continue;
     }
     var edgeCheck=edge(j.level,j.stepOrigin,j.step,j.actor,j.ignoredThreat);
     if(edgeCheck==EdgeCheck.THREAT_DENSITY_LIMIT){finish(j,"THREAT_DENSITY_LIMIT");continue;}
     if(tick>j.stepDeadline||edgeCheck!=EdgeCheck.CLEAR){retry(j);continue;}
     if(peerBlocked(j,j.step)){
       // A newly occupied cell invalidates forward movement. Wait/replan rather than push through.
       retry(j);continue;
     }
     var v=Vec3.atBottomCenterOf(j.step);j.actor.getMoveControl().setWantedPosition(v.x,v.y,v.z,1.10);
     continue;
   }
   if(!j.route.isEmpty())beginNext(j);
 }
 var ready=jobs.values().stream().filter(j->j.step==null&&j.route.isEmpty()).toList();if(ready.isEmpty())return;
 // Poll completed asynchronous plans promptly (bounded by available actors), one expensive observation slice per tick.
 int handled=0;
 for(var j:ready){
   if(j.future==null||!j.future.isDone()||handled++>=4)continue;
   try{
     var answer=j.future.get();j.future=null;
     if(!j.origin.equals(j.actor.blockPosition())||!j.actor.onGround()){retry(j);continue;}
     if(answer.status()!=RouteSearch.Status.FOUND){finish(j,answer.status().name());continue;}
     if(answer.path().size()<2){finish(j,"INSUFFICIENT_EVIDENCE");continue;}
     j.route.addAll(answer.path().subList(1,answer.path().size()));
     var endpoint=answer.path().get(answer.path().size()-1);if(!endpoint.equals(cell(j.target)))j.pendingWaypoint=endpoint;
     beginNext(j);
   }catch(InterruptedException ex){Thread.currentThread().interrupt();finish(j,"INTERRUPTED");return;}
    catch(ExecutionException|RuntimeException ex){finish(j,"MOVEMENT_ERROR");}
 }
 int quick=0;
 for(var j:List.copyOf(jobs.values()))if(j.step==null&&j.route.isEmpty()&&j.future==null&&!j.shortcutChecked&&quick++<4){
   try{if(shortcut(j))beginNext(j);}catch(RuntimeException ex){finish(j,"MOVEMENT_ERROR");}
 }
 var scanning=jobs.values().stream().filter(j->j.step==null&&j.route.isEmpty()&&j.future==null&&j.shortcutChecked).toList();if(scanning.isEmpty())return;
 var j=scanning.get(Math.floorMod(cursor++,scanning.size()));
 try{capture(j);}catch(RuntimeException ex){finish(j,"MOVEMENT_ERROR");}
 }
 public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();}
}
