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
 private static final int SCAN_BUDGET=128, SEARCH_BUDGET=12000, SENSOR_RADIUS=8, MAX_MEMORY_CELLS=4096, MAX_VISIBLE_HOSTILES=32, MAX_PROJECTILE_CANDIDATES=32;
 private static final int BASE_THREAT_RADIUS=4, LOW_HEALTH_THREAT_RADIUS=6;
 private static final double MAX_APPROACH_DISTANCE_SQR=64.0;
 private static final int[][] APPROACH_OFFSETS={{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{-1,1},{1,-1},{1,1}};
 private static final int[][] RETREAT_OFFSETS={{-7,0},{-6,-3},{-5,-5},{-3,-6},{0,-7},{3,-6},{5,-5},{6,-3},{7,0},{6,3},{5,5},{3,6},{0,7},{-3,6},{-5,5},{-6,3}};
 private static final long MEMORY_TTL=300;
 private static final int MAX_CACHES=32;
 private record Cache(ServerLevel level,NavigationEvidence evidence,long touched){}
 private record ThreatObservation(List<BlockPos> hostiles,boolean saturated){ThreatObservation{hostiles=List.copyOf(hostiles);}}
 record VisibleThreatCount(int count,boolean saturated){}
 record ProjectileThreatCount(int count,boolean saturated){}
 private enum EdgeCheck { CLEAR, BLOCKED, THREAT_DENSITY_LIMIT }
 private static final class Job {
 final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos target;final UUID ignoredThreat;final long deadline;
 final NavigationEvidence memory;final CapabilityProcess process;final PlayerMoveAuthority.Grant playerGrant;final UUID operationId;
 Scan scan;int fullScanWaits;Future<VoxelSearch.Answer> future;RouteContinuation.Ticket ticket;boolean fullScanPlan,lookaheadPlan;
 BlockPos stepOrigin,step;long stepDeadline,waitSince=-1,lastProgressTick,nextLookaheadTick,lastMotionTick;double bestStepDistance;
 String reservedCell;int uninterruptedTransitions,peerWaits,driveTicks,waitTicks,scanTicks,searchTicks,peerWaitTicks,otherWaitTicks,cachePlans,lookaheadPlans,lookaheadAccepted,scannedCells;
 double traveled;Vec3 lastPosition,lastMotionPosition;boolean shortcutChecked,cacheAttempted,boundaryNear,boundaryNearLogged;
 BlockPos lastBoundaryStep;Vec3 lastBoundaryVelocity;
 final ArrayDeque<Cell> route=new ArrayDeque<>();final Set<Cell> visitedWaypoints=new HashSet<>();
 Cell pendingWaypoint,lookaheadAttempted;int failures;
 ContinuousRoute.StepTrace traversal;java.util.function.Consumer<List<Cell>> traversalObserver;
 Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,UUID ignored,long t,NavigationEvidence memory,PlayerMoveAuthority.Grant playerGrant){
   actor=a;level=l;target=p.immutable();ignoredThreat=ignored;deadline=t+2400;lastMotionTick=t;lastMotionPosition=a.position();this.memory=memory;this.playerGrant=playerGrant;this.process=new CapabilityProcess(a.getUUID(),"skylyn:move",l.dimension().location()+":"+p.toShortString(),t);this.operationId=playerGrant==null?null:process.snapshot().id();
 }
 }
 private static final List<Cell> SCAN_OFFSETS=scanOffsets();
 private static List<Cell> scanOffsets(){
   var out=new ArrayList<Cell>();for(int y=-2;y<=3;y++)for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++){
     if(x*x+y*y+z*z<=SENSOR_RADIUS*SENSOR_RADIUS)out.add(new Cell(x,y,z));
   }
   out.sort(Comparator.comparingInt(c->c.x()*c.x()+c.y()*c.y()+c.z()*c.z()));
   return List.copyOf(out);
 }
 private static final class Scan {
   final BlockPos origin;int index,lastPlanIndex;
   Scan(BlockPos a){origin=a.immutable();}
 }
 private final ExecutorService worker;private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final PlayerMoveAuthority moveAuthority;private final MoveOperationHistory operations=new MoveOperationHistory();
 private final java.util.function.Predicate<SkyLynMod.Actor> playerMoveIdle;
 private final LinkedHashMap<UUID,Cache> caches=new LinkedHashMap<>();
 private record Boundary(java.util.function.Predicate<BlockPos> admitted,java.util.function.Predicate<BlockPos> safe,BlockPos home){}
 private final Map<UUID,Boundary> boundaries=new HashMap<>();
 void setBoundary(SkyLynMod.Actor actor,java.util.function.Predicate<BlockPos> boundary,java.util.function.Predicate<BlockPos> safe,BlockPos home){boundaries.put(actor.getUUID(),new Boundary(Objects.requireNonNull(boundary),Objects.requireNonNull(safe),Objects.requireNonNull(home).immutable()));}
 void clearBoundary(SkyLynMod.Actor actor){boundaries.remove(actor.getUUID());caches.remove(actor.getUUID());}
 private boolean admitted(SkyLynMod.Actor actor,BlockPos p){var boundary=boundaries.get(actor.getUUID());return boundary==null||boundary.admitted().test(p);}
 private boolean safeAdmitted(SkyLynMod.Actor actor,BlockPos p){var b=boundaries.get(actor.getUUID());return b==null||b.admitted().test(p)&&b.safe().test(p);}
 private boolean recoveryStep(SkyLynMod.Actor actor,BlockPos anchor,BlockPos p){
   if(!admitted(actor,p))return false;
   if(safeAdmitted(actor,p))return true;
   var b=boundaries.get(actor.getUUID());
   return b!=null&&!safeAdmitted(actor,anchor)&&BoundarySafety.inward(cell(anchor),cell(p),cell(b.home()));
 }
 private boolean planAllowed(SkyLynMod.Actor actor,BlockPos anchor,BlockPos p){
   return admitted(actor,p)&&(p.equals(anchor)||recoveryStep(actor,anchor,p));
 }
 private boolean newTargetAllowed(SkyLynMod.Actor actor,BlockPos p){
   if(!safeAdmitted(actor,p))return false;
   var b=boundaries.get(actor.getUUID());
   return b==null||safeAdmitted(actor,actor.blockPosition())||BoundarySafety.inward(cell(actor.blockPosition()),cell(p),cell(b.home()));
 }
 private final Map<UUID,String> statuses=new HashMap<>();private final ContinuousRoute.Reservations transit=new ContinuousRoute.Reservations();private long tick;
 private final FairWork quickWork=new FairWork(),scanWork=new FairWork(),refreshWork=new FairWork(),lookaheadWork=new FairWork(),pollWork=new FairWork();
 MoveSession(ThreadPoolExecutor pool,PlayerMoveAuthority moveAuthority,java.util.function.Predicate<SkyLynMod.Actor> playerMoveIdle){worker=Objects.requireNonNull(pool);this.moveAuthority=Objects.requireNonNull(moveAuthority);this.playerMoveIdle=Objects.requireNonNull(playerMoveIdle);}
 record PlayerMoveAdmission(boolean accepted,UUID operationId,String refusal){
   static PlayerMoveAdmission accepted(UUID operationId){return new PlayerMoveAdmission(true,Objects.requireNonNull(operationId),"");}
   static PlayerMoveAdmission refused(String refusal){return new PlayerMoveAdmission(false,null,Objects.requireNonNull(refusal));}
 }
 MoveOperationHistory.View operationForPlayer(UUID player,UUID operationId){return operations.playerView(player,operationId);}
 MoveOperationHistory.View operationForAdmin(UUID operationId){return operations.adminView(operationId);}
 private static boolean liveActor(SkyLynMod.Actor a,ServerLevel level){return a.isAlive()&&!a.isRemoved()&&a.level()==level&&level.getEntity(a.getUUID())==a;}
 /** Actual player-command admission: no existing move/control is removed here. */
 PlayerMoveAdmission acceptPlayerMove(SkyLynMod.Actor actor,BlockPos target,net.minecraft.server.level.ServerPlayer player,MinecraftServer server){
   if(server==null||!server.usesAuthentication())return PlayerMoveAdmission.refused("ONLINE_AUTHENTICATION_REQUIRED");
   if(player==null||server.getPlayerList().getPlayer(player.getUUID())!=player)return PlayerMoveAdmission.refused("PLAYER_NOT_ONLINE");
   if(!(actor.level() instanceof ServerLevel level)||player.level()!=level)return PlayerMoveAdmission.refused("PLAYER_AND_ACTOR_MUST_SHARE_DIMENSION");
   if(!liveActor(actor,level))return PlayerMoveAdmission.refused("ACTOR_UNAVAILABLE");
   if(!level.hasChunkAt(target))return PlayerMoveAdmission.refused("TARGET_NOT_LOADED");
   var grant=moveAuthority.current(actor.getUUID(),player.getUUID());
   if(grant==null||!moveAuthority.attach(actor.getUUID(),actor.moveIncarnation)||!moveAuthority.isBound(grant,actor.moveIncarnation))return PlayerMoveAdmission.refused("NOT_AUTHORIZED_FOR_THIS_ACTOR");
   if(active(actor)||!playerMoveIdle.test(actor))return PlayerMoveAdmission.refused("ACTOR_HAS_OTHER_SKYLYN_CONTROL_OR_JOB");
   if(!supported(actor.blockPosition(),target)||!newTargetAllowed(actor,target))return PlayerMoveAdmission.refused("TARGET_OUTSIDE_SUPPORTED_MOVE_SCOPE");
   // The command handler and tick run on the server thread.  This final identity
   // check closes any re-entrant path that could change the grant during admission.
   if(!moveAuthority.isCurrent(grant)||!moveAuthority.isBound(grant,actor.moveIncarnation))return PlayerMoveAdmission.refused("NOT_AUTHORIZED_FOR_THIS_ACTOR");
   if(!operations.canBegin(actor.getUUID()))return PlayerMoveAdmission.refused("OPERATION_HISTORY_CAPACITY");
   Job job=createJob(actor,level,target,null,grant);
   if(job==null)return PlayerMoveAdmission.refused("MOVE_NOT_ADMITTED");
   SkyLynMod.LOG.info("SKYLYN_MOVE_ACCEPT operation="+job.operationId+" actor="+actor.getUUID()+" player="+player.getUUID()+" generation="+grant.generation()+" target="+level.dimension().location()+":"+target.toShortString()+" tick="+tick);
   return PlayerMoveAdmission.accepted(job.operationId);
 }
 void revokeGrant(PlayerMoveAuthority.Grant grant,String cause){
   var j=jobs.get(grant.actor());
   if(j!=null&&grant.equals(j.playerGrant))finish(j,"AUTHORITY_REVOKED",cause);
 }
 void playerActorUnavailable(SkyLynMod.Actor actor){
   var j=jobs.get(actor.getUUID());
   if(j!=null&&j.actor==actor&&j.playerGrant!=null)finish(j,"INVALID_OR_TIMEOUT","ACTOR_UNAVAILABLE");
 }
 static boolean supported(BlockPos a,BlockPos b){return a.distSqr(b)<=1024&&Math.abs(a.getY()-b.getY())<=8;}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 CapabilityProcess process(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?null:j.process;}
 boolean ownsProcess(SkyLynMod.Actor a,CapabilityProcess p){return p!=null&&process(a)==p;}
 /** Owner-thread protection from real movement jobs, including player movement. */
 boolean cutConflicts(ServerLevel level,BlockPos cut){
   var cell=cell(cut);
   for(var j:jobs.values())if(j.level==level&&ContinuousRoute.protectsCut(cell,cell(j.target),j.step==null?null:cell(j.step),live(j)&&j.process.running()))return true;
   return false;
 }
 void observeTraversal(SkyLynMod.Actor actor,CapabilityProcess process,java.util.function.Consumer<List<Cell>> observer){
   var j=jobs.get(actor.getUUID());
   if(j==null||j.actor!=actor||j.process!=process||!j.process.running())return;
   j.traversal=new ContinuousRoute.StepTrace(MineSitePlan.MAX_SECTIONS+1);j.traversalObserver=Objects.requireNonNull(observer);
 }
 private void confirmTraversalStep(Job j){
   if(j.traversal==null||j.stepOrigin==null||j.step==null||!j.actor.onGround()||!j.step.equals(j.actor.blockPosition()))return;
   j.traversal.observed(cell(j.stepOrigin),cell(j.step));
   // Diagnostics must not change the result or control of a native move.
   try{j.traversalObserver.accept(j.traversal.snapshot());}catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_MOVE_TRAVERSAL_DIAGNOSTIC_ERROR",ex);}
 }

 String status(SkyLynMod.Actor a){return active(a)?"ACTIVE":statuses.getOrDefault(a.getUUID(),"IDLE");}
 String diagnostic(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?status(a):
    "target="+j.target.toShortString()+" phase="+(j.step!=null?"DRIVE":j.waitSince>=0?"PEER_WAIT":j.future!=null?"SEARCH":j.route.isEmpty()?"OBSERVE":"ROUTE")+" edges="+j.route.size()+" continuous="+j.uninterruptedTransitions+" retries="+j.failures+" peer_waits="+j.peerWaits;}
 /** Low-volume boundary-lost diagnostic only; never an authority or threshold input. */
 String boundaryTrace(SkyLynMod.Actor a){
   var j=jobs.get(a.getUUID());var d=a.getDeltaMovement();
   if(j==null)return "move_trace=none velocity="+d+" ground="+a.onGround();
   return "move_target="+j.target.toShortString()+" move_step="+(j.step==null?"none":j.step.toShortString())+" move_origin="+(j.stepOrigin==null?"none":j.stepOrigin.toShortString())+" move_edges="+j.route.size()+" boundary_near="+j.boundaryNear+" last_near_step="+(j.lastBoundaryStep==null?"none":j.lastBoundaryStep.toShortString())+" last_near_velocity="+(j.lastBoundaryVelocity==null?"none":j.lastBoundaryVelocity)+" last_position="+(j.lastPosition==null?"none":j.lastPosition)+" velocity="+d+" ground="+a.onGround();
 }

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
 /** Same collision and hazard semantics as native movement, reused for
  * auditing already-observed mine return geometry. No hidden ore discovery. */
 static boolean mineBodyClear(ServerLevel l,BlockPos p){
   if(!known(l,p))return false;
   var state=l.getBlockState(p);
   return clearBody(l,p,state)&&state.getFluidState().isEmpty()&&!hazardous(state);
 }
 private static boolean visibleCell(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
   if(!known(l,p))return false;
   var from=a.blockPosition();
   for(int x=Math.min(from.getX(),p.getX())>>4;x<=(Math.max(from.getX(),p.getX())>>4);x++)
     for(int z=Math.min(from.getZ(),p.getZ())>>4;z<=(Math.max(from.getZ(),p.getZ())>>4);z++)
       if(!l.hasChunkAt(new BlockPos(x*16,p.getY(),z*16)))return false;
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
       if(!planAllowed(j.actor,pos(start),b)||!geometry(j.level,a,b,j.actor)||!visibleCell(j.actor,j.level,b)||!visibleCell(j.actor,j.level,b.above())||!threatSafeEdge(a,b,threats)||peerBlocked(j,b)||j.visitedWaypoints.contains(path.get(i)))break;
       accepted.add(path.get(i));
     }
     if(accepted.size()>best.size())best=List.copyOf(accepted);
   }
   if(best.isEmpty()||best.size()<2&&!best.get(0).equals(goal)){
     best=localAdvice(j,start,goal);
     if(best.isEmpty())return false;
   }
   j.route.addAll(best);
   var endpoint=best.get(best.size()-1);if(!endpoint.equals(goal))j.pendingWaypoint=endpoint;
   return true;
 }
 /** L4 supplies bounded, presently visible edge evidence to the shared L0 solver.
  * Existing full voxel search remains the fallback for longer detours. */
 private List<Cell> localAdvice(Job j,Cell from,Cell goal){
   var seen=observeHostiles(j.level,j.actor,j.ignoredThreat);if(seen.saturated())return List.of();
   var threats=threatSources(seen.hostiles(),j.actor);
   var visible=new HashMap<BlockPos,Boolean>();
   var occupied=new HashMap<BlockPos,Boolean>();
   var excluded=new HashSet<>(j.visitedWaypoints);excluded.addAll(j.route);
   excluded.add(cell(j.actor.blockPosition()));if(j.step!=null)excluded.add(cell(j.step));
   var advice=LocalRouteAdvisor.plan(from,goal,96,7,excluded,(a,b)->{
     if(excluded.contains(b)&&!b.equals(goal))return false;
     var p=pos(a);var q=pos(b);
     if(!planAllowed(j.actor,pos(from),q)||j.actor.blockPosition().distSqr(q)>SENSOR_RADIUS*SENSOR_RADIUS||!geometry(j.level,p,q,j.actor)||!threatSafeEdge(p,q,threats))return false;
     if(!visible.computeIfAbsent(q,x->visibleCell(j.actor,j.level,x))||!visible.computeIfAbsent(q.above(),x->visibleCell(j.actor,j.level,x)))return false;
     return !occupied.computeIfAbsent(q,x->peerBlocked(j,x));
   });
   return advice.path().size()>1?List.copyOf(advice.path().subList(1,advice.path().size())):List.of();
 }
 /** L0 continuation requests are anchored to the actual accepted route tail.
  * A speculative failure never interrupts an otherwise valid current path. */
 private void extendReadyPrefix(Job j){
   if(j.step==null||j.pendingWaypoint==null||j.route.size()>3||j.future!=null||Objects.equals(j.lookaheadAttempted,j.pendingWaypoint))return;
   if(tick<j.nextLookaheadTick)return;j.nextLookaheadTick=tick+8;
   var endpoint=j.pendingWaypoint;
   var next=localAdvice(j,endpoint,cell(j.target));
   if(!next.isEmpty()){
     j.route.addAll(next);j.lookaheadAccepted++;
     var end=next.get(next.size()-1);j.pendingWaypoint=end.equals(cell(j.target))?null:end;return;
   }
   if(submit(j,endpoint,true,false)){j.lookaheadAttempted=endpoint;j.lookaheadPlans++;}
 }
 boolean destinationAvailable(SkyLynMod.Actor a,BlockPos p){
   if(!(a.level() instanceof ServerLevel l)||!newTargetAllowed(a,p))return false;
   if(!transit.free(l.dimension().location()+":"+p.asLong(),a.getUUID(),tick))return false;
   for(var j:jobs.values())if(j.actor!=a&&j.level==l&&j.target.equals(p))return false;
   return l.getEntitiesOfClass(SkyLynMod.Actor.class,new net.minecraft.world.phys.AABB(p),peer->peer!=a&&peer.isAlive()).isEmpty();
 }
 /** Issue the next already accepted edge immediately; sensing is never a per-step barrier. */
 private boolean beginNext(Job j){
   if(!playerJobCurrent(j))return false;
   if(j.route.isEmpty()||!j.actor.onGround())return false;
   var from=j.actor.blockPosition();var next=pos(j.route.peekFirst());
   if(!planAllowed(j.actor,from,next)){finish(j,"OUTSIDE_SCOPE");return false;}
   var checked=edge(j.level,from,next,j.actor,j.ignoredThreat);
   if(checked==EdgeCheck.THREAT_DENSITY_LIMIT){finish(j,"THREAT_DENSITY_LIMIT");return false;}
   if(checked!=EdgeCheck.CLEAR){retry(j);return false;}
   if(!playerJobCurrent(j))return false;
   String key=transitKey(j,next);
   if(peerBlocked(j,next)||!transit.acquire(key,j.actor.getUUID(),tick,tick+65)){
     if(j.waitSince<0){j.waitSince=tick;j.peerWaits++;halt(j.actor);}
     if(tick-j.waitSince>=20)retry(j);
     return false;
   }
   j.waitSince=-1;j.reservedCell=key;j.route.removeFirst();j.stepOrigin=from.immutable();j.step=next;j.stepDeadline=tick+60;
   j.lastProgressTick=tick;j.bestStepDistance=j.actor.position().distanceToSqr(Vec3.atBottomCenterOf(next));
   drive(j);
   if(playerJobCurrent(j)&&next.getY()>from.getY())j.actor.getJumpControl().jump();
   return true;
 }
 private Job createJob(SkyLynMod.Actor actor,ServerLevel level,BlockPos target,UUID ignoredThreat,PlayerMoveAuthority.Grant playerGrant){
   if(!newTargetAllowed(actor,target)){statuses.put(actor.getUUID(),"OUTSIDE_SCOPE");return null;}
   if(!supported(actor.blockPosition(),target)){statuses.put(actor.getUUID(),"UNSUPPORTED_RANGE");return null;}
   if(playerGrant!=null&&!operations.canBegin(actor.getUUID()))return null;
   var id=actor.getUUID();var cache=caches.get(id);
   var evidence=cache!=null&&cache.level()==level?cache.evidence():new NavigationEvidence(MAX_MEMORY_CELLS,MEMORY_TTL);
   var job=new Job(actor,level,target,ignoredThreat,tick,evidence,playerGrant);
   if(job.operationId!=null&&!operations.begin(job.operationId,actor.getUUID(),level.dimension().location().toString(),target.toShortString(),playerGrant.player(),playerGrant.generation(),tick))return null;
   evidence.prune(tick);caches.remove(id);caches.put(id,new Cache(level,evidence,tick));
   while(caches.size()>MAX_CACHES)caches.remove(caches.keySet().iterator().next());
   jobs.put(id,job);statuses.put(id,"ACTIVE");return job;
 }
 private boolean start(SkyLynMod.Actor actor,ServerLevel level,BlockPos target,UUID ignoredThreat){return createJob(actor,level,target,ignoredThreat,null)!=null;}
 /** Start only when no other movement owns this actor. Opaque handle prevents cancelling replacement jobs. */
 record DropApproach(Object handle,BlockPos station){}
  private static boolean dropVisibleFrom(ServerLevel level,BlockPos stand,SkyLynMod.Actor actor,net.minecraft.world.entity.item.ItemEntity drop){
    var eye=new Vec3(stand.getX()+.5,stand.getY()+actor.getEyeHeight(),stand.getZ()+.5);
    var hit=level.clip(new net.minecraft.world.level.ClipContext(eye,drop.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,actor));
    return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS;
  }
 Optional<DropApproach> approachDrop(SkyLynMod.Actor actor,net.minecraft.world.entity.item.ItemEntity drop,java.util.function.Predicate<BlockPos> admissibleStation){
    if(active(actor)||!(actor.level() instanceof ServerLevel level)||drop.level()!=level||!drop.isAlive()||actor.distanceToSqr(drop)>64)return Optional.empty();
    var currentVisible=actor.hasLineOfSight(drop);
   var threats=observeHostiles(level,actor,null);if(threats.saturated())return Optional.empty();
   var sources=threatSources(threats.hostiles(),actor);
   var stands=new ArrayList<BlockPos>();
   for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int dy=-2;dy<=2;dy++){
     var q=drop.blockPosition().offset(dx,dy,dz);
     double x=q.getX()+.5-drop.getX(),y=q.getY()-drop.getY(),z=q.getZ()+.5-drop.getZ();
     if(x*x+y*y+z*z>2.25||q.equals(actor.blockPosition())||!admissibleStation.test(q)
          ||!destinationAvailable(actor,q)||!supported(actor.blockPosition(),q)||!stand(level,q)||!outsideThreats(q,sources))continue;
      // R2: a recovery drop that is observed but not currently visible may use a legal
      // reachable nearby stand that genuinely sees it. No range/LOS/navigation rule is removed.
      if(currentVisible&&!visibleCell(actor,level,q))continue;
      if(!dropVisibleFrom(level,q,actor,drop))continue;
     stands.add(q);
   }
   // Prefer poses with pickup margin, not just the nearest grid cell:
   // a character arriving near a cell edge may still be outside pickup reach.
   stands.sort(Comparator.comparingDouble((BlockPos q)->Vec3.atBottomCenterOf(q).distanceToSqr(drop.position())+0.08*actor.blockPosition().distSqr(q))
     .thenComparingLong(BlockPos::asLong));
   for(var best:stands.stream().limit(4).toList())if(start(actor,level,best,null))
     return Optional.of(new DropApproach(jobs.get(actor.getUUID()),best.immutable()));
   // No directly observable pickup station. Try a visible, safe intermediate
   // stand that makes real geometric progress toward this same visible drop.
   // Native navigation must still find and execute a legal route. No swimming,
   // teleporting, hidden-state search, or change to the actual pickup radius.
   var origin=actor.blockPosition();double before=actor.distanceToSqr(drop);
   var intermediate=new ArrayList<BlockPos>();
   for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)for(int dy=-2;dy<=2;dy++){
     var q=origin.offset(dx,dy,dz);
     if(q.equals(origin)||!PickupAdvisor.approachProgress(before,Vec3.atBottomCenterOf(q).distanceToSqr(drop.position())))continue;
     intermediate.add(q);
   }
   intermediate.sort(Comparator.comparingDouble((BlockPos q)->Vec3.atBottomCenterOf(q).distanceToSqr(drop.position())+0.08*origin.distSqr(q))
     .thenComparingLong(BlockPos::asLong));
    if(currentVisible)for(var best:intermediate.stream().limit(48).filter(q->admissibleStation.test(q)&&destinationAvailable(actor,q)
        &&supported(origin,q)&&stand(level,q)&&visibleCell(actor,level,q)&&dropVisibleFrom(level,q,actor,drop)&&outsideThreats(q,sources)).limit(4).toList())if(start(actor,level,best,null)){
     SkyLynMod.LOG.info("SKYLYN_PICKUP_APPROACH actor="+actor.getUUID()+" drop="+drop.getUUID()+" method=visible_intermediate station="+best.toShortString());
     return Optional.of(new DropApproach(jobs.get(actor.getUUID()),best.immutable()));
   }
   return Optional.empty();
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
 private void drive(Job j){
   if(!playerJobCurrent(j))return;
   var from=cell(j.stepOrigin);var to=cell(j.step);var next=j.route.peekFirst();
   // Sprint only on confirmed straight level runs, never during tactical approaches.
   boolean sprintAllowed=j.ignoredThreat==null&&j.actor.hunger>=12&&j.actor.getHealth()>=j.actor.getMaxHealth()*.65f
       &&next!=null&&planAllowed(j.actor,j.step,pos(next))&&edge(j.level,j.step,pos(next),j.actor,j.ignoredThreat)==EdgeCheck.CLEAR&&!peerBlocked(j,pos(next));
   // Use cautious native gait near a scoped movement boundary. This
   // does not extend the boundary or assert that physics cannot carry the actor out.
   boolean boundaryNear=false;
   if(boundaries.containsKey(j.actor.getUUID())){
     for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
       if(!safeAdmitted(j.actor,j.step.offset(dx,0,dz)))boundaryNear=true;
     }
     var delta=j.actor.getDeltaMovement();
     var predicted=BlockPos.containing(j.actor.getX()+delta.x*2,j.actor.getY(),j.actor.getZ()+delta.z*2);
     if(!safeAdmitted(j.actor,predicted))boundaryNear=true;
   }
   j.boundaryNear=boundaryNear;
   if(boundaryNear){
     j.lastBoundaryStep=j.step;j.lastBoundaryVelocity=j.actor.getDeltaMovement();
     if(!j.boundaryNearLogged){j.boundaryNearLogged=true;SkyLynMod.LOG.info("SKYLYN_MOVE_BOUNDARY_NEAR tick={} actor={} target={} step={} origin={} pos={} velocity={} ground={} route={}",tick,j.actor.getUUID(),j.target.toShortString(),j.step.toShortString(),j.stepOrigin.toShortString(),j.actor.position(),j.actor.getDeltaMovement(),j.actor.onGround(),j.route.size());}
   }
   var gait=boundaryNear?MovementCost.Gait.CAUTIOUS:MovementCost.gait(from,to,next,j.actor.onGround(),j.actor.isOnFire()||j.actor.isInWater(),sprintAllowed);
   if(j.actor.isSprinting()!=(gait==MovementCost.Gait.SPRINT))j.actor.setSprinting(gait==MovementCost.Gait.SPRINT);
   j.actor.setShiftKeyDown(false); // no claim of safe sneak-bridging until M71c
   var v=Vec3.atBottomCenterOf(j.step);
   j.actor.getMoveControl().setWantedPosition(v.x,v.y,v.z,gait==MovementCost.Gait.CAUTIOUS?.95:1.10);
 }
 // Host safety cleanup only: zero-speed hold at the current position, not a job target.
 private void halt(SkyLynMod.Actor a){
   a.setSprinting(false);a.setShiftKeyDown(false);a.getNavigation().stop();a.getMoveControl().setWantedPosition(a.getX(),a.getY(),a.getZ(),0);
 }
 private void cancelPlan(Job j){
   if(j.future!=null)j.future.cancel(true);j.future=null;j.ticket=null;j.lookaheadPlan=false;
 }
 private void cleanup(Job j){
   jobs.remove(j.actor.getUUID(),j);releaseStep(j);cancelPlan(j);
   var cached=caches.get(j.actor.getUUID());if(cached!=null&&cached.evidence()==j.memory)caches.put(j.actor.getUUID(),new Cache(j.level,j.memory,tick));
 }
 void stop(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());if(j!=null){j.process.cancel(tick,"STOPPED");terminal(j,"STOPPED","STOPPED");cleanup(j);}
   halt(a);statuses.put(a.getUUID(),"STOPPED");}
 private void terminal(Job j,String result,String cause){if(j.operationId!=null)operations.finish(j.operationId,result,cause,tick);}
 private void finish(Job j,String s){finish(j,s,null);}
 private void finish(Job j,String s,String cause){
   if(jobs.get(j.actor.getUUID())!=j)return;
   j.process.finish(tick,s.equals("ARRIVED")?CapabilityProcess.State.OBSERVED:CapabilityProcess.State.BLOCKED,s.equals("ARRIVED")?1:0,s);
   SkyLynMod.LOG.info("SKYLYN_MOVE actor="+j.actor.getUUID()+" target="+j.target.toShortString()+" result="+s+" continuous="+j.uninterruptedTransitions+" retries="+j.failures+" peer_waits="+j.peerWaits+" drive_ticks="+j.driveTicks+" wait_ticks="+j.waitTicks+" distance="+Math.round(j.traveled*100)/100.0
     +" scan_ticks="+j.scanTicks+" search_ticks="+j.searchTicks+" peer_wait_ticks="+j.peerWaitTicks+" other_wait_ticks="+j.otherWaitTicks+" scanned_cells="+j.scannedCells+" cache_plans="+j.cachePlans+" lookahead_plans="+j.lookaheadPlans+" lookahead_accepted="+j.lookaheadAccepted
     +(j.operationId==null?"":" operation="+j.operationId+" source=player generation="+j.playerGrant.generation()+" cause="+(cause==null?"NONE":cause)));
   terminal(j,s,cause);cleanup(j);halt(j.actor);statuses.put(j.actor.getUUID(),s);
 }
 private boolean live(Job j){return liveActor(j.actor,j.level);}
 private boolean centered(Job j,BlockPos p){var a=j.actor;return a.onGround()&&a.blockPosition().equals(p)&&Math.abs(a.getX()-p.getX()-.5)<.3&&Math.abs(a.getZ()-p.getZ()-.5)<.3;}
 private void retry(Job j){
   if(j.traversal!=null)j.traversal.clear();
   halt(j.actor);releaseStep(j);j.step=null;j.route.clear();j.pendingWaypoint=null;j.lookaheadAttempted=null;j.scan=null;j.waitSince=-1;j.shortcutChecked=false;j.cacheAttempted=true;j.fullScanWaits=0;cancelPlan(j);
   if(++j.failures>=4)finish(j,"BLOCKED_RETRY_LIMIT");
 }
 private void observeCell(Job j,BlockPos q,boolean force){
   if(!admitted(j.actor,q)||!known(j.level,q)||!force&&!visibleCell(j.actor,j.level,q))return;
   var state=j.level.getBlockState(q);
   j.memory.observe(cell(q),clearBody(j.level,q,state),
       !state.is(net.minecraft.world.level.block.Blocks.FARMLAND)&&state.isFaceSturdy(j.level,q,Direction.UP),hazardous(state),tick);
 }
 private VoxelTerrain snapshot(Job j,Cell anchor,List<VoxelTerrain.ThreatSource> threats){
   var occupied=new HashSet<Cell>();
   for(var peer:j.level.getEntitiesOfClass(SkyLynMod.Actor.class,j.actor.getBoundingBox().inflate(SENSOR_RADIUS),a->a!=j.actor&&a.isAlive()))occupied.add(cell(peer.blockPosition()));
   // Do not treat an active reservation as reusable standing evidence.
   return j.memory.snapshot(tick,anchor,12,c->planAllowed(j.actor,pos(anchor),pos(c))&&known(j.level,pos(c)),occupied,threats);
 }
 private boolean submit(Job j,Cell anchor,boolean lookahead,boolean fullScan){
   if(j.future!=null)return false;
   var observedThreats=observeHostiles(j.level,j.actor,j.ignoredThreat);
   if(observedThreats.saturated())return false;
   var p=j.actor.blockPosition();
   observeCell(j,p,true);observeCell(j,p.above(),true);observeCell(j,p.below(),true);
   var terrain=snapshot(j,anchor,threatSources(observedThreats.hostiles(),j.actor));
   if(!terrain.occupiable(anchor))return false;
   var goal=cell(j.target);var avoid=new HashSet<>(j.visitedWaypoints);
   if(lookahead){avoid.addAll(j.route);avoid.add(cell(p));if(j.step!=null)avoid.add(cell(j.step));}
   var visited=Set.copyOf(avoid);var ticket=new RouteContinuation.Ticket(anchor,goal,tick);
   try{
     j.future=worker.submit(()->VoxelSearch.findTowardFrontier(terrain,anchor,goal,SEARCH_BUDGET,visited));
     j.ticket=ticket;j.fullScanPlan=fullScan;j.lookaheadPlan=lookahead;return true;
   }catch(RejectedExecutionException ex){return false;}
 }
 /** Capture a bounded near-first slice; merge immediately, not after a whole volume scan. */
 private void capture(Job j,boolean driving){
   var p=j.actor.blockPosition();if(!j.actor.onGround())return;
   if(!supported(p,j.target)){if(!driving)finish(j,"OUT_OF_RANGE");return;}
   if(j.scan==null||!j.scan.origin.equals(p)&&(!driving||p.distSqr(j.scan.origin)>4))j.scan=new Scan(p);
   var s=j.scan;
   for(int n=0;n<SCAN_BUDGET&&s.index<SCAN_OFFSETS.size();n++,s.index++){
     var offset=SCAN_OFFSETS.get(s.index);var q=s.origin.offset(offset.x(),offset.y(),offset.z());
     if(q.distSqr(p)<=SENSOR_RADIUS*SENSOR_RADIUS){observeCell(j,q,false);j.scannedCells++;}
   }
   if(driving)return;
   boolean full=s.index>=SCAN_OFFSETS.size();
   // Reuse partial evidence after two slices. A failed partial search is not terminal.
   if(full||s.index-s.lastPlanIndex>=2*SCAN_BUDGET){
     if(submit(j,cell(p),false,full)){s.lastPlanIndex=s.index;j.fullScanWaits=0;}
     else if(full){
       var observed=observeHostiles(j.level,j.actor,j.ignoredThreat);
       if(observed.saturated())finish(j,"THREAT_DENSITY_LIMIT");
       else if(!stand(j.level,p)||++j.fullScanWaits>=8)finish(j,"INSUFFICIENT_EVIDENCE");
       // Otherwise a busy planner will be retried next slice without resampling.
     }
   }
 }
 private void pollPlan(Job j){
   if(!playerJobCurrent(j))return;
   if(j.future==null||!j.future.isDone())return;
   var future=j.future;var ticket=j.ticket;boolean ahead=j.lookaheadPlan,full=j.fullScanPlan;
   j.future=null;j.ticket=null;j.lookaheadPlan=false;
   try{
     var answer=future.get();
     if(!playerJobCurrent(j))return;
     var tail=j.route.peekLast();if(tail==null)tail=j.step==null?cell(j.actor.blockPosition()):cell(j.step);
     if(!ahead&&(j.step!=null||!j.route.isEmpty()||!j.actor.onGround()||!ticket.anchor().equals(tail))){
       j.scan=null;return;
     }
     if(answer.status()!=RouteSearch.Status.FOUND){
       if(!ahead&&full)finish(j,answer.status().name());
       return;
     }
     var prefix=new HashSet<>(j.visitedWaypoints);prefix.addAll(j.route);
     if(j.step!=null)prefix.add(cell(j.step));prefix.add(cell(j.actor.blockPosition()));
     var next=RouteContinuation.extension(ticket,tail,cell(j.target),answer.path(),prefix,24);
     if(next.isEmpty()){if(!ahead&&full)finish(j,"INSUFFICIENT_EVIDENCE");return;}
     j.route.addAll(next);if(ahead)j.lookaheadAccepted++;
     var endpoint=next.get(next.size()-1);j.pendingWaypoint=endpoint.equals(cell(j.target))?null:endpoint;
     j.scan=null;
     if(j.step==null)beginNext(j);
   }catch(InterruptedException ex){Thread.currentThread().interrupt();finish(j,"INTERRUPTED");}
    catch(ExecutionException|CancellationException ex){if(!ahead)finish(j,"MOVEMENT_ERROR");}
 }
 private boolean playerJobCurrent(Job j){
   return j.playerGrant==null||(jobs.get(j.actor.getUUID())==j&&live(j)&&playerAuthorityFailure(j,j.level.getServer())==null);
 }
 private String playerAuthorityFailure(Job j,MinecraftServer server){
   if(j.playerGrant==null)return null;
   if(!server.usesAuthentication())return "AUTHENTICATION_REQUIRED";
   if(!moveAuthority.isCurrent(j.playerGrant))return moveAuthority.active(j.playerGrant.actor())==null?"GRANT_REVOKED":"GRANT_SUPERSEDED";
   if(!moveAuthority.isBound(j.playerGrant,j.actor.moveIncarnation))return "ACTOR_UNAVAILABLE";
   if(server.getPlayerList().getPlayer(j.playerGrant.player())==null)return "PLAYER_DISCONNECTED";
   return null;
 }
 void tick(MinecraftServer server){
   tick++;transit.expire(tick);
   if(tick%100==0)caches.entrySet().removeIf(e->!jobs.containsKey(e.getKey())&&tick-e.getValue().touched()>MEMORY_TTL);
   for(var j:List.copyOf(jobs.values())){
     if(!live(j)){
       // Only confirmed destruction invalidates the grant, not chunk unload or dimension transfer.
       var reason=j.actor.getRemovalReason();
       if(j.playerGrant!=null&&moveAuthority.isBound(j.playerGrant,j.actor.moveIncarnation)
           &&(reason==net.minecraft.world.entity.Entity.RemovalReason.KILLED||reason==net.minecraft.world.entity.Entity.RemovalReason.DISCARDED))
         moveAuthority.revokeIfCurrent(j.playerGrant);
       finish(j,"INVALID_OR_TIMEOUT",j.playerGrant==null?null:"ACTOR_UNAVAILABLE");continue;
     }
     if(j.playerGrant!=null){
       String authorityFailure=playerAuthorityFailure(j,server);
       if(authorityFailure!=null){if(!"ACTOR_UNAVAILABLE".equals(authorityFailure))moveAuthority.revokeIfCurrent(j.playerGrant);finish(j,"AUTHORITY_REVOKED",authorityFailure);continue;}
     }
     if(tick>j.deadline){finish(j,"INVALID_OR_TIMEOUT",j.playerGrant==null?null:"TIMEOUT");continue;}
     if(!admitted(j.actor,j.actor.blockPosition())){finish(j,"OUTSIDE_SCOPE");continue;}
     var current=j.actor.position();
     if(current.distanceToSqr(j.lastMotionPosition)>=0.04){j.lastMotionPosition=current;j.lastMotionTick=tick;}
     if(j.future!=null&&tick-j.ticket.issuedAt()>100){cancelPlan(j);j.scan=null;j.shortcutChecked=false;}
     if(tick-j.lastMotionTick>200){finish(j,"NO_PROGRESS");continue;}
     if(j.lastPosition!=null){double dx=current.x-j.lastPosition.x,dz=current.z-j.lastPosition.z;j.traveled+=Math.sqrt(dx*dx+dz*dz);}
     j.lastPosition=current;
     if(j.step!=null)j.driveTicks++;
     else {
       j.waitTicks++;
       if(j.waitSince>=0)j.peerWaitTicks++;
       else if(j.future!=null)j.searchTicks++;
       else if(j.shortcutChecked&&j.route.isEmpty())j.scanTicks++;
       else j.otherWaitTicks++;
     }
     if(centered(j,j.target)||j.step==null&&j.actor.onGround()&&j.actor.blockPosition().equals(j.target)){
       if(j.target.equals(j.step))confirmTraversalStep(j);
       finish(j,"ARRIVED");continue;
     }
     if(j.step!=null){
       if(!planAllowed(j.actor,j.actor.blockPosition(),j.step)){finish(j,"OUTSIDE_SCOPE");continue;}
       var next=j.route.peekFirst();
       boolean reached=ContinuousRoute.advance(cell(j.stepOrigin),cell(j.step),next,cell(j.actor.blockPosition()),j.actor.onGround(),centered(j,j.step));
       if(reached){
         confirmTraversalStep(j);
         releaseStep(j);
         if(j.route.isEmpty()&&j.pendingWaypoint!=null){
           j.visitedWaypoints.add(j.pendingWaypoint);j.pendingWaypoint=null;j.lookaheadAttempted=null;
         }
         j.step=null;
         if(!j.route.isEmpty()){if(beginNext(j))j.uninterruptedTransitions++;}
         else {halt(j.actor);j.shortcutChecked=false;}
         continue;
       }
       var check=edge(j.level,j.stepOrigin,j.step,j.actor,j.ignoredThreat);
       if(check==EdgeCheck.THREAT_DENSITY_LIMIT){finish(j,"THREAT_DENSITY_LIMIT");continue;}
       double remaining=current.distanceToSqr(Vec3.atBottomCenterOf(j.step));
       if(remaining+0.04<j.bestStepDistance){j.bestStepDistance=remaining;j.lastProgressTick=tick;}
       if(tick>j.stepDeadline||tick-j.lastProgressTick>24||check!=EdgeCheck.CLEAR||peerBlocked(j,j.step)){
         // Reobserve affected visible geometry; old cache cannot grant execution.
         observeCell(j,j.step,false);observeCell(j,j.step.above(),false);observeCell(j,j.step.below(),false);
         retry(j);continue;
       }
       drive(j);continue;
     }
     if(!j.route.isEmpty())beginNext(j);
   }
   // Replies can arrive while moving or after the previous prefix has ended.
   var completed=jobs.values().stream().filter(j->j.future!=null&&j.future.isDone()).toList();
   for(var j:pollWork.slice(completed,4))try{pollPlan(j);}catch(RuntimeException ex){finish(j,"MOVEMENT_ERROR");}

   var quick=jobs.values().stream().filter(j->j.step==null&&j.route.isEmpty()&&j.future==null&&!j.shortcutChecked).toList();
   for(var j:quickWork.slice(quick,4))try{
     if(shortcut(j)){beginNext(j);continue;}
     if(!j.cacheAttempted&&j.actor.onGround()){
       j.cacheAttempted=true;
       if(j.memory.size()>8&&submit(j,cell(j.actor.blockPosition()),false,false))j.cachePlans++;
     }
   }catch(RuntimeException ex){finish(j,"MOVEMENT_ERROR");}

   // Global bounded observation budget: two 128-cell slices, prioritize blocked actors.
   // If no actor is blocked, reuse the slots for active routes; refresh while walking.
   var scanning=jobs.values().stream().filter(j->j.step==null&&j.route.isEmpty()&&j.future==null&&j.shortcutChecked).toList();
   var selected=scanWork.slice(scanning,2);
   for(var j:selected)try{capture(j,false);}catch(RuntimeException ex){finish(j,"MOVEMENT_ERROR");}
   int spare=2-selected.size();
   if(spare>0){
     var driving=jobs.values().stream().filter(j->j.step!=null&&j.pendingWaypoint!=null).toList();
     for(var j:refreshWork.slice(driving,spare))try{capture(j,true);}catch(RuntimeException ex){/* optional refresh, not an execution receipt */}
   }
   var extensions=jobs.values().stream().filter(j->j.step!=null&&j.pendingWaypoint!=null&&j.route.size()<=3&&j.future==null&&tick>=j.nextLookaheadTick&&!Objects.equals(j.lookaheadAttempted,j.pendingWaypoint)).toList();
   for(var j:lookaheadWork.slice(extensions,2))try{extendReadyPrefix(j);}catch(RuntimeException ex){/* retain valid current path */}
 }
 public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();caches.clear();boundaries.clear();}
}
