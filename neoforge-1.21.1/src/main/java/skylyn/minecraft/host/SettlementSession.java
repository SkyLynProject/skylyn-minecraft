package skylyn.minecraft.host;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import skylyn.minecraft.core.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/**
 * M60 production experiment: server-side owner of autonomous work.
 * Explicit operator land lease, no sleep schedule, no legacy script fallback.
 * Native backends remain narrow adapters; this is not general mod/plugin claim support.
 */
final class SettlementSession {
 private static final int HORIZONTAL=24,ABOVE=12,BELOW=96,MAX_ACTORS=16;
 private static final long LEASE=24000L*7;
 private record Candidate(WorkDirector.Offer offer,BlockPos pos,String item,int quantity,Mob enemy,UUID drop,String claim){}
 private record AidAdviceKey(UUID request,String revision,Map<String,Integer> stock,Map<String,Integer> floors,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots){}
 private record AidDependency(UUID request,String revision,RecipeNeedAdvisor.Step step){}
 private record AdviceKey(String revision,Map<String,Integer> stock,boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots){}
 private record Heating(BlockPos pos,FurnaceBlockEntity facility,HeatWork work){}
 private record Warehouse(UUID store,BlockPos pos,ChestBlockEntity identity,String role,String category,Map<String,Integer> observed){}
 private static final long STOCK_AGE=600;
  private record PlayerAid(PlayerAidRequest request,PlayerAidRequest.Claim claim,UUID mission,Warehouse source,int baseline,boolean picked){
    PlayerAid collected(){return new PlayerAid(request,claim,mission,source,baseline,true);}
  }
  private record Relay(Warehouse from,Warehouse to,HaulTicket ticket,RelayReservations.Lease lease,UUID mission,int baseline){}
 static final class Group {
   final UUID id;final ServerLevel level;final DelegationProfile profile;final UUID sponsor;final SharedFacilityBoard<BlockPos> board=new SharedFacilityBoard<>();
   final Map<String,Warehouse> warehouses=new HashMap<>();
   Heating heat;UUID aidHeatRequest;UUID furnaceToken;boolean recoveryEnabled;final Set<UUID> recoveryDeferred=new HashSet<>();String toolRevision="";List<String> pickOutputs=List.of();
   final SettlementCommitments commitments=new SettlementCommitments();
   final WarehouseLedger stock=new WarehouseLedger();final RelayReservations relayLocks=new RelayReservations();final Map<UUID,Integer> emptySlots=new HashMap<>();final Map<UUID,WarehouseCapacityAdvisor.Capacity> capacities=new HashMap<>();List<RelayAdvisor.Proposal> relayAdvice=List.of();PlayerAidRequest aidRequest;UUID aidExpiryReported;long lastAidInteraction=-100;Map<String,Integer> aidFloor=Map.of();final FarmLedger<BlockPos> farm=new FarmLedger<>();
   final ContextJournal context=new ContextJournal();final FrontierMemory<BlockPos> frontier=new FrontierMemory<>(2048);final TravelMemory<BlockPos> travel=new TravelMemory<>(4096,12);List<ContextJournal.Opportunity> opportunities=List.of();final Set<String> reviewed=new HashSet<>();
   final Map<BlockPos,Long> water=new LinkedHashMap<>(),seeds=new LinkedHashMap<>();
   BlockPos anchor,memoryAnchor,baseSite;WorldMemory.Key memoryKey;String foodRevision="";List<String> foodOutputs=List.of();Map<String,Integer> foodEffects=Map.of();RecipeNeedAdvisor.Index foodIndex;
   final Map<UUID,Long> playerAccess=new HashMap<>();final Set<UUID> saturatedStores=new HashSet<>();int desiredPlots,foodNeed,materialNeed,mineralNeed,memberCount,heldSeeds,sharedSeeds;
   List<Goal> goals=List.of();long planned=-100;boolean planDirty=true;
   final Map<UUID,Long> seenDrops=new LinkedHashMap<>(),dropRetry=new LinkedHashMap<>();
   final LinkedHashMap<String,Long> surveyFacts=new LinkedHashMap<>();
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   Group(ServerLevel l){this(l,DelegationProfile.FULL);}
   Group(ServerLevel l,DelegationProfile profile){this(l,profile,null);}
   Group(ServerLevel l,DelegationProfile profile,UUID sponsor){this(l,profile,sponsor,UUID.randomUUID());}
   Group(ServerLevel l,DelegationProfile profile,UUID sponsor,UUID id){level=l;this.profile=Objects.requireNonNull(profile);this.sponsor=sponsor;this.id=Objects.requireNonNull(id);}
 }
 private record Seen(BlockPos pos,BlockState state,String output,long at){}
 private static final class Worker {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos home;long expires;final Group group;
   final Map<String,Long> cooldown=new HashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<String,Warehouse> warehouses=new HashMap<>();
   BlockPos last,station,furnace,scanOrigin,routeFrom,routeTo;int scan,siteCursor,scoutCursor,memoryCursor,soilCursor;long sample,lastStarve,lastHeartbeat,lastHeal,lastThreatCheck=-100,nextDecision,lastBlocked=-100;Mob cachedThreat;String buildRole;WorkDirector.Ledger.Task task;Candidate selected;
   Map<String,Object> researchBefore;boolean revoked;
   int beforeItem,transferred,blocked,withdrawAllowance;WarehouseLedger.Claim stockClaim;Relay relay;PlayerAid aid;long missionBlockedAt,lastSupportAt=-100,lastFarmDiagnostic=-200;
   AdviceKey adviceKey;Future<List<RecipeNeedAdvisor.Advice>> adviceFuture;List<RecipeNeedAdvisor.Advice> advice=List.of();long adviceStarted,adviceAt;
   List<RecipeNeedAdvisor.Source> adviceSources=List.of();
   AidAdviceKey aidAdviceKey;Future<List<RecipeNeedAdvisor.Advice>> aidFuture;List<RecipeNeedAdvisor.Advice> aidAdvice=List.of();long aidAdviceAt=-100,lastAidPlanReport=-100;
   final Map<String,AidDependency> aidDependencies=new HashMap<>();AidDependency activeAidDependency;
   final Set<String> restricted=new HashSet<>();final Map<String,Map<String,Integer>> scopes=new HashMap<>();
   final Map<String,Map<String,RecipeNeedAdvisor.Advice>> craftAdvice=new HashMap<>();
   RecipeNeedAdvisor.Advice activeCraft;UUID activeCraftMission,interruptedMission,taskMission;boolean activeCraftEmergency;
   final Map<String,Long> goalCooldown=new HashMap<>();
   final Map<BlockPos,Set<BlockPos>> approachTried=new HashMap<>();
   final ResourceContinuation resourceProcess=new ResourceContinuation();
   final Set<BlockPos> supportTried=new HashSet<>();
   final Set<VoxelTerrain.Cell> batchTried=new HashSet<>();BlockPos activeResourcePos;int batchRemoved;
   ResourceProcessAdvisor harvestProcess;BlockState resourceExpected;int batchMoves;
   SurveyEvidence surveyEvidence;long surveyWaitAt;int surveyArrivalSamples;double baseReturnDistance;
   final Set<UUID> resourceDrops=new HashSet<>(),supportDebris=new HashSet<>();
   String supportItem,resourceOutcome;boolean resourceOk;
   TemporarySupportSession support;String afterSupport;int resourceQuantity;
   String phase="IDLE";long ready;FoodExecution.Candidate food;BlockState expected;
   Worker(SkyLynMod.Actor a,ServerLevel l,Group g,BlockPos originalHome){actor=a;level=l;group=g;home=originalHome.immutable();expires=l.getGameTime()+LEASE;}
 }
 private final Map<UUID,Worker> workers=new LinkedHashMap<>();
 private final MemoryCheckpoint memory;
 private final WorkDirector.Ledger ledger=new WorkDirector.Ledger();
 private final MoveSession move;private final MiningSession mine;private final PickupSession pickup;
 private final ProductionSession production;private final CombatSession combat;private final SmeltSession smelt;
 private final FairWork observations=new FairWork(),decisions=new FairWork(),urgent=new FairWork();
 private static final List<BlockPos> SCOUT_OFFSETS=scoutOffsets();
 private static List<BlockPos> scoutOffsets(){
   var out=new ArrayList<BlockPos>();for(int r:new int[]{3,5,1})for(int dy:new int[]{0,-1,1,-2,2,-3,3,-4,4})for(int dx:new int[]{-r,0,r})for(int dz:new int[]{-r,0,r})if(dx!=0||dz!=0)out.add(new BlockPos(dx,dy,dz));
   return List.copyOf(out);
 }
 private static final List<BlockPos> SENSE_OFFSETS=offsets();
 private static final List<BlockPos> SOIL_OFFSETS=SENSE_OFFSETS.stream().filter(o->Math.abs(o.getY())<=1&&Math.abs(o.getX())<=5&&Math.abs(o.getZ())<=5&&o.distSqr(BlockPos.ZERO)<=36).toList();
 private static List<BlockPos> offsets(){var out=new ArrayList<BlockPos>();for(int y=-4;y<=8;y++)for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)out.add(new BlockPos(x,y,z));out.sort(Comparator.comparingDouble(p->p.distSqr(BlockPos.ZERO)));return List.copyOf(out);}
 SettlementSession(MoveSession m,MiningSession n,PickupSession p,ProductionSession c,CombatSession b,SmeltSession s,java.nio.file.Path memoryPath){move=m;mine=n;pickup=p;production=c;combat=b;smelt=s;memory=new MemoryCheckpoint(memoryPath);}
 void checkpointMemory(){memory.checkpoint();}
 int size(){return workers.size();}
 int availableSlots(){return Math.max(0,MAX_ACTORS-workers.size());}
 boolean owns(SkyLynMod.Actor a){return workers.containsKey(a.getUUID());}
 boolean grant(SkyLynMod.Actor a,Group group){return grant(a,group,a.blockPosition(),false);}
 private boolean grant(SkyLynMod.Actor a,Group group,BlockPos home,boolean recovered){
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||workers.size()>=MAX_ACTORS||group.level!=l||workers.containsKey(a.getUUID())||l.getEntity(a.getUUID())!=a)return false;
   var w=new Worker(a,l,group,home);if(!inside(w,a.blockPosition()))return false;if(group.anchor==null)group.anchor=a.blockPosition().immutable();group.planDirty=true;workers.put(a.getUUID(),w);a.autonomous=true;move.setBoundary(a,p->inside(w,p)&&!TemporarySupportSession.foreignColumn(l,p,a.getUUID()));
   if(group.sponsor!=null&&group.memoryKey==null){
     var anchor=group.memoryAnchor==null?group.anchor:group.memoryAnchor;
     try{
       group.memoryKey=new WorldMemory.Key(group.sponsor,l.dimension().location().toString(),memoryPos(anchor));
       var journal=memory.journal(group.memoryKey);
       if(journal.prune(l.getGameTime())>0)memory.changed();
       report(w,"MEMORY_ATTACHED","hints="+journal.size()+" anchor="+anchor.toShortString()+" historical_only=true");
     }catch(IllegalArgumentException ex){group.memoryKey=null;report(w,"MEMORY_UNAVAILABLE","unsupported memory scope; autonomy unchanged");}
   }
   if(group.sponsor!=null){
     try{a.recoveryIdentity=new RecoveryRecord.Identity(a.getUUID(),group.sponsor,group.id,l.dimension().location().toString(),group.profile,memoryPos(w.home),memoryPos(group.memoryAnchor==null?group.anchor:group.memoryAnchor));}
     catch(IllegalArgumentException ex){a.recoveryIdentity=null;}
   }else a.recoveryIdentity=null;
   if(!recovered)a.recoveryCheckpoint=null;
   report(w,"REGISTER","group="+group.id+" zone=24x(+12/-96) profile="+group.profile+" lease="+LEASE);return true;
 }
 /** Explicit sponsor gesture, never automatic NBT activation. Original home bounds are retained. */
 String resume(SkyLynMod.Actor actor,net.minecraft.server.level.ServerPlayer player){
   var i=actor.recoveryIdentity;
   if(i==null||!(actor.level() instanceof ServerLevel l)||player.level()!=l||actor.autonomous||owns(actor)
     ||!player.isAlive()||player.isCreative()||player.isSpectator()||!actor.isAlive()||actor.isRemoved()
     ||actor.distanceToSqr(player)>16||!actor.hasLineOfSight(player)
     ||!i.admits(actor.getUUID(),player.getUUID(),l.dimension().location().toString(),memoryPos(actor.blockPosition()),true,true))
     return "SkyLyn: recovery denied (owner, dimension or original work scope).";
   if(workers.size()>=MAX_ACTORS)return "SkyLyn: active group capacity reached.";
   Group group=null;
   for(var peer:workers.values())if(peer.group.id.equals(i.group())){
     var pi=peer.actor.recoveryIdentity;
     if(pi==null||!i.sameGroup(pi)||peer.level!=l)return "SkyLyn: group identity conflict.";
     group=peer.group;break;
   }
   if(group==null){group=new Group(l,i.profile(),i.sponsor(),i.group());group.anchor=blockPos(i.anchor());group.memoryAnchor=group.anchor;}
   var saved=actor.recoveryCheckpoint;
   if(!grant(actor,group,blockPos(i.home()),true))return "SkyLyn: new lease denied.";
   group.recoveryEnabled=true;
   var w=workers.get(actor.getUUID());
   group.lastAidInteraction=l.getGameTime(); // do not convert a duplicated recovery gesture into a food request
   report(w,"RECOVERY_GRANTED","group="+group.id+" profile="+group.profile+" home="+w.home.toShortString()+" fresh_lease=true");
   if(saved!=null){
     int actual=saved.item().isEmpty()?0:count(CraftBackend.plainStock(actor.inventory().stage()),saved.item());
     var disposition=RecoveryRecord.review(saved,actual);
     report(w,"RECOVERY_REVIEW","old_mission="+saved.mission()+" old_task="+saved.task()+" phase="+saved.phase()+" item="+(saved.item().isEmpty()?"none":saved.item())+" expected_cargo="+saved.expectedCargo()+" prior_count="+saved.observedCount()+" actual_count="+actual+" disposition="+disposition+" heat="+(saved.heatBatch()==null?"none":saved.heatBatch())+" replay=false");
   }
   actor.recoveryCheckpoint=null;
   return "SkyLyn: new lease granted. Old tasks will not replay; physical inventory is retained.";
 }
 void captureRecovery(SkyLynMod.Actor actor){
   var w=workers.get(actor.getUUID());if(w!=null)captureRecovery(w,false);
 }
 private void captureRecovery(Worker w,boolean uncertain){
   if(w.actor.recoveryIdentity==null)return;
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   var h=w.group.heat;
   UUID heat=h!=null&&h.work().actor().equals(w.actor.getUUID())?h.work().id():null;
   if(w.task==null&&heat==null&&(m==null||w.actor.recoveryCheckpoint!=null))return; // preserve last interrupted audit when idle
   String item=w.selected==null||w.selected.item()==null?"":w.selected.item();
   int cargo=0;var state=RecoveryRecord.CargoState.NONE;
   if(w.relay!=null){
     var t=w.relay.ticket();item=t.item();cargo=t.cargo();
     state=t.state()==HaulTicket.State.RESERVED?RecoveryRecord.CargoState.RESERVED:t.state()==HaulTicket.State.IN_TRANSIT?RecoveryRecord.CargoState.IN_TRANSIT:RecoveryRecord.CargoState.UNKNOWN;
   }else if(w.aid!=null){
     var a=w.aid;item=a.claim().item();cargo=a.picked()&&a.source()!=null?a.claim().quantity():0;
     state=cargo>0?RecoveryRecord.CargoState.IN_TRANSIT:RecoveryRecord.CargoState.RESERVED;
   }else if(w.stockClaim!=null){state=RecoveryRecord.CargoState.RESERVED;item=w.stockClaim.item();}
   if(uncertain)state=RecoveryRecord.CargoState.UNKNOWN;
   int actual=item.isEmpty()?0:count(CraftBackend.plainStock(w.actor.inventory().stage()),item);
   String mission=m==null?"none":m.id()+":"+m.goal().key();
   String task=w.task==null?"none":w.task.id()+":"+w.task.offer().kind();
   try{w.actor.recoveryCheckpoint=new RecoveryRecord.Checkpoint(mission,task,w.phase,item,actual,cargo,state,heat,w.level.getGameTime());}
   catch(IllegalArgumentException ex){w.actor.recoveryCheckpoint=null;}
 }
 private static void report(Worker w,String event,String detail){
   var a=w.actor;String safe=detail.replace('\n',' ').replace('\r',' ');
   a.autoStatus=event+" "+safe;
   SkyLynMod.LOG.info("SKYLYN_WORK tick="+w.level.getGameTime()+" actor="+a.getUUID()+" task="+(w.task==null?"none":w.task.id())+" mission="+w.group.commitments.current(a.getUUID()).map(m->m.id().toString()).orElse("none")+" event="+event+" pos="+a.blockPosition().toShortString()+" "+safe);
 }
 /** Research-only boundary evidence. Reads do not grant or extend any action authority. */
 private static Map<String,Object> researchBoundary(Worker w){
   var a=w.actor;var c=w.selected;var row=new LinkedHashMap<String,Object>();
   row.put("server_tick",w.level.getServer().getTickCount());row.put("world_tick",w.level.getGameTime());
   row.put("stock",CraftBackend.plainStock(a.inventory().stage()));
   row.put("pos",List.of(a.getX(),a.getY(),a.getZ()));
   if(c.pos()!=null&&known(w,c.pos())){
     var p=c.pos();var state=w.level.getBlockState(p);
     row.put("site",List.of(p.getX(),p.getY(),p.getZ()));
     row.put("block",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
     row.put("log",state.is(BlockTags.LOGS));row.put("mineral",MiningResources.mineral(state)!=null);
     if(known(w,p.below()))row.put("soil",BuiltInRegistries.BLOCK.getKey(w.level.getBlockState(p.below()).getBlock()).toString());
     if(state.getBlock() instanceof CropBlock crop)row.put("mature",crop.isMaxAge(state));
   }
   if(c.enemy()!=null){
     var enemy=c.enemy();row.put("enemy",enemy.getUUID().toString());
     row.put("enemy_alive",enemy.isAlive());row.put("enemy_health",enemy.getHealth());
   }
   return row;
 }
 private static void researchBegin(Worker w){
   w.researchBefore=null;
   if(!Boolean.getBoolean("skylyn.research.snapshot"))return;
   try{w.researchBefore=researchBoundary(w);}
   catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_EFFECT_ERROR begin actor="+w.actor.getUUID(),ex);}
 }
 private static void researchEnd(Worker w,boolean ok,String outcome){
   if(!Boolean.getBoolean("skylyn.research.snapshot")||w.researchBefore==null)return;
   try{
     var row=new LinkedHashMap<String,Object>();row.put("schema",1);
     row.put("actor",w.actor.getUUID().toString());row.put("group",w.group.id.toString());
     row.put("task",w.task.id().toString());row.put("kind",w.selected.offer().kind().name());
     row.put("outcome",outcome);row.put("reported_ok",ok);
     if(w.taskMission!=null)row.put("mission",w.taskMission.toString());
     if(w.selected.item()!=null)row.put("item",w.selected.item());
     row.put("before",w.researchBefore);row.put("after",researchBoundary(w));
     SkyLynMod.LOG.info("SKYLYN_EFFECT "+new com.google.gson.Gson().toJson(row));
   }catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_EFFECT_ERROR end actor="+w.actor.getUUID(),ex);}
   finally{w.researchBefore=null;}
 }
 /** Read-only diagnostics, bounded by existing member/facility/plot limits.
  * Not a new observation source for autonomous decisions. Never loads chunks or opens loot. */
 void researchSnapshot(int serverTick){
   var actors=new ArrayList<Map<String,Object>>();var groups=new ArrayList<Map<String,Object>>();
   var seen=new HashSet<UUID>();
   for(var w:workers.values()){
     var a=w.actor;
     var row=new LinkedHashMap<String,Object>();
     row.put("id",a.getUUID().toString());row.put("group",w.group.id.toString());row.put("profile",w.group.profile.name());
     row.put("world_tick",w.level.getGameTime());row.put("dimension",w.level.dimension().location().toString());
     row.put("alive",a.isAlive()&&!a.isRemoved()&&w.level.getEntity(a.getUUID())==a);row.put("lease_live",live(w));
     row.put("health",a.getHealth());row.put("max_health",a.getMaxHealth());row.put("hunger",a.hunger);
     row.put("pos",List.of(a.getX(),a.getY(),a.getZ()));row.put("phase",w.phase);
     row.put("task",w.task==null?"none":w.task.id().toString());
     row.put("mission",w.group.commitments.current(a.getUUID()).map(m->m.id().toString()).orElse("none"));
     var inventory=a.inventory().stage();row.put("plain_stock",CraftBackend.plainStock(inventory));
     row.put("nutrition",heldNutrition(w,inventory));
     var equipped=new TreeMap<String,String>();
     for(var slot:EquipmentSlot.values()){var stack=a.getItemBySlot(slot);if(!stack.isEmpty())equipped.put(slot.name(),item(stack));}
     row.put("equipment",equipped);actors.add(row);
     if(!seen.add(w.group.id))continue;
     var g=w.group;var group=new LinkedHashMap<String,Object>();group.put("id",g.id.toString());
     if(g.baseSite!=null)group.put("base",List.of(g.baseSite.getX(),g.baseSite.getY(),g.baseSite.getZ()));
     group.put("seed_held",g.heldSeeds);group.put("seed_shared_available",g.sharedSeeds);
     group.put("desired_plots",g.desiredPlots);
     var facilities=new ArrayList<Map<String,Object>>();
     for(var e:new TreeMap<>(g.board.snapshot()).entrySet()){
       var pos=e.getValue();var facility=new LinkedHashMap<String,Object>();facility.put("role",e.getKey());
       facility.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));boolean loaded=g.level.hasChunkAt(pos);facility.put("loaded",loaded);
       if(loaded)facility.put("block",BuiltInRegistries.BLOCK.getKey(g.level.getBlockState(pos).getBlock()).toString());
       facilities.add(facility);
     }
     var stores=new ArrayList<Map<String,Object>>();
     for(var wh:g.warehouses.values()){
       var store=new LinkedHashMap<String,Object>();store.put("id",wh.store().toString());store.put("role",wh.role());
       store.put("pos",List.of(wh.pos().getX(),wh.pos().getY(),wh.pos().getZ()));
       boolean valid=g.level.hasChunkAt(wh.pos())&&g.level.getBlockEntity(wh.pos())==wh.identity()&&!wh.identity().isRemoved()
         &&wh.identity().getClass()==ChestBlockEntity.class&&wh.identity().getLootTable()==null&&g.level.getBlockState(wh.pos()).is(Blocks.CHEST)
         &&g.level.getBlockState(wh.pos()).getValue(ChestBlock.TYPE)==net.minecraft.world.level.block.state.properties.ChestType.SINGLE
         &&!wh.identity().saveWithoutMetadata(g.level.registryAccess()).contains("Lock");
       store.put("observed",valid);if(valid)store.put("plain_stock",CraftBackend.plainStock(StorageExecution.snapshot(wh.identity())));
       stores.add(store);
     }
     var plots=new ArrayList<Map<String,Object>>();
     for(var plot:g.farm.snapshot()){
       var pos=plot.cell();var cell=new LinkedHashMap<String,Object>();cell.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));
       boolean loaded=g.level.hasChunkAt(pos)&&g.level.hasChunkAt(pos.below());cell.put("loaded",loaded);
       if(loaded){var soil=g.level.getBlockState(pos.below());var crop=g.level.getBlockState(pos);
         cell.put("soil",BuiltInRegistries.BLOCK.getKey(soil.getBlock()).toString());
         cell.put("crop",BuiltInRegistries.BLOCK.getKey(crop.getBlock()).toString());}
       plots.add(cell);
     }
     group.put("facilities",facilities);group.put("warehouses",stores);group.put("plots",plots);groups.add(group);
   }
   var data=Map.of("schema",1,"server_tick",serverTick,"actors",actors,"groups",groups);
   SkyLynMod.LOG.info("SKYLYN_STATE "+new com.google.gson.Gson().toJson(data));
 }
 String status(SkyLynMod.Actor a){var w=workers.get(a.getUUID());return w==null?"no production lease":"group="+w.group.id+" profile="+w.group.profile+" mission="+w.group.commitments.current(a.getUUID()).map(m->m.goal().key()+" "+m.progress()+"/"+m.goal().quantity()).orElse("guard")+" phase="+w.phase+" action="+a.visualAction()+" task="+(w.task==null?"none":w.task.id()+" "+w.task.offer().identity())+" observed="+w.resources.size()+" shared_observed="+w.group.resources.size()+" roads="+w.group.traffic.size()+" warehouses="+w.warehouses.size()+" aid="+(w.group.aidRequest==null?"none":w.group.aidRequest.state()+":"+w.group.aidRequest.remaining())+" farm="+w.group.farm.planted()+"/"+w.group.desiredPlots+" movement="+move.diagnostic(a)+" until="+w.expires;}
 private static boolean live(Worker w){var a=w.actor;var l=w.level;return !w.revoked&&a.autonomous&&a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a&&l.getGameTime()<=w.expires;}
 private static boolean inside(Worker w,BlockPos p){return Math.abs(p.getX()-w.home.getX())<=HORIZONTAL&&Math.abs(p.getZ()-w.home.getZ())<=HORIZONTAL&&p.getY()-w.home.getY()<=ABOVE&&w.home.getY()-p.getY()<=BELOW;}
 private static boolean known(Worker w,BlockPos p){return inside(w,p)&&!w.level.isOutsideBuildHeight(p)&&w.level.hasChunkAt(p)&&w.level.getWorldBorder().isWithinBounds(p);}
 /** Explicit selected region is necessary but not sufficient. Buffer known human edits and recheck every mutation. */
 private static boolean land(Worker w,BlockPos p){
   return !TemporarySupportSession.protects(w.level,p)&&baseLand(w,p);
 }
 private static boolean baseLand(Worker w,BlockPos p){
   if(!known(w,p)||!w.level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING))return false;
   for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1})for(int dy:new int[]{-1,1})
     if(!known(w,p.offset(dx,dy,dz)))return false;
   if(HumanProtection.protectedNear(w.level,p)||w.group.context.guarded(contextPos(p)))return false;
   return true;
 }
 private static ContextJournal.Pos contextPos(BlockPos p){return new ContextJournal.Pos(p.getX(),p.getY(),p.getZ());}
 private static boolean sight(Worker w,BlockPos p,boolean air){return sight(w,p,air,false);}
 private static boolean walkSight(Worker w,BlockPos p){return sight(w,p,true,true);}
 private static boolean sight(Worker w,BlockPos p,boolean air,boolean walking){
   if(!known(w,p)||w.actor.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>100)return false;
   // Do not trace through unloaded chunks.
   var from=w.actor.blockPosition();
   for(int x=Math.min(from.getX(),p.getX())>>4;x<=(Math.max(from.getX(),p.getX())>>4);x++)
    for(int z=Math.min(from.getZ(),p.getZ())>>4;z<=(Math.max(from.getZ(),p.getZ())>>4);z++)
     if(!w.level.hasChunkAt(new BlockPos(x*16,p.getY(),z*16)))return false;
   var hit=w.level.clip(new ClipContext(w.actor.getEyePosition(),Vec3.atCenterOf(p),walking?ClipContext.Block.COLLIDER:ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,w.actor));
   return air?hit.getType()==HitResult.Type.MISS:hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(p);
 }
 private static boolean walkStand(Worker w,BlockPos p){return known(w,p)&&known(w,p.above())&&known(w,p.below())&&MoveSession.stand(w.level,p);}
 private static boolean stand(Worker w,BlockPos p){
   if(!known(w,p)||!known(w,p.above())||!known(w,p.below()))return false;
   var l=w.level;var floor=l.getBlockState(p.below());
   return l.getBlockState(p).isAir()&&l.getBlockState(p.above()).isAir()&&floor.isFaceSturdy(l,p.below(),Direction.UP)&&floor.getFluidState().isEmpty()&&!floor.is(Blocks.MAGMA_BLOCK);
 }
 private static boolean reach(Worker w,BlockPos p,boolean air){return w.actor.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))<=9&&sight(w,p,air);}
 private String claim(Worker w,BlockPos p){return w.level.dimension().location()+":"+p.asLong();}
 private void halt(Worker w){
   if(w.support!=null){
     w.support.abandon();
     if(w.support.remaining()>0)report(w,"SUPPORT_RETAINED","base="+w.support.base().toShortString()+" blocks="+w.support.remaining()+" reason="+w.support.failure()+" no_automatic_replay=true");
     w.support=null;
   }
   move.stop(w.actor);mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());pickup.stop(w.actor);production.stop(w.actor);combat.stop(w.actor);smelt.stop(w.actor);}
 /** Experimental keep-inventory respawn: cancel a lethal event only after finding a safe
  * original spawn-area cell. No replacement entity, copied inventory or fresh lease. */
 boolean respawn(SkyLynMod.Actor a){
   var old=workers.get(a.getUUID());
   if(old==null||!a.autonomous||a.isRemoved()||a.level()!=old.level||old.level.getGameTime()>old.expires)return false;
   var level=old.level;BlockPos dest=null;
   outer:for(int radius=0;radius<=4;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
     if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
     for(int dy:new int[]{0,1,-1,2,-2,3,-3}){
       var p=old.home.offset(dx,dy,dz);
       if(!known(old,p)||!known(old,p.above())||!known(old,p.below())||!MoveSession.stand(level,p)||TemporarySupportSession.protects(level,p.below())||TemporarySupportSession.foreignColumn(level,p,a.getUUID()))continue;
       var box=a.getBoundingBox().move(p.getX()+.5-a.getX(),p.getY()-a.getY(),p.getZ()+.5-a.getZ());
       if(!level.noCollision(a,box)||!level.getEntities(a,box.inflate(.1)).isEmpty())continue;
       dest=p.immutable();break outer;
     }
   }
   if(dest==null){report(old,"RESPAWN_BLOCKED","no safe loaded original spawn cell; normal death");return false;}
   var before=a.inventory().stage();var equipment=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
   for(var slot:EquipmentSlot.values())equipment.put(slot,a.getItemBySlot(slot).copy());
   long expiry=old.expires;
   revoke(a); // all previous reservations, action handles and missions are released
   a.setHealth(a.getMaxHealth());a.hunger=20;a.hungerTicks=0;a.setRemainingFireTicks(0);a.fallDistance=0;
   a.setDeltaMovement(Vec3.ZERO);a.moveTo(dest.getX()+.5,dest.getY(),dest.getZ()+.5,a.getYRot(),0);
   a.recoveryCheckpoint=null;
   boolean restored=grant(a,old.group,old.home,false);
   if(restored)workers.get(a.getUUID()).expires=expiry;
   boolean inventoryEqual=StorageExecution.same(before,a.inventory().stage());
   boolean equipmentEqual=equipment.entrySet().stream().allMatch(e->ItemStack.matches(e.getValue(),a.getItemBySlot(e.getKey())));
   var receipt=new LinkedHashMap<String,Object>();
   receipt.put("actor",a.getUUID().toString());receipt.put("group",old.group.id.toString());receipt.put("server_tick",level.getServer().getTickCount());
   receipt.put("home",List.of(old.home.getX(),old.home.getY(),old.home.getZ()));receipt.put("site",List.of(dest.getX(),dest.getY(),dest.getZ()));
   receipt.put("lease_restored",restored);receipt.put("inventory_equal",inventoryEqual);receipt.put("equipment_equal",equipmentEqual);
   receipt.put("expiry_unchanged",restored&&workers.get(a.getUUID()).expires==expiry);
   receipt.put("health",a.getHealth());receipt.put("hunger",a.hunger);
   SkyLynMod.LOG.info("SKYLYN_RESPAWN "+new com.google.gson.Gson().toJson(receipt));
   if(!inventoryEqual||!equipmentEqual){SkyLynMod.LOG.warn("SKYLYN_RESPAWN_UNCONFIRMED actor="+a.getUUID());if(restored)revoke(a);}
   return true;
 }
 void revoke(SkyLynMod.Actor a){
   var w=workers.remove(a.getUUID());if(w==null)return;w.revoked=true;move.clearBoundary(a);
   if(w.actor.recoveryCheckpoint==null||w.actor.recoveryCheckpoint.cargo()!=RecoveryRecord.CargoState.UNKNOWN)captureRecovery(w,false);
   if(w.group.heat!=null&&w.group.heat.work().actor().equals(a.getUUID())){var h=w.group.heat;h.work().abandon();w.group.heat=null;report(w,"HEAT_ABANDONED","batch="+h.work().id()+" native contents retained");}
   cancelAid(w,"production lease lost");cancelRelay(w,"production lease lost");closeMission(w,SettlementCommitments.State.REVOKED,"production lease lost");if(w.adviceFuture!=null)w.adviceFuture.cancel(true);if(w.aidFuture!=null)w.aidFuture.cancel(true);w.group.stock.releaseActor(a.getUUID());halt(w);w.group.board.releaseActor(a.getUUID());a.clearPresentation(a.visualAction());if(w.task!=null)ledger.finish(w.task);w.task=null;a.autonomous=false;report(w,"REVOKED","production lease lost");
 }
 void close(){for(var w:List.copyOf(workers.values()))revoke(w.actor);TemporarySupportSession.clearReservations();memory.close();}
 /** Run before all native jobs each tick, so stale authority cannot submit. */
 void beforeTick(){
   for(var w:List.copyOf(workers.values())){
     if(!live(w)){revoke(w.actor);continue;}
     if(!inside(w,w.actor.blockPosition())){revoke(w.actor);continue;}
     if(w.task!=null&&w.support!=null&&w.support.state()==TemporarySupportSession.State.READY&&!w.support.readySafe()){
       finish(w,false,"SUPPORT_CHANGED_BEFORE_ACTION");continue;
     }
     if(w.task!=null&&w.selected.offer().kind()==WorkDirector.Kind.DEFEND&&w.selected.enemy()!=null&&w.selected.enemy().isAlive()&&!inside(w,w.selected.enemy().blockPosition())){
       finish(w,false,"THREAT_LEFT_SCOPE");continue;
     }
     if(w.task!=null&&w.harvestProcess!=null&&w.phase.equals("MINING")&&(!processLive(w)||w.activeResourcePos==null||!resourceSurfaceSafe(w,w.activeResourcePos))){
       finish(w,false,"RESOURCE_PROCESS_AUTHORITY_LOST");continue;
     }
     if(w.task!=null&&w.activeResourcePos!=null&&(w.phase.equals("MINING")||w.phase.equals("RESOURCE_APPROACH")||w.phase.equals("SUPPORT_ASCEND"))&&(!land(w,w.activeResourcePos)||!resourceSurfaceSafe(w,w.activeResourcePos))){
       finish(w,false,"RESOURCE_LAND_REVOKED");continue;
     }
     if(w.task!=null&&w.selected.pos()!=null&&w.selected.offer().kind()!=WorkDirector.Kind.SCOUT&&!(w.harvestProcess!=null&&w.batchRemoved>0)&&!land(w,w.selected.pos())){
       finish(w,false,"LAND_REVOKED");continue;
     }
     if(w.task!=null&&w.activeAidDependency!=null&&!aidDependencyLive(w,w.activeAidDependency)){finish(w,false,"AID_REQUEST_CHANGED");continue;}
      if(w.aid!=null&&!aidLive(w)){finish(w,false,"AID_AUTHORITY_LOST");continue;}
      if(w.relay!=null&&!relayLive(w)){finish(w,false,"RELAY_AUTHORITY_LOST");continue;}
      if(w.task!=null&&w.stockClaim!=null&&!w.group.stock.current(w.stockClaim,w.level.getGameTime())){finish(w,false,"STOCK_CLAIM_EXPIRED");continue;}
     if(w.task!=null&&w.buildRole!=null&&!w.group.board.reserve(w.buildRole,w.actor.getUUID(),w.level.getGameTime(),w.level.getGameTime()+300)){finish(w,false,"FACILITY_ALREADY_AVAILABLE");continue;}
     if(w.group.heat!=null&&w.group.heat.work().actor().equals(w.actor.getUUID())){var h=w.group.heat;h.work().expire(w.level.getGameTime());if(h.work().state()==HeatWork.State.ABANDONED||!land(w,h.pos())||!w.group.board.site("furnace").filter(h.pos()::equals).isPresent()){h.work().abandon();w.group.heat=null;report(w,"HEAT_ABANDONED","batch="+h.work().id()+" expired or authorization lost; native contents retained");}}
     var p=w.actor.blockPosition().immutable();
     if(!p.equals(w.last)&&w.actor.onGround()){
       if(w.traffic.size()<4096||w.traffic.containsKey(p))w.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       if(w.group.traffic.size()<4096||w.group.traffic.containsKey(p))w.group.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       if(w.last!=null&&Math.abs(w.last.getX()-p.getX())+Math.abs(w.last.getZ()-p.getZ())==1&&Math.abs(w.last.getY()-p.getY())<=1)w.group.travel.traveled(w.last,p,w.level.getGameTime());
       w.group.frontier.arrived(p, w.level.getGameTime());remember(w,WorldMemory.Kind.VISIT,p,"walked");w.last=p;
     }
   }
 }
 void tick(){
   if(workers.isEmpty())return;
   long phaseStart=System.nanoTime();
   var ws=List.copyOf(workers.values());
   // L3 progress is polled for every active actor each tick. Heavy decisions/observation are separately bounded.
   for(var w:ws){
     if(!live(w))continue;long now=w.level.getGameTime();
     long elapsed=Math.max(0,now-w.sample);
     if(w.sample!=0){long total=w.actor.hungerTicks+Math.min(elapsed,200);w.actor.hungerTicks=(int)(total%600);if(total>=600)w.actor.hunger=Math.max(0,w.actor.hunger-(int)(total/600));}
     w.sample=now;
     try{
       if(w.actor.hunger==0&&now-w.lastStarve>=80){w.lastStarve=now;w.actor.hurt(w.level.damageSources().starve(),1.0f);if(!live(w))continue;}
       // Stagger threat sensing (up to four ticks) instead of one actor every N ticks.
       if(now-w.lastThreatCheck>=4&&(Math.floorMod(w.actor.getUUID().hashCode(),4)==Math.floorMod(now,4)||now-w.lastThreatCheck>=8)){
         w.cachedThreat=threat(w);w.lastThreatCheck=now;
       }
       var threat=w.cachedThreat;if(threat!=null&&!threat.isAlive())threat=w.cachedThreat=null;
       if(threat==null&&w.actor.hunger>=18&&w.actor.getHealth()<w.actor.getMaxHealth()&&now-w.lastHeal>=200){w.lastHeal=now;w.actor.hunger--;w.actor.heal(1.0f);}
       if(threat!=null&&w.task!=null&&w.selected.offer().kind()!=WorkDirector.Kind.DEFEND&&w.selected.offer().kind()!=WorkDirector.Kind.EVADE)
         finish(w,false,"PREEMPTED_BY_THREAT");
       if(threat==null&&w.task!=null&&w.actor.hunger<=7&&w.selected.offer().kind()!=WorkDirector.Kind.EAT&&w.selected.offer().kind()!=WorkDirector.Kind.DEFEND&&w.selected.offer().kind()!=WorkDirector.Kind.EVADE&&FoodExecution.choose(w.actor,16).isPresent())
         finish(w,false,"PREEMPTED_BY_NUTRITION");
       if(w.task!=null)advance(w);
       if(now-w.lastHeartbeat>=100){w.lastHeartbeat=now;report(w,"OBSERVE","phase="+w.phase+" action="+w.actor.visualAction()+" movement="+move.diagnostic(w.actor)+" hunger="+w.actor.hunger+" hp="+w.actor.getHealth()+" ground="+w.actor.onGround()+" water="+w.actor.isInWater()+" resources="+w.resources.size()+" shared_resources="+w.group.resources.size()+" production="+production.status(w.actor)+" pickup="+pickup.status(w.actor));}
     }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else report(w,"ERROR",ex.getClass().getSimpleName());}
   }
   progressNs+=System.nanoTime()-phaseStart;phaseStart=System.nanoTime();
   // Fixed global sensing budget, near-first. Never perform a full volume scan per actor in one tick.
   for(var w:observations.slice(ws,2))if(live(w))try{observe(w);}catch(RuntimeException ex){report(w,"OBSERVE_ERROR",ex.getClass().getSimpleName());}
   observationNs+=System.nanoTime()-phaseStart;phaseStart=System.nanoTime();
   var ready=ws.stream().filter(w->live(w)&&w.task==null&&w.actor.onGround()&&!w.actor.isInWater()&&(w.cachedThreat!=null||w.level.getGameTime()>=w.nextDecision)).toList();
   // A separate urgent slot does not starve routine decisions.
   var urgentNow=urgent.slice(ready.stream().filter(w->w.cachedThreat!=null).toList(),1);
   var admitted=new ArrayList<Worker>(urgentNow);admitted.addAll(decisions.slice(ready.stream().filter(w->!urgentNow.contains(w)).toList(),2));
   for(var w:admitted)try{
     choose(w,w.cachedThreat);if(w.task==null)w.nextDecision=w.level.getGameTime()+5;
   }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else{w.nextDecision=w.level.getGameTime()+10;report(w,"ERROR",ex.getClass().getSimpleName());}}
   decisionNs+=System.nanoTime()-phaseStart;
 }
 private long progressNs,observationNs,decisionNs;
 /** Wall-clock costs of overlapping responsibilities, not independent L0-L4 costs. */
 void reportResearchCosts(int tick,int samples,long snapshotNs,boolean enabled){
   if(enabled&&samples>0&&size()>0){
     SkyLynMod.LOG.info("SKYLYN_COST tick={} progress_avg_ms={} observation_avg_ms={} decision_avg_ms={} snapshot_ms={}",
       tick,progressNs/(samples*1000000.0),observationNs/(samples*1000000.0),decisionNs/(samples*1000000.0),snapshotNs/1000000.0);
   }
   progressNs=observationNs=decisionNs=0;
 }
 private static Mob threat(Worker w){
   Mob best=null;double dist=64;
   for(var m:w.level.getEntitiesOfClass(Mob.class,w.actor.getBoundingBox().inflate(8),e->e instanceof Enemy&&e.isAlive()&&w.actor.hasLineOfSight(e))){
     double d=w.actor.distanceToSqr(m);if(d<dist){best=m;dist=d;}
   }return best;
 }
 private static String id(BlockState state){return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();}
 private static String item(ItemStack stack){return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}
 private static boolean naturalLog(Worker w,BlockPos p){
   // Conservative domain recognizer: visible canopy in the immediate column/neighborhood.
   for(int dy=1;dy<=5;dy++)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
     var q=p.offset(dx,dy,dz);
     if(known(w,q)&&w.level.getBlockState(q).is(BlockTags.LEAVES)&&sight(w,q,false))return true;
   }return false;
 }
 private static String resource(Worker w,BlockPos p,BlockState s){
   if(s.hasBlockEntity()||!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft"))return null;
   if(s.is(BlockTags.LOGS))return naturalLog(w,p)?id(s):null;
   if(s.is(Blocks.SWEET_BERRY_BUSH)&&s.getValue(SweetBerryBushBlock.AGE)>=2)return "minecraft:sweet_berries";
   if(s.is(Blocks.SHORT_GRASS))return "minecraft:wheat_seeds";
   return MiningResources.mineral(s);
 }
 /** Slice observation work; no omniscient mining through walls. */
 private static WorldMemory.Pos memoryPos(BlockPos p){return new WorldMemory.Pos(p.getX(),p.getY(),p.getZ());}
  private static BlockPos blockPos(WorldMemory.Pos p){return new BlockPos(p.x(),p.y(),p.z());}
  private WorldMemory.Journal journal(Worker w){return w.group.memoryKey==null?null:memory.journal(w.group.memoryKey);}
  private void remember(Worker w,WorldMemory.Kind kind,BlockPos p,String detail){
    var j=journal(w);if(j!=null&&j.remember(new WorldMemory.Hint(kind,memoryPos(p),detail,w.level.getGameTime())))memory.changed();
  }
  private void forget(Worker w,WorldMemory.Kind kind,BlockPos p){
    var j=journal(w);if(j!=null){j.forget(kind,memoryPos(p));memory.changed();}
  }
  /** Up to four historical probes replace ordinary scan slots; fresh observations alone enter live ledgers. */
  private List<BlockPos> memoryProbes(Worker w,BlockPos origin,long now){
    var j=journal(w);if(j==null)return List.of();
    var result=new ArrayList<BlockPos>();var hints=new ArrayList<WorldMemory.Hint>();
    for(var kind:List.of(WorldMemory.Kind.RESOURCE,WorldMemory.Kind.WATER,WorldMemory.Kind.FACILITY)){
      for(var h:j.nearby(kind,memoryPos(origin),10,now,32)){
        var p=blockPos(h.pos());
        if(!known(w,p)||kind==WorldMemory.Kind.FACILITY&&(!w.group.recoveryEnabled||w.group.board.snapshot().containsValue(p))||kind==WorldMemory.Kind.RESOURCE&&w.group.resources.containsKey(p)||kind==WorldMemory.Kind.WATER&&w.group.water.containsKey(p))continue;
        hints.add(h);
      }
    }
    if(hints.isEmpty())return List.of();
    for(int i=0;i<Math.min(4,hints.size());i++){
      var h=hints.get(Math.floorMod(w.memoryCursor++,hints.size()));var p=blockPos(h.pos());
      if(!result.contains(p))result.add(p);
    }
    return result;
  }
  private void contextFact(Worker w,BlockPos p,ContextJournal.Signal signal,long now){
    remember(w,WorldMemory.Kind.CONTEXT,p,signal.name());
   if(w.group.context.observe(new ContextJournal.Fact(contextPos(p),signal,w.actor.getUUID(),now))&&signal!=ContextJournal.Signal.EXPOSED_STONE&&signal!=ContextJournal.Signal.DARK_AIR)
     report(w,"CONTEXT_OBSERVED","signal="+signal+" site="+p.toShortString()+" observation_only=true");
 }
 private boolean furnaceAuthorized(Worker w,BlockPos p){
   if(!land(w,p)||!w.group.board.site("furnace").filter(p::equals).isPresent()||!w.level.getBlockState(p).is(Blocks.FURNACE))return false;
   if(w.group.sponsor==null)return true;
   var marker=RecoveryNbt.marker(w.level.getBlockEntity(p));
   return markerMatches(w,marker,p)&&marker.role().equals("furnace")&&marker.token().equals(w.group.furnaceToken);
 }
 private boolean markerMatches(Worker w,RecoveryRecord.Facility marker,BlockPos p){
   return marker!=null&&w.actor.recoveryIdentity!=null&&marker.matches(w.actor.recoveryIdentity,w.level.dimension().location().toString(),memoryPos(p));
 }
 private void markFacility(Worker w,BlockPos p,String role,UUID token){
   if(w.actor.recoveryIdentity==null)return;
   var be=w.level.getBlockEntity(p);if(be==null)return;
   RecoveryNbt.mark(be,new RecoveryRecord.Facility(w.group.id,w.group.sponsor,token,w.level.dimension().location().toString(),memoryPos(p),role));
 }
 /** A matching marker is only an identity hint. Require fresh reach, current land and block checks
  * and no other registration/claim before the board accepts a replacement session registry. */
 private boolean recoverFacility(Worker w,BlockPos p,BlockState state){
   if(!w.group.recoveryEnabled||!state.is(Blocks.CHEST)&&!state.is(Blocks.FURNACE)||!sight(w,p,false))return false;
   var be=w.level.getBlockEntity(p);var marker=RecoveryNbt.marker(be);
   if(!markerMatches(w,marker,p)||HumanProtection.protectedNear(w.level,p))return false;
   String role=marker.role();
   if(state.is(Blocks.CHEST)==role.equals("furnace"))return false;
   if(w.group.board.site(role).isPresent())return w.group.board.site(role).filter(p::equals).isPresent();
   if(!land(w,p)||!reach(w,p,false)||!ledger.free(claim(w,p)))return true; // no claim or inventory read
   w.group.board.expire(w.level.getGameTime());
   if(state.is(Blocks.CHEST)&&!role.equals("furnace")){
     var chest=StorageExecution.visible(w.actor,w.level,p).orElse(null);
     if(chest==null||chest!=be||!markerMatches(w,RecoveryNbt.marker(chest),p))return false;
     if(w.group.warehouses.values().stream().anyMatch(x->x.store().equals(marker.token())))return false;
     if(w.group.board.recover(role,p.immutable(),true)){
       var wh=new Warehouse(marker.token(),p.immutable(),chest,role,WarehouseNetwork.category(role),new HashMap<>());
       w.group.warehouses.put(role,wh);w.warehouses.put(role,wh);
       observeWarehouse(w,wh,StorageExecution.snapshot(chest),w.level.getGameTime());
       w.group.planDirty=true;remember(w,WorldMemory.Kind.FACILITY,p,role);
       report(w,"RECOVERY_FACILITY","role="+role+" site="+p.toShortString()+" store="+marker.token()+" stock=fresh");
     }
     return true;
   }
   if(state.is(Blocks.FURNACE)&&role.equals("furnace")){
     var furnace=FurnaceBackend.access(w.actor,p);
     if(furnace==null||furnace!=be)return false;
     // Unfinished native cooking is never reconstructed from a saved task. Leave its slots untouched.
     if(!furnace.getItem(0).isEmpty()||!furnace.getItem(1).isEmpty()||!furnace.getItem(2).isEmpty()||state.getValue(AbstractFurnaceBlock.LIT)){
       if(w.group.recoveryDeferred.size()<64&&w.group.recoveryDeferred.add(marker.token()))
         report(w,"RECOVERY_DEFERRED","role=furnace site="+p.toShortString()+" reason=native_contents_or_heat retained=true");
       return true;
     }
     if(w.group.board.recover(role,p.immutable(),true)){
       w.furnace=p.immutable();w.group.furnaceToken=marker.token();w.group.planDirty=true;remember(w,WorldMemory.Kind.FACILITY,p,role);
       report(w,"RECOVERY_FACILITY","role=furnace site="+p.toShortString()+" stock=empty");
     }
     return true;
   }
   return false;
 }
 private void surveyFact(Worker w,SurveyEvidence.Topic topic,BlockPos p){
   String key=topic.name()+":"+p.asLong();
   boolean novel=w.group.surveyFacts.remove(key)==null;
   w.group.surveyFacts.put(key,w.level.getGameTime());
   while(w.group.surveyFacts.size()>4096)w.group.surveyFacts.remove(w.group.surveyFacts.keySet().iterator().next());
   if(w.surveyEvidence!=null)w.surveyEvidence.observe(topic,Long.toString(p.asLong()),novel);
 }
 private String surveyFocus(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m!=null){
     var g=m.goal();
     if(g.purpose()==Purpose.CULTIVATE)return "cultivate";
     if(g.purpose()==Purpose.SUPPLY&&Set.of("materials","minerals","food").contains(g.subject()))return g.subject();
     if(g.purpose()==Purpose.FACILITY)return "materials";
     if(g.purpose()==Purpose.EQUIP)return w.group.resources.values().stream().anyMatch(x->x.state().is(BlockTags.LOGS))?"minerals":"materials";
   }
   if(w.group.farm.planted()<w.group.desiredPlots&&w.group.water.isEmpty())return "cultivate";
   if(w.group.materialNeed>0&&w.group.resources.values().stream().noneMatch(x->x.state().is(BlockTags.LOGS)))return "materials";
   if(w.group.mineralNeed>0)return "minerals";
   if(w.group.foodNeed>0)return "food";
   return "frontier";
 }
 private void observe(Worker w){
   var now=w.level.getGameTime();var origin=w.actor.blockPosition();
   w.resources.values().removeIf(s->now-s.at()>400||!known(w,s.pos()));
   w.group.resources.values().removeIf(s->now-s.at()>400);w.group.water.entrySet().removeIf(e->now-e.getValue()>1200);w.group.seeds.entrySet().removeIf(e->now-e.getValue()>400);
   if(w.scanOrigin==null||origin.distSqr(w.scanOrigin)>9){w.scanOrigin=origin.immutable();w.scan=0;}
   int extra=0;
   for(var resident:w.level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,w.actor.getBoundingBox().inflate(8),x->x.isAlive())){
     if(extra++>=4)break;if(known(w,resident.blockPosition())&&w.actor.hasLineOfSight(resident))contextFact(w,resident.blockPosition(),ContextJournal.Signal.RESIDENT,now);
   }
   int cues=0;var ownedSites=new HashSet<>(w.group.board.snapshot().values());var probes=memoryProbes(w,origin,now);
   if(w.surveyEvidence!=null)w.surveyEvidence.sample();
   for(int n=0;n<48;n++){
     var p=n<probes.size()?probes.get(n):w.scanOrigin.offset(SENSE_OFFSETS.get(Math.floorMod(w.scan++,SENSE_OFFSETS.size())));
     if(!known(w,p))continue;
     var state=w.level.getBlockState(p);
      // Historical hints are not evidence. A visible contradiction clears only the old hint.
      if(n<probes.size()&&sight(w,p,state.isAir())){
        var j=journal(w);
        if(j!=null){
          var old=j.at(WorldMemory.Kind.RESOURCE,memoryPos(p),now).orElse(null);
          if(old!=null&&!Objects.equals(old.detail(),resource(w,p,state))){forget(w,WorldMemory.Kind.RESOURCE,p);report(w,"MEMORY_RECHECK","kind=RESOURCE site="+p.toShortString()+" outcome=changed");}
          var water=j.at(WorldMemory.Kind.WATER,memoryPos(p),now).orElse(null);
          if(water!=null&&!state.is(Blocks.WATER)){forget(w,WorldMemory.Kind.WATER,p);report(w,"MEMORY_RECHECK","kind=WATER site="+p.toShortString()+" outcome=changed");}
        }
      }
      // Public block identity only. No chest contents, structure registry, or off-screen chunk reads.
     if(recoverFacility(w,p,state))continue;
     ContextJournal.Signal signal=null;
     if(!ownedSites.contains(p)&&!w.group.farm.owns(p)&&!w.group.farm.owns(p.above())){
       if(state.getBlock() instanceof DoorBlock||state.getBlock() instanceof BedBlock)signal=ContextJournal.Signal.ENTRY;
       else if(state.is(Blocks.GLASS)||state.is(Blocks.GLASS_PANE))signal=ContextJournal.Signal.WINDOW;
       else if(state.is(Blocks.CHEST)||state.is(Blocks.FURNACE)||state.is(Blocks.CRAFTING_TABLE))signal=ContextJournal.Signal.FURNITURE;
       else if(state.is(Blocks.SPAWNER))signal=ContextJournal.Signal.SPAWNER;
       else if(state.is(BlockTags.PLANKS))signal=ContextJournal.Signal.TIMBER_BUILDING;
       else if(state.is(Blocks.MOSSY_COBBLESTONE))signal=ContextJournal.Signal.MASONRY;
       else if(MiningResources.mineral(state)!=null&&!MiningResources.mineral(state).contains("cobble"))signal=ContextJournal.Signal.ORE;
       else if(cues<4&&state.is(Blocks.STONE)&&Math.floorMod(p.hashCode(),5)==0)signal=ContextJournal.Signal.EXPOSED_STONE;
       else if(cues<4&&state.isAir()&&Math.floorMod(p.hashCode(),7)==0&&w.level.getBrightness(LightLayer.BLOCK,p)<7&&w.level.getBrightness(LightLayer.SKY,p)<7){
         for(var d:Direction.values()){var adjacent=w.group.resources.get(p.relative(d));if(adjacent!=null&&adjacent.state().is(Blocks.STONE)){signal=ContextJournal.Signal.DARK_AIR;break;}}
       }
     }
     if(signal!=null&&sight(w,p,state.isAir())){contextFact(w,p,signal,now);cues++;}
     if(state.is(Blocks.WATER)){
       if(sight(w,p,true)){
          if(w.group.water.size()<128||w.group.water.containsKey(p))w.group.water.put(p.immutable(),now);
          surveyFact(w,SurveyEvidence.Topic.WATER,p);
          remember(w,WorldMemory.Kind.WATER,p,"minecraft:water");
          if(n<probes.size())report(w,"MEMORY_RECHECK","kind=WATER site="+p.toShortString()+" outcome=observed");
        }continue;
     }
     if(state.is(Blocks.SHORT_GRASS)){
       if(land(w,p)&&sight(w,p,false)){
         if(w.group.seeds.size()<128||w.group.seeds.containsKey(p))w.group.seeds.put(p.immutable(),now);
         surveyFact(w,SurveyEvidence.Topic.SEED,p);
       }continue;
     }
     if(!(MiningResources.allowed(state)||state.is(Blocks.SWEET_BERRY_BUSH)))continue;
     if(!sight(w,p,false)||!land(w,p))continue;
     var shared=w.group.resources.get(p);
     // Reuse a recent semantic observation ONLY after this actor independently confirms state and visibility.
     // Its original timestamp is retained so canopy recognition cannot be extended indefinitely.
     Seen observed=shared!=null&&state.equals(shared.state())&&now-shared.at()<60?shared:null;
     if(observed==null){String output=resource(w,p,state);if(output==null){w.group.resources.remove(p);w.resources.remove(p);continue;}observed=new Seen(p.immutable(),state,output,now);}
     if(w.resources.size()<256||w.resources.containsKey(p))w.resources.put(p.immutable(),observed);
     if(w.group.resources.size()<512||w.group.resources.containsKey(p))w.group.resources.put(p.immutable(),observed);
      if(state.is(BlockTags.LOGS))surveyFact(w,SurveyEvidence.Topic.MATERIAL,p);
      else if(state.is(Blocks.SWEET_BERRY_BUSH))surveyFact(w,SurveyEvidence.Topic.FOOD,p);
      else if(MiningResources.mineral(state)!=null)surveyFact(w,SurveyEvidence.Topic.MINERAL,p);
      remember(w,WorldMemory.Kind.RESOURCE,p,observed.output());
      if(n<probes.size())report(w,"MEMORY_RECHECK","kind=RESOURCE site="+p.toShortString()+" outcome=observed");
   }
 }
 private void probeContinuation(Worker w){
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(mission==null)return;
   long now=w.level.getGameTime();int checked=0;
   for(var c:w.resourceProcess.probes(mission.id(),now)){
     if(checked++>=18)break;var p=new BlockPos(c.x(),c.y(),c.z());
     if(!land(w,p)||p.distSqr(w.actor.blockPosition())>100)continue;
     var state=w.level.getBlockState(p);
     if(!MiningResources.allowed(state)||!sight(w,p,false))continue;
     String output=resource(w,p,state);
     if(output==null||!w.resourceProcess.related(mission.id(),output,c,now))continue;
     var seen=new Seen(p.immutable(),state,output,now);
     if(w.resources.size()<256||w.resources.containsKey(p))w.resources.put(p.immutable(),seen);
     if(w.group.resources.size()<512||w.group.resources.containsKey(p))w.group.resources.put(p.immutable(),seen);
     remember(w,WorldMemory.Kind.RESOURCE,p,output);
   }
 }
 private boolean relatedResource(Worker w,Seen seen){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   var p=seen.pos();
   return m!=null&&w.resourceProcess.related(m.id(),seen.output(),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),w.level.getGameTime());
 }
 /** L3 resource strategy: preserve scarce diamond-capable tools for deposits that need them.
  * L0 compares actual native tool evidence; L4 revalidates the chosen slot before every break. */
 private static ToolAdvisor.Policy miningPolicy(Worker w){
   var reserve=new HashSet<Integer>();
   for(int i=0;i<36;i++){
     var stack=w.actor.inventory().toolAt(i);
     if(!stack.isEmpty()&&stack.isDamageableItem()&&stack.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState()))reserve.add(i);
   }
   return new ToolAdvisor.Policy(OptionalInt.empty(),reserve.size()<=1?reserve:Set.of());
 }
 private static boolean canMine(Worker w,BlockState state){
   if(!state.requiresCorrectToolForDrops())return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).isCorrectToolForDrops(state))return true;
   return false;
 }
 private static int count(Map<String,Integer> stock,String item){return stock.getOrDefault(item,0);}
 private static int hoeSlot(Worker w){
   for(int i=0;i<36;i++){var st=w.actor.inventory().toolAt(i);if(st.getItem() instanceof net.minecraft.world.item.HoeItem&&BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace().equals("minecraft")&&st.isDamageableItem()&&st.getDamageValue()<st.getMaxDamage())return i;}return -1;
 }
 private static boolean hasPick(Worker w){
   if(w.actor.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES))return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).is(net.minecraft.tags.ItemTags.PICKAXES))return true;
   return false;
 }
 private static boolean ironOreTool(Worker w){
   if(w.actor.getMainHandItem().isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState()))return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState()))return true;
   return false;
 }
 private static boolean deepTool(Worker w){return supports(w,Blocks.DIAMOND_ORE.defaultBlockState());}
 private static boolean supports(Worker w,BlockState probe){
   if(w.actor.getMainHandItem().isCorrectToolForDrops(probe))return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).isCorrectToolForDrops(probe))return true;return false;
 }
 private static List<String> pickTargets(Worker w,RecipeNeedAdvisor.Index index,BlockState probe){
   if(!index.revision().equals(w.group.toolRevision)){
     w.group.pickOutputs=index.outputs().stream().filter(name->{var id=net.minecraft.resources.ResourceLocation.tryParse(name);return id!=null&&id.getNamespace().equals("minecraft")&&BuiltInRegistries.ITEM.containsKey(id)&&new ItemStack(BuiltInRegistries.ITEM.get(id)).is(net.minecraft.tags.ItemTags.PICKAXES);}).sorted().toList();w.group.toolRevision=index.revision();
   }
   return w.group.pickOutputs.stream().filter(name->new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(name))).isCorrectToolForDrops(probe))
     .sorted(Comparator.<String>comparingDouble(name->new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(name))).getDestroySpeed(probe)).thenComparing(name->name)).limit(2).toList();
 }
 private static boolean weapon(Worker w){
   if(w.actor.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS))return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).is(net.minecraft.tags.ItemTags.SWORDS))return true;
   return false;
 }
 private void offer(List<Candidate> out,Worker w,WorkDirector.Kind kind,String target,BlockPos pos,String item,int quantity,double benefit,double effort,Mob enemy,UUID drop,boolean exclusive){
   String claim=drop!=null?w.level.dimension().location()+":drop:"+drop:exclusive&&pos!=null?claim(w,pos):null;
   if(!ledger.free(claim))return;
   out.add(new Candidate(new WorkDirector.Offer(kind,target,benefit,effort,true,true),pos,item,quantity,enemy,drop,claim));
 }
 private static String roleForItem(String item){
   return "minecraft:crafting_table".equals(item)?"table":"minecraft:furnace".equals(item)?"furnace":null;
 }
 private static boolean canBuild(Worker w,String role){return role!=null&&!w.group.commitments.facilityAssigned(role,w.actor.getUUID())&&w.group.board.mayBuild(role,w.actor.getUUID(),w.level.getGameTime());}
 private static String chestRole(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m!=null&&m.goal().purpose()==Purpose.FACILITY&&WarehouseNetwork.storageRole(m.goal().subject())&&canBuild(w,m.goal().subject()))return m.goal().subject();
   for(var g:w.group.goals)if(g.purpose()==Purpose.FACILITY&&WarehouseNetwork.storageRole(g.subject())&&canBuild(w,g.subject()))return g.subject();
   return null;
 }
 private static String constructionRole(Worker w,Candidate c){
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     if("minecraft:chest".equals(c.item()))return c.offer().target().split(":",2)[0];
     return roleForItem(c.item());
   }
   if(c.offer().kind()==WorkDirector.Kind.PRODUCE){
     if("minecraft:chest".equals(c.item()))return chestRole(w);
     return roleForItem(c.item());
   }
   return null;
 }
 private void refreshFacilities(Worker w){
   var g=w.group;g.board.expire(w.level.getGameTime());
   for(var entry:g.board.snapshot().entrySet()){
     var p=entry.getValue();if(!w.level.hasChunkAt(p))continue;
     var block=w.level.getBlockState(p);String role=entry.getKey();var warehouse=g.warehouses.get(role);
     boolean valid=role.equals("table")?block.is(Blocks.CRAFTING_TABLE):role.equals("furnace")?block.is(Blocks.FURNACE):warehouse!=null&&block.is(Blocks.CHEST)&&w.level.getBlockEntity(p)==warehouse.identity()&&!warehouse.identity().isRemoved();
     if(valid&&g.sponsor!=null&&!role.equals("table")){
       var marker=RecoveryNbt.marker(w.level.getBlockEntity(p));
       valid=marker!=null&&marker.group().equals(g.id)&&marker.sponsor().equals(g.sponsor)&&marker.dimension().equals(w.level.dimension().location().toString())
         &&marker.pos().equals(memoryPos(p))&&marker.role().equals(role)&&(role.equals("furnace")?marker.token().equals(g.furnaceToken):warehouse!=null&&marker.token().equals(warehouse.store()));
     }
     if(!valid||HumanProtection.protectedNear(w.level,p)){g.board.invalidate(role,p);forget(w,WorldMemory.Kind.FACILITY,p);g.warehouses.remove(role);if(warehouse!=null){g.stock.invalidate(warehouse.store());g.saturatedStores.remove(warehouse.store());g.playerAccess.remove(warehouse.store());g.emptySlots.remove(warehouse.store());g.capacities.remove(warehouse.store());g.relayLocks.invalidate(warehouse.store());}g.planDirty=true;report(w,"FACILITY_INVALID","role="+role+" site="+p.toShortString());}
   }
   w.station=g.board.site("table").filter(p->land(w,p)).orElse(null);
   w.furnace=g.board.site("furnace").filter(p->land(w,p)).orElse(null);
   w.warehouses.clear();for(var e:g.warehouses.entrySet())if(warehouseLive(w,e.getValue()))w.warehouses.put(e.getKey(),e.getValue());
 }
 private static String category(Worker w,ItemStack stack){
   if(FoodExecution.inspect(w.actor,0,stack).isPresent())return "food";
   if(stack.is(net.minecraft.tags.ItemTags.LOGS)||stack.is(net.minecraft.tags.ItemTags.PLANKS))return "materials";
   if(stack.is(Items.COBBLESTONE)||stack.is(Items.COBBLED_DEEPSLATE)||stack.is(Items.COAL)||stack.is(Items.CHARCOAL)||stack.is(Items.RAW_IRON)||stack.is(Items.IRON_INGOT)||stack.is(Items.RAW_COPPER)||stack.is(Items.COPPER_INGOT)||stack.is(Items.RAW_GOLD)||stack.is(Items.GOLD_INGOT)||stack.is(Items.DIAMOND)||stack.is(Items.REDSTONE)||stack.is(Items.LAPIS_LAZULI))return "minerals";
   if(stack.isEmpty()||!stack.getComponentsPatch().isEmpty()||stack.is(net.minecraft.tags.ItemTags.PICKAXES)||stack.is(net.minecraft.tags.ItemTags.SWORDS)||stack.getItem() instanceof net.minecraft.world.item.HoeItem||stack.is(Items.CRAFTING_TABLE)||stack.is(Items.CHEST)||stack.is(Items.FURNACE)||stack.is(Items.TORCH))return null;
   return "general";
 }
 /** L0 demand advice over local inventory and current capability. Vanilla trial recipe budgets, not universal rules. */
 private static int plannedKeep(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m==null||w.adviceKey==null||!w.adviceKey.stock().equals(CraftBackend.plainStock(inv)))return 0;
   return w.advice.stream().filter(x->(x.status()==RecipeNeedAdvisor.Status.FOUND||x.status()==RecipeNeedAdvisor.Status.PARTIAL)&&x.root().goal().equals(m.goal().key())).mapToInt(x->x.heldRequired().getOrDefault(item(s),0)).max().orElse(0);
 }
 private static int reserve(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv){
   String role=category(w,s);if(role==null)return Integer.MAX_VALUE;
   if(s.is(Items.WHEAT_SEEDS)){
     boolean cultivating=w.group.commitments.current(w.actor.getUUID()).filter(m->m.goal().purpose()==Purpose.CULTIVATE).isPresent();
     boolean sharedStore=w.group.warehouses.values().stream().anyMatch(wh->wh.category().equals("general"));
     return CultivationSupplyAdvisor.retention(w.group.desiredPlots,w.group.farm.planted(),cultivating,hoeSlot(w)>=0,sharedStore);
   }
   if(s.is(Items.WHEAT)){
     int need=(w.group.foodNeed+Math.max(1,w.group.memberCount)-1)/Math.max(1,w.group.memberCount);
     return w.group.foodIndex==null?Math.min(16,count(CraftBackend.plainStock(inv),item(s))):Math.min(64,w.group.foodIndex.inputForEffect(item(s),w.group.foodEffects,need).orElse(0));
   }
   if(role.equals("food")){
     var f=FoodExecution.inspect(w.actor,0,s).orElseThrow();int other=0;
     for(int i=0;i<inv.getContainerSize();i++){var t=inv.getItem(i);if(!item(t).equals(item(s)))other+=FoodExecution.inspect(w.actor,i,t).map(x->x.nutrition()*t.getCount()).orElse(0);}
     return foodUnits(f.nutrition(),other,nutritionNeed(w.actor.hunger,8));
   }
   if(role.equals("materials")||role.equals("minerals")){
     // Concrete captured recipe inputs plus a single replacement-material buffer, never a universal stack floor.
     int keep=plannedKeep(w,s,inv);
     if(role.equals("materials")&&(!hasPick(w)||!weapon(w)))keep=Math.max(keep,1);
     if(s.is(Items.COBBLESTONE)&&!ironOreTool(w))keep=Math.max(keep,1);
     return keep;
   }
   return plannedKeep(w,s,inv);
 }
 private static int nutrition(Worker w,String key){
   if(key==null)return 0;var id=net.minecraft.resources.ResourceLocation.tryParse(key);if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return 0;
   return FoodExecution.inspect(w.actor,0,new ItemStack(BuiltInRegistries.ITEM.get(id))).map(FoodExecution.Candidate::nutrition).orElse(0);
 }
 private static int heldNutrition(Worker w,net.minecraft.world.SimpleContainer inv){
   int total=0;for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);total+=FoodExecution.inspect(w.actor,i,st).map(f->f.nutrition()*st.getCount()).orElse(0);}return total;
 }
 private static int roleQuantity(Worker w,String role,net.minecraft.world.SimpleContainer inv){
   int total=0;for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);if(role.equals(category(w,st)))total+=st.getCount();}return total;
 }
 private static WarehouseCapacityAdvisor.Store capacityStore(Worker w,Warehouse storage,long now){
   var cap=w.group.capacities.get(storage.store());
   boolean fresh=cap!=null&&w.group.stock.fresh(storage.store(),now,STOCK_AGE);
   if(cap==null)cap=new WarehouseCapacityAdvisor.Capacity(0,0,Map.of());
   return new WarehouseCapacityAdvisor.Store(storage.role(),fresh,cap,Math.sqrt(w.actor.blockPosition().distSqr(storage.pos())),
     !playerUsing(w,storage)&&!w.group.relayLocks.locked(storage.store(),now));
 }
 private static Set<String> cargoRoles(Worker w,net.minecraft.world.SimpleContainer inv){
   var stock=CraftBackend.plainStock(inv);var roles=new HashSet<String>();var inspected=new HashSet<String>();
   for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);if(st.isEmpty()||!inspected.add(item(st)))continue;String role=category(w,st);
     if(role!=null&&!roles.contains(role)&&excess(count(stock,item(st)),reserve(w,st,inv),1)>0)roles.add(role);}
   return roles;
 }
 /** L1 goal publication: bounded shared-stock view. L2 does not invent new strategic goals. */
 private void planGroup(Worker w){
   var g=w.group;long now=w.level.getGameTime();
   if(g.planned>=0&&(now-g.planned<5||now-g.planned<20&&!g.planDirty))return;
   chooseBase(w);
   var shared=new HashMap<String,Integer>();var cargo=new HashSet<String>();var pendingCargo=new HashMap<String,Map<String,Integer>>();var stale=new HashSet<String>();var members=new ArrayList<FoodSecurityAdvisor.Member>();int n=0,heldSeeds=0,sharedSeeds=0;boolean ironEvidence=false;
   for(var x:workers.values())if(x.group==g&&live(x)){n++;var inv=x.actor.inventory().stage();var actual=CraftBackend.plainStock(inv);var cargoItems=new HashSet<String>();heldSeeds+=count(actual,"minecraft:wheat_seeds");
     for(int i=0;i<inv.getContainerSize();i++){
       var stack=inv.getItem(i);if(stack.isEmpty()||!stack.getComponentsPatch().isEmpty()||!cargoItems.add(item(stack)))continue;
       String cat=category(x,stack);if(cat==null||excess(count(actual,item(stack)),reserve(x,stack,inv),1)<=0)continue;
       cargo.add(cat);pendingCargo.computeIfAbsent(cat,k->new TreeMap<>()).put(item(stack),stack.getMaxStackSize());
     }ironEvidence|=count(actual,"minecraft:raw_iron")+count(actual,"minecraft:iron_ingot")>0;members.add(new FoodSecurityAdvisor.Member(x.actor.hunger,heldNutrition(x,inv),hasPick(x),weapon(x)));}
   for(var wh:g.warehouses.values()){
     if(!g.stock.fresh(wh.store(),now,STOCK_AGE)){stale.add(wh.category());continue;}
     sharedSeeds+=g.stock.available(wh.store(),"minecraft:wheat_seeds",now,STOCK_AGE);
     ironEvidence|=g.stock.available(wh.store(),"minecraft:raw_iron",now,STOCK_AGE)+g.stock.available(wh.store(),"minecraft:iron_ingot",now,STOCK_AGE)>0;
     int free=0;for(var item:wh.observed().keySet())free+=g.stock.available(wh.store(),item,now,STOCK_AGE)*(wh.category().equals("food")?nutrition(w,item):1);shared.merge(wh.category(),free,Integer::sum);
   }
   var needs=FoodSecurityAdvisor.evaluate(members,shared.getOrDefault("food",0),g.farm.planted(),2400,600);
   g.aidFloor=Map.of("food",needs.sharedNutrition(),"materials",needs.materialUnits(),"minerals",needs.mineralUnits(),"general",Math.max(1,n));
    g.foodNeed=Math.max(0,needs.sharedNutrition()-shared.getOrDefault("food",0));g.materialNeed=Math.max(0,needs.materialUnits()-shared.getOrDefault("materials",0));g.mineralNeed=Math.max(0,needs.mineralUnits()-shared.getOrDefault("minerals",0));g.desiredPlots=needs.desiredPlots();g.memberCount=n;
   if(g.heldSeeds!=heldSeeds||g.sharedSeeds!=sharedSeeds)report(w,"FARM_SEED_SUPPLY","held="+heldSeeds+" shared_available="+sharedSeeds+" target="+CultivationSupplyAdvisor.target(g.desiredPlots,g.farm.planted()));
   g.heldSeeds=heldSeeds;g.sharedSeeds=sharedSeeds;
   var goals=new ArrayList<>(portfolio(n,WarehouseNetwork.categories(g.board.snapshot().keySet()),shared,cargo,stale,Map.of("food",needs.sharedNutrition(),"materials",needs.materialUnits(),"minerals",needs.mineralUnits())));
   goals.removeIf(goal->goal.purpose()==Purpose.EQUIP&&goal.subject().equals("pick"));
   boolean basicMissing=workers.values().stream().anyMatch(x->x.group==g&&live(x)&&!supports(x,Blocks.STONE.defaultBlockState()));
   boolean ironMissing=workers.values().stream().anyMatch(x->x.group==g&&live(x)&&supports(x,Blocks.STONE.defaultBlockState())&&!ironOreTool(x));
   if(basicMissing)goals.add(new Goal(Purpose.EQUIP,"basic_pick",1,88,false,Math.max(1,(n+2)/3)));
   if(ironMissing&&(ironEvidence||g.resources.values().stream().anyMatch(x->x.output().equals("minecraft:raw_iron"))))goals.add(new Goal(Purpose.EQUIP,"pick",1,87,false,Math.max(1,(n+2)/3)));
   final boolean heatEvidence=ironEvidence||g.resources.values().stream().anyMatch(x->x.output().equals("minecraft:raw_iron"));
   goals.removeIf(goal->goal.purpose()==Purpose.FACILITY&&(
     (goal.subject().equals("food")||goal.subject().equals("minerals")||goal.subject().equals("general"))&&!cargo.contains(goal.subject())
     ||goal.subject().equals("furnace")&&!heatEvidence));

   var capacityStores=g.warehouses.values().stream().map(wh->capacityStore(w,wh,now)).toList();
   for(var entry:pendingCargo.entrySet()){
     for(var item:entry.getValue().entrySet()){
       var expansion=WarehouseCapacityAdvisor.expansion(capacityStores,entry.getKey(),item.getKey(),item.getValue());
       if(expansion.isPresent()){
         goals.add(new Goal(Purpose.FACILITY,expansion.get(),1,91,false,1));
         break;
       }
     }
   }
    var cultivation=cultivate(n,g.desiredPlots,g.farm.planted());
   if(cultivation.isPresent())goals.add(cultivation.get());
   else if(g.farm.snapshot().stream().anyMatch(plot->plot.stage()==FarmLedger.Stage.MATURE))
     goals.add(new Goal(Purpose.CULTIVATE,"food",1,79,false,Math.max(1,(n+3)/4)));
   // L1 values a tool unlock once local evidence shows the opportunity or an established iron-processing facility.
   if(g.board.site("furnace").isPresent()&&(ironEvidence||g.resources.values().stream().anyMatch(x->x.output().equals("minecraft:raw_iron")||x.state().is(Blocks.DIAMOND_ORE)||x.state().is(Blocks.DEEPSLATE_DIAMOND_ORE)||x.state().is(Blocks.GOLD_ORE)||x.state().is(Blocks.DEEPSLATE_GOLD_ORE))))goals.add(new Goal(Purpose.EQUIP,"deep_pick",1,77,false,Math.max(1,(n+3)/4)));
   g.relayAdvice=RelayAdvisor.advise(g.warehouses.values().stream().map(wh->{
      boolean fresh=g.stock.fresh(wh.store(),now,STOCK_AGE)&&!g.relayLocks.locked(wh.store(),now);
      var free=new HashMap<String,Integer>();if(fresh)for(String item:wh.observed().keySet())free.put(item,g.stock.available(wh.store(),item,now,STOCK_AGE));
      return new RelayAdvisor.Store(wh.store(),wh.role(),fresh,g.emptySlots.getOrDefault(wh.store(),0),free);
    }).toList()).stream().filter(proposal->pendingCargo.containsKey(proposal.category())).toList();
    for(String category:g.relayAdvice.stream().map(RelayAdvisor.Proposal::category).distinct().toList())
      goals.add(new Goal(Purpose.REBALANCE,category,1,66,true,1));
    if(g.aidRequest!=null){
      if(g.aidRequest.open(now))goals.add(PlayerAidAdvisor.goal(g.aidRequest));
      else if(g.aidRequest.state()==PlayerAidRequest.State.EXPIRED&&!g.aidRequest.id().equals(g.aidExpiryReported)){
        g.aidExpiryReported=g.aidRequest.id();
        report(w,"PLAYER_AID_EXPIRED","request="+g.aidRequest.id()+" player="+g.aidRequest.player()+" remaining="+g.aidRequest.remaining());
      }
    }
    var nextGoals=g.profile.filter(goals);
    if(!nextGoals.equals(g.goals))report(w,"L1_GOALS","group="+g.id+" goals="+nextGoals.stream().map(Goal::key).sorted().collect(java.util.stream.Collectors.joining(",")));
    g.goals=nextGoals;
   g.opportunities=g.context.assess(now);
   for(var o:g.opportunities)if(g.reviewed.size()<256&&g.reviewed.add(o.id()))report(w,"L1_OPPORTUNITY_REVIEW","kind="+o.kind()+" site="+o.center()+" evidence="+o.evidence()+" disposition="+(o.protect()?"PROTECT_OBSERVE_ONLY":"SURVEY_IF_DELEGATED"));
   g.planned=now;g.planDirty=false;g.seenDrops.entrySet().removeIf(e->now-e.getValue()>400);g.dropRetry.entrySet().removeIf(e->e.getValue()<=now);
 }
 private Option describe(Worker w,Candidate c){
   var k=c.offer().kind();String role=null,product=null;
   if(c.item()!=null){
     var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
     if(id!=null&&BuiltInRegistries.ITEM.containsKey(id)){
       var stack=new ItemStack(BuiltInRegistries.ITEM.get(id));role=category(w,stack);
       if(stack.is(net.minecraft.tags.ItemTags.PICKAXES))product="pick";
       if(stack.is(net.minecraft.tags.ItemTags.SWORDS))product="weapon";
       if(stack.is(Items.TORCH))product="torch";
       if(stack.getItem() instanceof net.minecraft.world.item.HoeItem)product="hoe";
       if(stack.is(Items.WHEAT_SEEDS))product="seed";
     }
     if(k==WorkDirector.Kind.PRODUCE||k==WorkDirector.Kind.FACILITY){String f=constructionRole(w,c);if(f!=null)role=f;}
   }
   if(isAid(c))return new Option(k,c.offer().target().split(":",5)[1],"player-aid",false,false);
   if(isRelay(c))return new Option(k,WarehouseNetwork.category(c.offer().target().split(":",5)[1]),"warehouse-relay",false,false);
    boolean taking=k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:");
   if(k==WorkDirector.Kind.HAUL)role=WarehouseNetwork.category(c.offer().target().split(":",taking?3:2)[taking?1:0]);
   if(k==WorkDirector.Kind.INSPECT)role=WarehouseNetwork.category(c.offer().target());
   if(k==WorkDirector.Kind.TILL||k==WorkDirector.Kind.PLANT||k==WorkDirector.Kind.HARVEST)role="food";
   return new Option(k,role,product,taking,k==WorkDirector.Kind.PRODUCE&&"pick".equals(product)||k==WorkDirector.Kind.LIGHT||k==WorkDirector.Kind.ROAD);
 }
 private boolean scoped(Worker w,Goal g,Candidate c){return w.scopes.getOrDefault(c.offer().identity(),Map.of()).containsKey(g.key());}
 private static boolean miningMission(Goal g){return g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")||g.purpose()==Purpose.EQUIP&&(g.subject().equals("basic_pick")||g.subject().equals("pick")||g.subject().equals("deep_pick"));}
 private boolean allowed(Worker w,Goal g,Candidate c,Option o){
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g)&&(allows(g,o)||aidScoped(w,g,c));
   if(isAid(c)||isAidNative(c))return false;
   if(g.purpose()==Purpose.EQUIP&&Set.of("basic_pick","pick","deep_pick").contains(g.subject())&&o.kind()==WorkDirector.Kind.PICKUP&&"pick".equals(o.product())){
     var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
     var probe=g.subject().equals("basic_pick")?Blocks.STONE.defaultBlockState():g.subject().equals("pick")?Blocks.IRON_ORE.defaultBlockState():Blocks.DIAMOND_ORE.defaultBlockState();
     return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&new ItemStack(BuiltInRegistries.ITEM.get(id)).isCorrectToolForDrops(probe);
   }
   return isRelay(c)||g.purpose()==Purpose.REBALANCE?allows(g,o):miningMission(g)&&o.kind()==WorkDirector.Kind.LIGHT||scoped(w,g,c)||!w.restricted.contains(c.offer().identity())&&allows(g,o);
 }
 private boolean initial(Worker w,Goal g,Candidate c,Option o){
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g)&&(direct(g,o)||aidScoped(w,g,c));
   if(isAid(c)||isAidNative(c))return false;
   if(g.purpose()==Purpose.EQUIP&&Set.of("basic_pick","pick","deep_pick").contains(g.subject())&&o.kind()==WorkDirector.Kind.PICKUP&&"pick".equals(o.product())){
     var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
     var probe=g.subject().equals("basic_pick")?Blocks.STONE.defaultBlockState():g.subject().equals("pick")?Blocks.IRON_ORE.defaultBlockState():Blocks.DIAMOND_ORE.defaultBlockState();
     return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&new ItemStack(BuiltInRegistries.ITEM.get(id)).isCorrectToolForDrops(probe);
   }
   return isRelay(c)||g.purpose()==Purpose.REBALANCE?direct(g,o):scoped(w,g,c)||!w.restricted.contains(c.offer().identity())&&direct(g,o);
 }
 private void authorizeAdvice(Worker w,RecipeNeedAdvisor.Root root,Candidate c,int amount){
   w.scopes.computeIfAbsent(c.offer().identity(),key->new HashMap<>()).merge(root.goal(),amount,Math::max);
 }
 /** Semantic capability targets. No hand-coded ingredient list or prerequisite sequence. */
 private void refreshFoodCatalog(Worker w,RecipeNeedAdvisor.Index index){
   if(index.revision().equals(w.group.foodRevision))return;
   var foods=new ArrayList<String>();var effects=new HashMap<String,Integer>();
   for(String name:index.outputs()){
     var id=net.minecraft.resources.ResourceLocation.tryParse(name);
     if(id!=null&&BuiltInRegistries.ITEM.containsKey(id)){
       var f=FoodExecution.inspect(w.actor,0,new ItemStack(BuiltInRegistries.ITEM.get(id)));
       if(f.isPresent()){foods.add(name);effects.put(name,f.get().nutrition());}
     }
   }
   w.group.foodOutputs=List.copyOf(foods);w.group.foodEffects=Map.copyOf(effects);w.group.foodIndex=index;w.group.foodRevision=index.revision();
 }
 private List<RecipeNeedAdvisor.Root> roots(Worker w,RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   var goals=new ArrayList<>(m==null?w.group.goals.stream().filter(g->eligibleGoal(w,g)&&w.group.commitments.available(g)).toList():List.of(m.goal()));
   if(w.actor.hunger<12&&goals.stream().noneMatch(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")))
     goals.add(new Goal(Purpose.SUPPLY,"food",1,100,false,1)); // standing emergency advice, never an L2 assignment outside player scope
   var roots=new ArrayList<RecipeNeedAdvisor.Root>();String chest=chestRole(w);
   var present=new HashSet<>(stock.keySet());for(var src:sources)present.add(src.item());
   // A bounded subset of native recipe outputs, interpreted by the host's actual FOOD component.
   var foods=new ArrayList<String>();
   if(goals.stream().anyMatch(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("food"))){
      refreshFoodCatalog(w,index);
     for(String food:w.group.foodOutputs)if(index.overlap(food,present)>0)foods.add(food);
     foods.sort(Comparator.<String>comparingInt(x->index.overlap(x,present)).reversed().thenComparing(x->x));
   }
   for(var g:goals){
     String product=switch(g.purpose()){
       case FACILITY -> !canBuild(w,g.subject())?null:g.subject().equals("table")?"minecraft:crafting_table":g.subject().equals("furnace")?"minecraft:furnace":g.subject().equals(chest)?"minecraft:chest":null;
       case EQUIP -> g.subject().equals("weapon")&&!weapon(w)?"minecraft:wooden_sword":null;
       case INFRASTRUCTURE -> count(stock,"minecraft:torch")<4?"minecraft:torch":null;
       case CULTIVATE -> hoeSlot(w)<0?"minecraft:wooden_hoe":null;
       case SUPPLY -> null;
       default -> null;
     };
     if(g.purpose()==Purpose.EQUIP&&(g.subject().equals("basic_pick")||g.subject().equals("pick")||g.subject().equals("deep_pick"))||g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")&&!hasPick(w)){
       BlockState probe=g.subject().equals("deep_pick")?Blocks.DIAMOND_ORE.defaultBlockState():g.subject().equals("pick")?Blocks.IRON_ORE.defaultBlockState():Blocks.STONE.defaultBlockState();
       if(!supports(w,probe))for(String tool:pickTargets(w,index,probe))if(count(stock,tool)<1)roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,1,g.priority()));
     }
     if(product!=null&&index.outputs().contains(product)){
       int target=g.purpose()==Purpose.INFRASTRUCTURE?4:1;
       if(count(stock,product)<target)roots.add(new RecipeNeedAdvisor.Root(g.key(),product,target,g.priority()+(g.purpose()==Purpose.CULTIVATE&&count(stock,"minecraft:wheat_seeds")>0?32:0)));
     }
     if(m!=null&&miningMission(g)&&count(stock,"minecraft:torch")<2&&w.level.getBrightness(LightLayer.BLOCK,w.actor.blockPosition())<7&&w.level.getBrightness(LightLayer.SKY,w.actor.blockPosition())<7&&index.outputs().contains("minecraft:torch"))roots.add(new RecipeNeedAdvisor.Root(g.key(),"minecraft:torch",2,g.priority()));
     if(g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")){
       for(String food:foods.stream().limit(3).toList())if(count(stock,food)<16)roots.add(new RecipeNeedAdvisor.Root(g.key(),food,count(stock,food)+1,g.priority()));
     }
   }
   return RecipeNeedAdvisor.balancedRoots(roots,8);
 }
 /** Poll only completed detached L0 results. Source and station authority are rechecked on the server thread. */
 private boolean ruleOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var index=production.adviceView(w.level);if(index==null)return false;
   refreshFoodCatalog(w,index);
   var local=new LinkedHashMap<String,Candidate>();
   for(var c:out){
     var k=c.offer().kind();if(c.item()==null||w.cooldown.containsKey(c.offer().identity()))continue;
     if(k==WorkDirector.Kind.ACQUIRE||k==WorkDirector.Kind.ACQUIRE_FOOD||k==WorkDirector.Kind.HARVEST||k==WorkDirector.Kind.PICKUP||k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))local.putIfAbsent(c.offer().identity(),c);
   }
   var sources=local.values().stream().sorted(Comparator.<Candidate>comparingDouble(c->c.offer().effort()).thenComparing(c->c.offer().identity())).limit(64)
     .map(c->new RecipeNeedAdvisor.Source(c.offer().identity(),c.item(),Math.max(1,Math.min(64,c.quantity())))).toList();
   var roots=roots(w,index,stock,sources);boolean furnace=w.furnace!=null&&w.group.heat==null&&!smelt.reserved(w.actor,w.furnace);var key=new AdviceKey(index.revision(),Map.copyOf(stock),w.station!=null,furnace,roots);
   long now=w.level.getGameTime();
   if(!key.equals(w.adviceKey)){
     if(w.adviceFuture!=null)w.adviceFuture.cancel(true);w.adviceFuture=null;w.advice=List.of();w.adviceKey=key;w.adviceAt=-100;
   }
   if(roots.isEmpty())return false;
   boolean sourceChanged=!sources.equals(w.adviceSources);
   if(w.adviceFuture!=null&&w.adviceFuture.isDone()){
     try{w.advice=w.adviceFuture.get();}catch(InterruptedException ex){Thread.currentThread().interrupt();w.advice=List.of();}catch(ExecutionException|CancellationException ex){w.advice=List.of();}
     w.adviceFuture=null;w.adviceAt=now;
   }
   if(w.adviceFuture==null&&(now-w.adviceAt>=40||sourceChanged&&now-w.adviceAt>=8)){
     w.adviceFuture=production.advise(index,stock,sources,w.station!=null,furnace,roots);
     if(w.adviceFuture!=null){w.adviceStarted=now;w.adviceSources=sources;}
   }
   // One recommended first step per goal; shortest concrete plan wins. No optimistic missing inputs.
   var best=new LinkedHashMap<String,RecipeNeedAdvisor.Advice>();
   for(var advice:w.advice){
     if((advice.status()!=RecipeNeedAdvisor.Status.FOUND&&advice.status()!=RecipeNeedAdvisor.Status.PARTIAL)||!advice.revision().equals(index.revision())||!roots.contains(advice.root()))continue;
     var first=advice.first().orElseThrow();if(first.mode()==RecipeNeedAdvisor.Mode.ACQUIRE&&!local.containsKey(first.reference()))continue;
     best.merge(advice.root().goal(),advice,(x,y)->{
       if(x.status()!=y.status())return x.status()==RecipeNeedAdvisor.Status.FOUND?x:y;
       return x.steps().size()<=y.steps().size()?x:y;
     });
   }
   for(var advice:best.values()){
     var step=advice.first().orElseThrow();var root=advice.root();
     if(step.mode()==RecipeNeedAdvisor.Mode.ACQUIRE){
       var c=local.get(step.reference());if(c!=null)authorizeAdvice(w,root,c,Math.min(c.quantity(),step.quantity()));
     }else if(step.mode()==RecipeNeedAdvisor.Mode.SMELT){
       if(!furnace||step.consumed().size()!=2||!ledger.free(claim(w,w.furnace)))continue;
       String name="heat:"+step.reference()+"|"+step.consumed().get(0)+"|"+step.consumed().get(1);
       var existing=out.stream().filter(c->c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().equals(name)).findFirst().orElse(null);
       if(existing==null){int size=out.size();offer(out,w,WorkDirector.Kind.PRODUCE,name,w.furnace,step.item(),step.quantity(),92,reach(w,w.furnace,false)?0:2,null,null,true);if(out.size()==size)continue;existing=out.get(out.size()-1);w.restricted.add(existing.offer().identity());}
       authorizeAdvice(w,root,existing,step.quantity());
     }else{
       // Goal stock for this first native crafting step, not a fabricated delta or fixed recipe.
       int target=Math.min(64,count(stock,step.item())+step.quantity());
       BlockPos station=step.table()?w.station:null;if(step.table()&&station==null)continue;
       String name="rule:"+step.item();
       if(!ledger.free(null))continue;
       var existing=out.stream().filter(c->c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().equals(name)).findFirst().orElse(null);
       if(existing==null){
         offer(out,w,WorkDirector.Kind.PRODUCE,name,station,step.item(),target,90,station!=null&&!reach(w,station,false)?Math.sqrt(w.actor.blockPosition().distSqr(station))/6:0,null,null,false);
         existing=out.get(out.size()-1);w.restricted.add(existing.offer().identity());
       }
       authorizeAdvice(w,root,existing,target);
       w.craftAdvice.computeIfAbsent(existing.offer().identity(),k->new HashMap<>()).put(root.goal(),advice);
     }
   }
   return w.adviceFuture!=null&&now-w.adviceStarted<10;
 }
 private boolean validAidGoal(Worker w,Goal goal){
   var req=w.group.aidRequest;long now=w.level.getGameTime();
   return PlayerAidAdvisor.matches(goal,req)&&req.open(now)&&w.group.profile.permits(goal)&&aidPlayer(w,req)!=null;
 }
 private boolean aidDependencyLive(Worker w,AidDependency d){
   var req=w.group.aidRequest;
   return req!=null&&req.id().equals(d.request())&&PlayerAidAdvisor.productionAllowed(w.group.profile,req)
     &&w.group.commitments.current(w.actor.getUUID()).filter(m->validAidGoal(w,m.goal())).isPresent();
 }
 private static boolean isAidNative(Candidate c){return c.offer().target().startsWith("aid-craft:")||c.offer().target().startsWith("aid-heat:");}
 private boolean aidScoped(Worker w,Goal goal,Candidate c){
   var d=w.aidDependencies.get(c.offer().identity());var req=w.group.aidRequest;
   return d!=null&&req!=null&&d.request().equals(req.id())&&PlayerAidAdvisor.productionAllowed(w.group.profile,req)&&scoped(w,goal,c);
 }
 private static int aidInputFloor(Worker w,String key,net.minecraft.world.SimpleContainer inv){
   var id=net.minecraft.resources.ResourceLocation.tryParse(key);
   if(id==null||!BuiltInRegistries.ITEM.containsKey(id)||!id.getNamespace().equals("minecraft"))return 64;
   var st=new ItemStack(BuiltInRegistries.ITEM.get(id));String role=aidCategory(w,st);
   if(role==null)return 64;
   if(role.equals("food"))return foodUnits(nutrition(w,key),0,nutritionNeed(w.actor.hunger,8));
   if(role.equals("equipment"))return 1;
   int floor=aidKeep(w,st,inv);
   if(role.equals("materials")||role.equals("minerals"))floor=Math.max(1,floor);
   return Math.min(64,floor);
 }
 private static Map<String,Integer> aidFloors(Worker w,Collection<String> items,net.minecraft.world.SimpleContainer inv){
   var result=new HashMap<String,Integer>();for(String key:items)result.put(key,aidInputFloor(w,key,inv));return Map.copyOf(result);
 }
 private static boolean aidCanConsume(Worker w,Map<String,Integer> consumed){
   var inv=w.actor.inventory().stage();
   return PlayerAidAdvisor.canConsume(CraftBackend.plainStock(inv),aidFloors(w,consumed.keySet(),inv),consumed);
 }
 private int aidSourceLimit(Worker w,Candidate c,long now){
   if(c.offer().kind()!=WorkDirector.Kind.HAUL)return Math.min(64,c.quantity());
   var wh=w.warehouses.get(c.offer().target().split(":",3)[1]);
   if(wh==null||!warehouseLive(w,wh)||playerUsing(w,wh)||w.group.relayLocks.locked(wh.store(),now))return 0;
   int free=w.group.stock.available(wh.store(),c.item(),now,STOCK_AGE);
   return PlayerAidAdvisor.shared(free,w.group.aidFloor.getOrDefault(wh.category(),Integer.MAX_VALUE),wh.category().equals("food")?nutrition(w,c.item()):1,c.quantity());
 }
 private void clearAidAdvice(Worker w){
   if(w.aidFuture!=null)w.aidFuture.cancel(true);w.aidFuture=null;w.aidAdviceKey=null;w.aidAdvice=List.of();w.aidAdviceAt=-100;
 }
 /** Request-driven backward search over current local evidence, independent of ordinary production goals.
  * No request can grant a new land, facility or inventory access permission. */
 private void aidRuleOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var req=w.group.aidRequest;long now=w.level.getGameTime();
   var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(req==null||!PlayerAidAdvisor.productionAllowed(w.group.profile,req)||!validAidGoal(w,PlayerAidAdvisor.goal(req))
      ||req.busy(now)||active!=null&&!PlayerAidAdvisor.matches(active.goal(),req)
      ||active==null&&!w.group.commitments.available(PlayerAidAdvisor.goal(req))
      ||out.stream().anyMatch(c->isAid(c)&&!w.cooldown.containsKey(c.offer().identity()))
      ||w.group.heat!=null&&req.id().equals(w.group.aidHeatRequest)){
     clearAidAdvice(w);return;
   }
   var index=production.adviceView(w.level);if(index==null)return;
   var goal=PlayerAidAdvisor.goal(req);
   var local=new LinkedHashMap<String,Candidate>();var evidence=new ArrayList<RecipeNeedAdvisor.Source>();
   for(var c:out.stream().sorted(Comparator.<Candidate>comparingDouble(x->x.offer().effort()).thenComparing(x->x.offer().identity())).toList()){
     if(evidence.size()>=48)break;
     var k=c.offer().kind();if(c.item()==null||w.cooldown.containsKey(c.offer().identity())||
       !(k==WorkDirector.Kind.ACQUIRE||k==WorkDirector.Kind.ACQUIRE_FOOD||k==WorkDirector.Kind.HARVEST||k==WorkDirector.Kind.PICKUP||k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")))continue;
     var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
     if(id==null||!id.getNamespace().equals("minecraft"))continue;
     int qty=aidSourceLimit(w,c,now);
     if(qty<=0||local.putIfAbsent(c.offer().identity(),c)!=null)continue;
     evidence.add(new RecipeNeedAdvisor.Source(c.offer().identity(),c.item(),qty));
   }
   var present=new HashSet<>(stock.keySet());for(var src:evidence)present.add(src.item());
   var candidates=new TreeSet<String>();
   if(req.exactItem()!=null)candidates.add(req.exactItem());
   else{
     refreshFoodCatalog(w,index);
     for(String item:present)if(nutrition(w,item)>0)candidates.add(item);
     // Reuse captured food semantics; do not synthesize food or assume recipes by name.
     for(String item:w.group.foodOutputs)if(index.overlap(item,present)>0)candidates.add(item);
   }
   var inv=w.actor.inventory().stage();var roots=new ArrayList<RecipeNeedAdvisor.Root>();
   for(String item:candidates.stream().sorted(Comparator.<String>comparingInt(x->index.overlap(x,present)).reversed().thenComparing(x->x)).limit(3).toList()){
     if(!index.outputs().contains(item)&&evidence.stream().noneMatch(x->x.item().equals(item)))continue;
     var target=PlayerAidAdvisor.target(aidInputFloor(w,item,inv),req.remaining());
     if(target.isPresent()&&count(stock,item)<target.getAsInt())roots.add(new RecipeNeedAdvisor.Root(goal.key(),item,target.getAsInt(),goal.priority()));
   }
   if(roots.isEmpty()){clearAidAdvice(w);return;}
   var keys=new HashSet<>(present);for(var root:roots)keys.add(root.item());
   var floors=aidFloors(w,keys,inv);
   boolean furnace=w.furnace!=null&&w.group.heat==null&&!smelt.reserved(w.actor,w.furnace);
   var key=new AidAdviceKey(req.id(),index.revision(),Map.copyOf(stock),floors,List.copyOf(evidence),w.station!=null,furnace,List.copyOf(roots));
   if(!key.equals(w.aidAdviceKey)){clearAidAdvice(w);w.aidAdviceKey=key;}
   if(w.aidFuture!=null&&w.aidFuture.isDone()){
     try{w.aidAdvice=w.aidFuture.get();}
     catch(InterruptedException ex){Thread.currentThread().interrupt();w.aidAdvice=List.of();}
     catch(ExecutionException|CancellationException ex){w.aidAdvice=List.of();}
     w.aidFuture=null;w.aidAdviceAt=now;
   }
   if(w.aidFuture==null&&now-w.aidAdviceAt>=60)w.aidFuture=production.advise(index,stock,evidence,w.station!=null,furnace,roots,floors);
   var best=w.aidAdvice.stream().filter(a->a.status()==RecipeNeedAdvisor.Status.FOUND&&a.revision().equals(key.revision())&&roots.contains(a.root()))
     .min(Comparator.comparingInt(a->a.steps().size())).orElse(null);
   if(best==null){
     if(!w.aidAdvice.isEmpty()&&now-w.lastAidPlanReport>=200){
       w.lastAidPlanReport=now;
       var missing=w.aidAdvice.stream().flatMap(a->a.missing().stream()).distinct().sorted().limit(8).toList();
       report(w,"AID_PLAN_BLOCKED","request="+req.id()+" missing="+String.join(",",missing)+" status="+w.aidAdvice.get(0).status());
     }
     return;
   }
   var step=best.first().orElseThrow();Candidate c=null;int amount=step.quantity();
   if(step.mode()==RecipeNeedAdvisor.Mode.ACQUIRE){
     c=local.get(step.reference());if(c==null)return;amount=Math.min(amount,aidSourceLimit(w,c,now));if(amount<=0)return;
   }else{
     BlockPos station=step.mode()==RecipeNeedAdvisor.Mode.SMELT?w.furnace:step.table()?w.station:null;
     if(step.mode()==RecipeNeedAdvisor.Mode.SMELT&&(!furnace||step.consumed().size()!=2)||step.table()&&station==null)return;
     String name=(step.mode()==RecipeNeedAdvisor.Mode.SMELT?"aid-heat:":"aid-craft:")+req.id()+":"+step.reference();
     int size=out.size();offer(out,w,WorkDirector.Kind.PRODUCE,name,station,step.item(),amount,96,station!=null&&!reach(w,station,false)?2:0,null,null,step.mode()==RecipeNeedAdvisor.Mode.SMELT);
     if(out.size()==size)return;c=out.get(out.size()-1);w.restricted.add(c.offer().identity());
   }
   authorizeAdvice(w,best.root(),c,amount);w.aidDependencies.put(c.offer().identity(),new AidDependency(req.id(),index.revision(),step));
 }
 private void closeMission(Worker w,SettlementCommitments.State state,String reason){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(m==null)return;
   var result=w.group.commitments.close(w.actor.getUUID(),m.id(),state,reason);if(result.isEmpty())return;
   w.resourceProcess.clear();w.interruptedMission=null;w.group.board.releaseActor(w.actor.getUUID());w.blocked=0;
   if(state==SettlementCommitments.State.PAUSED)w.goalCooldown.put(m.goal().key(),w.level.getGameTime()+100);
   report(w,"MISSION_"+state,"id="+m.id()+" goal="+m.goal().key()+" progress="+m.progress()+"/"+m.goal().quantity()+" reason="+reason);
 }
 private boolean eligibleGoal(Worker w,Goal g){
   if(w.goalCooldown.containsKey(g.key()))return false;
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g);
   if(g.purpose()==Purpose.FACILITY)return canBuild(w,g.subject());
   if(g.purpose()==Purpose.EQUIP)return g.subject().equals("basic_pick")?!supports(w,Blocks.STONE.defaultBlockState()):g.subject().equals("pick")?supports(w,Blocks.STONE.defaultBlockState())&&!ironOreTool(w):g.subject().equals("deep_pick")?ironOreTool(w)&&!deepTool(w):!weapon(w);
   if(g.purpose()==Purpose.CULTIVATE)return w.group.farm.planted()<w.group.desiredPlots||w.group.farm.snapshot().stream().anyMatch(p->p.stage()==FarmLedger.Stage.MATURE);
   return true;
 }
 /** L2 matches eligible idle actors to L1 objectives, L3 chooses within the selected mission. */
 private void selectMission(Worker w,List<Candidate> options,Map<Candidate,Option> descriptions){
   if(w.group.commitments.current(w.actor.getUUID()).isPresent())return;
   Goal best=null;double max=Double.NEGATIVE_INFINITY;int bestReadiness=-1;
   for(var g:w.group.goals){
     if(!eligibleGoal(w,g)||!w.group.commitments.available(g))continue;
     var feasible=options.stream().filter(c->!w.cooldown.containsKey(c.offer().identity())&&!safety(descriptions.get(c))
       &&c.offer().kind()!=WorkDirector.Kind.SCOUT&&allowed(w,g,c,descriptions.get(c))).toList();
     var ready=feasible.stream().filter(c->initial(w,g,c,descriptions.get(c))).toList();
     boolean baseReturn=g.purpose()==Purpose.FACILITY&&options.stream().anyMatch(c->c.offer().target().startsWith("base-return:")&&!w.cooldown.containsKey(c.offer().identity()))
       &&count(CraftBackend.plainStock(w.actor.inventory().stage()),g.subject().equals("table")?"minecraft:crafting_table":g.subject().equals("furnace")?"minecraft:furnace":"minecraft:chest")>0;
     boolean plotAction=g.purpose()==Purpose.CULTIVATE&&feasible.stream().anyMatch(c->Set.of(WorkDirector.Kind.TILL,WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST).contains(c.offer().kind()));
     int readiness=plotAction?3:!ready.isEmpty()?2:!feasible.isEmpty()||baseReturn?1:g.purpose()==Purpose.SURVEY&&options.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.SCOUT&&!w.cooldown.containsKey(c.offer().identity()))?0:-1;
     if(readiness<0)continue;
     double local=(readiness==2?ready:feasible).stream().mapToDouble(c->c.offer().benefit()/(1+c.offer().effort())).max().orElse(0);
     // L1 priorities plus bounded delegated cost/assistance adjustment.
     // Standing L1 delegation: small bounded support preference, no preemption.
     double score=g.priority()+Math.min(20,local/5)+(w.group.commitments.requested(g,w.level.getGameTime())?8:0)+(g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")?Math.max(0,16-w.actor.hunger)*3:0);
     if(g.purpose()==Purpose.CULTIVATE)score+=CultivationSupplyAdvisor.readiness(plotAction,count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:wheat_seeds")>0,hoeSlot(w)>=0,!w.group.water.isEmpty())*12;
     if(readiness>bestReadiness||readiness==bestReadiness&&score>max){bestReadiness=readiness;max=score;best=g;}
   }
   if(best==null&&(w.group.profile==DelegationProfile.PRODUCTION||w.group.profile==DelegationProfile.FOOD)&&options.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.SCOUT&&!w.cooldown.containsKey(c.offer().identity()))){
     best=w.group.goals.stream().filter(g->eligibleGoal(w,g)&&w.group.commitments.available(g)&&(g.purpose()==Purpose.SUPPLY||g.purpose()==Purpose.CULTIVATE||g.purpose()==Purpose.FACILITY)).max(Comparator.comparingInt(Goal::priority)).orElse(null);
   }
   if(best!=null){
     var m=w.group.commitments.assign(w.actor.getUUID(),best,w.level.getGameTime()).orElse(null);
     if(m!=null){w.blocked=0;report(w,"MISSION_ASSIGNED","goal="+best.key()+" quantity="+best.quantity()+" delivery="+best.delivery()+" id="+m.id());
       for(var r:w.group.commitments.claimSupport(m,w.level.getGameTime()))report(w,"L2_ASSIST_ASSIGNED","parent="+r.parent()+" requester="+r.requester()+" helper="+m.id()+" goal="+m.goal().key());
     }
   }
 }

 private void choose(Worker w,Mob threat){
   var now=w.level.getGameTime();w.cooldown.entrySet().removeIf(e->e.getValue()<=now);
   w.restricted.clear();w.scopes.clear();w.craftAdvice.clear();w.aidDependencies.clear();probeContinuation(w);refreshFacilities(w);w.goalCooldown.entrySet().removeIf(e->e.getValue()<=now);planGroup(w);var out=new ArrayList<Candidate>();var a=w.actor;var inv=a.inventory().stage();var stock=CraftBackend.plainStock(inv);
   if(threat!=null&&threat.isAlive()&&a.hasLineOfSight(threat)&&a.distanceToSqr(threat)<=64){
     boolean close=a.isWithinMeleeAttackRange(threat);
     boolean strong=a.getHealth()>a.getMaxHealth()*.65f&&a.hunger>6;
     var others=move.visibleThreats(a,threat.getUUID());var projectiles=move.incomingProjectiles(a);
     boolean engage=strong&&inside(w,threat.blockPosition())&&(close||weapon(w))&&!others.saturated()&&others.count()==0&&!projectiles.saturated()&&projectiles.count()==0;
     offer(out,w,engage?WorkDirector.Kind.DEFEND:WorkDirector.Kind.EVADE,threat.getUUID().toString(),null,null,0,1000,0,threat,null,false);
     commitBest(w,out);return;
   }
   if(a.hunger<16&&FoodExecution.choose(a,16).isPresent())offer(out,w,WorkDirector.Kind.EAT,"nutrition",null,null,0,130,0,null,null,false);
   int inspected=0;
   for(var e:w.level.getEntitiesOfClass(ItemEntity.class,a.getBoundingBox().inflate(8),x->x.isAlive()&&!x.hasPickUpDelay())){
     if(inspected++>=24)break;
     var st=e.getItem();var role=category(w,st);boolean tool=st.is(net.minecraft.tags.ItemTags.PICKAXES)||st.is(net.minecraft.tags.ItemTags.SWORDS)||st.getItem() instanceof net.minecraft.world.item.HoeItem;
     if(w.group.dropRetry.getOrDefault(e.getUUID(),0L)>now||(role==null&&!tool)||!a.hasLineOfSight(e)||!land(w,e.blockPosition())||!PickupSession.unrestricted(e))continue;
     // L4 observed fact -> L2 shared notice. This neither credits stock nor changes the actor's task.
     if(!w.group.seenDrops.containsKey(e.getUUID())&&w.group.seenDrops.size()<128){
       w.group.seenDrops.put(e.getUUID(),now);report(w,"OPPORTUNITY_OBSERVED","drop="+e.getUUID()+" item="+item(st)+" count="+st.getCount()+" role="+role+" site="+e.blockPosition().toShortString());
     }
     // L0 only proposes a confirmed amount that actually fits; L2 claims the exact drop UUID.
     var trial=a.inventory().stage();int requested=Math.min(16,st.getCount());int fits=requested-trial.addItem(st.copyWithCount(requested)).getCount();if(fits<=0)continue;
     offer(out,w,WorkDirector.Kind.PICKUP,e.getUUID().toString(),e.blockPosition(),item(st),fits,"food".equals(role)&&a.hunger<16?125:85,Math.sqrt(a.distanceToSqr(e))/8,null,e.getUUID(),false);
   }
   // Needs are evaluated independently; production uses native recipe search, not a fixed build order.
   var fit=new HashMap<String,Boolean>();
   var capability=new HashMap<BlockState,Boolean>();
   boolean cultivating=w.group.commitments.current(a.getUUID()).filter(m->m.goal().purpose()==Purpose.CULTIVATE).isPresent();
   if(CultivationSupplyAdvisor.gather(count(stock,"minecraft:wheat_seeds"),w.group.heldSeeds,w.group.sharedSeeds,w.group.desiredPlots,w.group.farm.planted(),cultivating,hoeSlot(w)>=0)){
     for(var p:w.group.seeds.keySet().stream().filter(x->known(w,x)&&x.distSqr(a.blockPosition())<=100).sorted(Comparator.comparingDouble(x->x.distSqr(a.blockPosition()))).limit(8).toList())
       if(w.level.getBlockState(p).is(Blocks.SHORT_GRASS)&&land(w,p)&&sight(w,p,false))offer(out,w,WorkDirector.Kind.SEED_GATHER,p.toShortString(),p,"minecraft:wheat_seeds",1,74,Math.sqrt(p.distSqr(a.blockPosition()))/8,null,null,true);
   }
   // Fair semantic sample: abundant stone or grass must not crowd every tree and food observation out.
   var countsByOutput=new HashMap<String,Integer>();
   for(var s:w.group.resources.values().stream().filter(x->x.pos().distSqr(a.blockPosition())<=100&&known(w,x.pos())&&capability.computeIfAbsent(x.state(),state->canMine(w,state))).sorted(Comparator.comparing((Seen x)->!relatedResource(w,x)).thenComparingDouble(x->x.pos().distSqr(a.blockPosition()))).filter(x->countsByOutput.merge(x.output(),1,Integer::sum)<=6).limit(30).toList()){
     var p=s.pos();if(!known(w,p)||!w.level.getBlockState(p).equals(s.state())||!sight(w,p,false)||!land(w,p))continue;
     if(s.state().is(Blocks.SWEET_BERRY_BUSH)){
       if(heldNutrition(w,inv)<nutritionNeed(a.hunger,8))offer(out,w,WorkDirector.Kind.ACQUIRE_FOOD,p.toShortString(),p,s.output(),1,a.hunger<16?150:58,Math.sqrt(a.blockPosition().distSqr(p))/8,null,null,true);
       continue;
     }
     // Preserve the surface and existing traveled support; mine only exposed side/top resources.
     if(!resourceSurfaceSafe(w,p))continue;
     boolean log=s.state().is(BlockTags.LOGS);
     if(!fit.computeIfAbsent(s.output(),key->{var id=net.minecraft.resources.ResourceLocation.tryParse(key);return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&a.inventory().stage().addItem(new ItemStack(BuiltInRegistries.ITEM.get(id))).isEmpty();}))continue;
     int deficit=log?w.group.materialNeed:w.group.mineralNeed;
     double val=log?50:s.output().equals("minecraft:diamond")?66:s.output().equals("minecraft:raw_iron")?49:s.output().equals("minecraft:cobblestone")||s.output().equals("minecraft:cobbled_deepslate")?39:42;
     offer(out,w,WorkDirector.Kind.ACQUIRE,p.toShortString(),p,s.output(),1,val+Math.min(15,deficit)+(relatedResource(w,s)?20:0),Math.sqrt(a.blockPosition().distSqr(p))/7,null,null,true);
   }
   if(w.station!=null&&(!known(w,w.station)||!w.level.getBlockState(w.station).is(Blocks.CRAFTING_TABLE)||!land(w,w.station)))w.station=null;
   if(w.furnace!=null&&(!known(w,w.furnace)||!land(w,w.furnace)||!w.level.getBlockState(w.furnace).is(Blocks.FURNACE)))w.furnace=null;
   // L0 rank local verified sites relative to group anchor, not a fixed per-actor layout.
   if(count(stock,"minecraft:crafting_table")+count(stock,"minecraft:chest")+count(stock,"minecraft:furnace")+count(stock,"minecraft:torch")>0){
     var sites=facilitySites(w);
     var roles=new LinkedHashMap<String,String>();
     if(count(stock,"minecraft:crafting_table")>0&&canBuild(w,"table"))roles.put("table","minecraft:crafting_table");
     if(count(stock,"minecraft:furnace")>0&&canBuild(w,"furnace"))roles.put("furnace","minecraft:furnace");
     String chest=chestRole(w);
     if(count(stock,"minecraft:chest")>0&&chest!=null&&canBuild(w,chest))roles.put(chest,"minecraft:chest");
     for(var role:roles.entrySet()){
       var ranked=new HashMap<BlockPos,Double>();
       for(var p:sites){
         if(role.getValue().equals("minecraft:chest")&&(!chestClear(w,p)||!known(w,p.above(2))||!w.level.getBlockState(p.above()).isAir()))continue;
         double value=facilityScore(w,p,role.getKey());if(Double.isFinite(value))ranked.put(p,value);
       }
       for(var entry:ranked.entrySet().stream().sorted(Map.Entry.<BlockPos,Double>comparingByValue().reversed().thenComparing(e->e.getKey().toShortString())).limit(4).toList()){
         var p=entry.getKey();double benefit=(role.getKey().equals("table")?100:role.getKey().equals("furnace")?80:70)+Math.max(-20,Math.min(20,entry.getValue()));
         offer(out,w,WorkDirector.Kind.FACILITY,role.getKey()+":"+p.toShortString(),p,role.getValue(),1,benefit,Math.sqrt(p.distSqr(a.blockPosition()))/8,null,null,true);
       }
     }
     if(count(stock,"minecraft:torch")>0)for(var p:sites){
       boolean adjacent=false;for(var q:Direction.Plane.HORIZONTAL){var floor=p.relative(q).below();if(known(w,floor)&&(w.level.getBlockState(floor).is(Blocks.COBBLESTONE)||w.group.traffic.getOrDefault(p.relative(q),0)>=2))adjacent=true;}
       var c=new InfrastructureAdvisor.Cell(p.toShortString(),0,true,false,false,false,true,w.level.getBrightness(LightLayer.BLOCK,p),adjacent);
       for(var o:InfrastructureAdvisor.evaluate(List.of(c)))offer(out,w,o.kind(),o.target(),p,"minecraft:torch",1,o.benefit(),Math.sqrt(p.distSqr(a.blockPosition()))/8,null,null,true);
     }
   }
   if(excess(count(stock,"minecraft:cobblestone"),reserve(w,new ItemStack(Items.COBBLESTONE),inv),1)>0){
     for(var e:w.group.traffic.entrySet()){
       var floor=e.getKey().below();if(farmNear(w,e.getKey(),0)||e.getKey().distSqr(a.blockPosition())>8||!land(w,floor)||!reach(w,floor,false))continue;
       var state=w.level.getBlockState(floor);
       var c=new InfrastructureAdvisor.Cell(floor.toShortString(),e.getValue(),stand(w,e.getKey()),false,state.is(Blocks.COBBLESTONE),state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT),false,0,false);
       for(var o:InfrastructureAdvisor.evaluate(List.of(c)))offer(out,w,o.kind(),o.target(),floor,"minecraft:cobblestone",1,o.benefit(),0,null,null,true);
     }
   }
   var heating=w.group.heat;
   if(heating!=null&&heating.work().actor().equals(a.getUUID())&&heating.work().due(now)&&land(w,heating.pos())){
     offer(out,w,WorkDirector.Kind.PRODUCE,"heat-collect:"+heating.pos().asLong(),heating.pos(),heating.work().spec().output(),heating.work().spec().quantity(),120,reach(w,heating.pos(),false)?0:1,null,null,true);
   }
   w.warehouses.entrySet().removeIf(e->!warehouseLive(w,e.getValue()));
   for(var storage:w.warehouses.values()){
     if(playerUsing(w,storage)||w.group.relayLocks.locked(storage.store(),now))continue;
     // Refresh from L4 only when this actor can actually inspect the owned chest.
     if(reach(w,storage.pos(),false)&&StorageExecution.visible(a,w.level,storage.pos()).orElse(null)==storage.identity()){
       observeWarehouse(w,storage,StorageExecution.snapshot(storage.identity()),now);
     }
     if(!w.group.stock.fresh(storage.store(),now,STOCK_AGE)){
       offer(out,w,WorkDirector.Kind.INSPECT,storage.role(),storage.pos(),null,0,74,2,null,null,true);continue;
     }
     // Last confirmed stock is advisory; current chest contents must be rechecked at arrival.
     for(var entry:storage.observed().entrySet()){
       int have=count(stock,entry.getKey());boolean food=storage.category().equals("food");
       var id=net.minecraft.resources.ResourceLocation.tryParse(entry.getKey());if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
       var st=new ItemStack(BuiltInRegistries.ITEM.get(id));int demand=reserve(w,st,inv);
       int available=w.group.stock.available(storage.store(),entry.getKey(),now,STOCK_AGE);
       if(available>0&&ledger.free(claim(w,storage.pos()))){
         int personal=demand!=Integer.MAX_VALUE&&have<demand&&(!food||a.hunger<16)?Math.min(demand-have,entry.getValue()):0;
         String name="take:"+storage.role()+":"+entry.getKey();
         offer(out,w,WorkDirector.Kind.HAUL,name,storage.pos(),entry.getKey(),Math.min(16,available),food&&personal>0?110:62,reach(w,storage.pos(),false)?0:2,null,null,true);
         if(personal==0)w.restricted.add(WorkDirector.Kind.HAUL+":"+name);
         if(st.is(Items.WHEAT_SEEDS)&&have==0&&CultivationSupplyAdvisor.target(w.group.desiredPlots,w.group.farm.planted())>0){
           int qty=Math.min(Math.min(4,available),CultivationSupplyAdvisor.target(w.group.desiredPlots,w.group.farm.planted()));
           w.scopes.computeIfAbsent(WorkDirector.Kind.HAUL+":"+name,k->new HashMap<>()).put("CULTIVATE:food",qty);
         }
       }
     }
   }
   var offeredDeposits=new HashSet<String>();
   for(int i=0;i<inv.getContainerSize();i++){
     var s=inv.getItem(i);if(s.isEmpty()||!s.getComponentsPatch().isEmpty()||!offeredDeposits.add(item(s)))continue;
     String type=category(w,s);if(type==null)continue;
     int surplus=excess(count(stock,item(s)),reserve(w,s,inv),16);
     if(surplus<=0)continue;
     var options=w.warehouses.values().stream().filter(storage->ledger.free(claim(w,storage.pos())))
       .map(storage->capacityStore(w,storage,now)).toList();
     for(var ranked:WarehouseCapacityAdvisor.rank(options,type,item(s),surplus,s.getMaxStackSize()).stream().limit(3).toList()){
       var storage=w.warehouses.get(ranked.store().role());
       double benefit=102+Math.max(-15,Math.min(15,ranked.score()));
       offer(out,w,WorkDirector.Kind.HAUL,storage.role()+":"+item(s),storage.pos(),item(s),ranked.quantity(),benefit,ranked.store().distance()/8,null,null,true);
     }
   }
   farmOffers(w,out,stock);planGroup(w);relayOffers(w,out);aidOffers(w,out);aidRuleOffers(w,out,stock);boolean pendingRules=ruleOffers(w,out,stock);
   // Scout scores are bounded by 24; no need to raycast 108 fallback cells when better work exists.
   var active=w.group.commitments.current(a.getUUID()).orElse(null);
   var admissibleGoals=active==null?w.group.goals.stream().filter(g->eligibleGoal(w,g)&&w.group.commitments.available(g)).toList():List.<Goal>of();
   long exploring=workers.values().stream().filter(x->x.group==w.group&&x!=w&&x.task!=null&&x.selected!=null&&x.selected.offer().kind()==WorkDirector.Kind.SCOUT&&!x.selected.offer().target().startsWith("base-return:")).count();
   boolean surveySlot=exploring<Math.max(1,(w.group.memberCount+3)/4);
   if(WorkDirector.choose(out.stream().filter(c->{var o=describe(w,c);return active==null?admissibleGoals.stream().anyMatch(g->initial(w,g,c,o)):allowed(w,active.goal(),c,o);}).map(Candidate::offer).toList(),w.cooldown.keySet()).map(WorkDirector.Decision::score).orElse(0.0)<=24){
     var origin=a.blockPosition();var candidates=new ArrayList<FrontierMemory.Candidate<BlockPos>>();
     var base=w.group.baseSite;
     boolean returnBase=base!=null&&origin.distSqr(base)>36&&count(stock,"minecraft:crafting_table")+count(stock,"minecraft:chest")+count(stock,"minecraft:furnace")>0;
     BlockPos baseLeg=null;double baseDistance=returnBase?origin.distSqr(base):0;
     var offsets=SCOUT_OFFSETS;
     for(int i=0;(surveySlot||returnBase)&&i<Math.min(72,offsets.size())&&candidates.size()<12;i++){
       var p=origin.offset(offsets.get(Math.floorMod(w.scoutCursor++,offsets.size())));
       if(!known(w,p)||HumanProtection.protectedNear(w.level,p)||w.group.context.guarded(contextPos(p))||!w.group.frontier.retry(p,now)||!MoveSession.supported(origin,p)||!walkStand(w,p)||!move.destinationAvailable(a,p)||!walkSight(w,p))continue;
       if(returnBase&&p.distSqr(base)<baseDistance){baseDistance=p.distSqr(base);baseLeg=p.immutable();}
       int visits=0;var history=journal(w);
       for(var d:Direction.Plane.HORIZONTAL){
         var neighbor=p.relative(d);int liveVisits=w.group.frontier.visits(neighbor);
         visits+=Math.min(8,liveVisits)+(liveVisits==0&&history!=null&&history.at(WorldMemory.Kind.VISIT,memoryPos(neighbor),now).isPresent()?1:0);
       }
       double opportunity=w.group.opportunities.stream().anyMatch(x->!x.protect()&&x.center().distance2(contextPos(p))<=16)?4:0;
       candidates.add(new FrontierMemory.Candidate<>(p.immutable(),Math.sqrt(origin.distSqr(p)),p.getY()-origin.getY(),true,true,true,false,opportunity,visits));
     }
     if(baseLeg!=null)offer(out,w,WorkDirector.Kind.SCOUT,"base-return:"+baseLeg.toShortString(),baseLeg,null,0,40,0,null,null,true);
     else if(surveySlot)for(var ranked:w.group.frontier.rank(candidates,now,8))offer(out,w,WorkDirector.Kind.SCOUT,ranked.site().toShortString(),ranked.site(),null,0,ranked.score(),0,null,null,true);
   }
   if(pendingRules&&active==null&&out.stream().noneMatch(c->!w.cooldown.containsKey(c.offer().identity())&&(safety(describe(w,c))||urgentFood(w,c)||collectHeat(c)||isRelay(c)||isAid(c)||w.aidDependencies.containsKey(c.offer().identity())||c.offer().kind()!=WorkDirector.Kind.SCOUT&&admissibleGoals.stream().anyMatch(g->allowed(w,g,c,describe(w,c)))))){
     if(now-w.lastBlocked>=60){w.lastBlocked=now;report(w,"IDLE_REASON","WAITING_RECIPE_ADVICE candidates="+out.size());}return;
   }
   if(!surveySlot&&out.isEmpty()&&now-w.lastBlocked>=60){w.lastBlocked=now;report(w,"IDLE_REASON","SURVEY_QUOTA_WAIT observation_continues=true");}
   commitBest(w,out);
 }
 private static boolean collectHeat(Candidate c){return c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().startsWith("heat-collect:");}
 private boolean currentObjective(Worker w,Goal goal){return (goal.purpose()!=Purpose.PLAYER_AID||validAidGoal(w,goal))&&w.group.goals.stream().anyMatch(x->x.key().equals(goal.key()));}
 private void commitBest(Worker w,List<Candidate> out){
   var a=w.actor;var now=w.level.getGameTime();
   var descriptions=new HashMap<Candidate,Option>();for(var c:out)descriptions.put(c,describe(w,c));
   var m=w.group.commitments.current(a.getUUID()).orElse(null);
   // Standard guard / eating is standing authority, not a new organization-level task.
   var safetyOptions=out.stream().filter(c->safety(descriptions.get(c))||urgentFood(w,c)).toList();
   var emergency=WorkDirector.choose(safetyOptions.stream().map(Candidate::offer).toList(),w.cooldown.keySet());
   if(m!=null&&(m.goal().purpose()==Purpose.EQUIP||m.goal().purpose()==Purpose.FACILITY||m.goal().purpose()==Purpose.SUPPLY||m.goal().purpose()==Purpose.CULTIVATE||m.goal().purpose()==Purpose.INSPECT||m.goal().purpose()==Purpose.DELIVER||m.goal().purpose()==Purpose.REBALANCE||m.goal().purpose()==Purpose.PLAYER_AID)&&!currentObjective(w,m.goal())){
     closeMission(w,SettlementCommitments.State.PAUSED,"L1 portfolio no longer has this deficit or condition");m=null;
   }
   if(m!=null&&m.goal().purpose()==Purpose.SURVEY&&w.group.goals.stream().anyMatch(g->g.purpose()!=Purpose.SURVEY&&eligibleGoal(w,g)&&w.group.commitments.available(g)&&out.stream().anyMatch(c->c.offer().kind()!=WorkDirector.Kind.SCOUT&&!w.cooldown.containsKey(c.offer().identity())&&!safety(descriptions.get(c))&&allowed(w,g,c,descriptions.get(c))))){
     closeMission(w,SettlementCommitments.State.PAUSED,"survey yielded to observed productive work");m=null;
   }
   var retrieval=WorkDirector.choose(out.stream().filter(SettlementSession::collectHeat).map(Candidate::offer).toList(),w.cooldown.keySet());
   if(emergency.isEmpty()&&retrieval.isEmpty()&&m==null){selectMission(w,out,descriptions);m=w.group.commitments.current(a.getUUID()).orElse(null);}
   if(m!=null&&(now-m.issued()>2400||m.steps()>=24||m.failures()>=5)){closeMission(w,SettlementCommitments.State.PAUSED,"bounded local planning exhausted; L2 may reassign");m=null;}
   var mission=m;
   var scoped=out.stream().filter(c->safety(descriptions.get(c))||urgentFood(w,c)||mission!=null&&allowed(w,mission.goal(),c,descriptions.get(c))).toList();
   var advised=mission==null?List.<Candidate>of():scoped.stream().filter(c->scoped(w,mission.goal(),c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
   if(mission!=null&&mission.goal().purpose()==Purpose.PLAYER_AID&&scoped.stream().anyMatch(c->isAid(c)&&!w.cooldown.containsKey(c.offer().identity())))
     advised=scoped.stream().filter(SettlementSession::isAid).toList();
   // A validated direct dependency receives precedence within this mission; safety remains first.
   var productive=scoped.stream().filter(c->c.offer().kind()!=WorkDirector.Kind.SCOUT&&!w.cooldown.containsKey(c.offer().identity())).toList();
   var advisedProductive=advised.stream().filter(productive::contains).toList();
   var actionable=advisedProductive.isEmpty()?productive:advisedProductive;
   if(mission!=null&&mission.goal().purpose()==Purpose.CULTIVATE){
     var plotActions=productive.stream().filter(c->Set.of(WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST,WorkDirector.Kind.TILL).contains(c.offer().kind())).toList();
     if(!plotActions.isEmpty()){
       var renew=plotActions.stream().filter(c->c.offer().kind()!=WorkDirector.Kind.TILL).toList();
       actionable=renew.isEmpty()?plotActions:renew;
     }
   }
   var decision=emergency.isPresent()?emergency:retrieval.isPresent()?retrieval:WorkDirector.choose((actionable.isEmpty()?scoped:actionable).stream().map(Candidate::offer).toList(),w.cooldown.keySet());
   if(decision.isEmpty()){
     if(mission!=null&&now-w.missionBlockedAt>=10){w.missionBlockedAt=now;if(++w.blocked==2)requestSupport(w,mission);if(w.blocked>=5){if(w.group.commitments.pending(now).stream().anyMatch(r->r.parent().equals(mission.id())))report(w,"L1_REVIEW_REQUIRED","parent="+mission.id()+" reason=unresolved assistance within local budget; no preemption");
       report(w,"L2_RECONCILE","goal="+mission.goal().key()+" action=release_blocked_member remaining_authorized_goals="+w.group.goals.size());closeMission(w,SettlementCommitments.State.PAUSED,"L3 blocked; L2 releases member for existing goals");}}
     if(now-w.lastBlocked>=60){w.lastBlocked=now;report(w,"BLOCKED","no current admissible work offer (observed="+w.resources.size()+", candidates="+out.size()+", scoped="+scoped.size()+")");}return;
   }
   var o=decision.get().offer();var c=out.stream().filter(x->x.offer().equals(o)).findFirst().orElseThrow();
   w.withdrawAllowance=0;
   AidDependency dep=mission!=null&&mission.goal().purpose()==Purpose.PLAYER_AID&&aidScoped(w,mission.goal(),c)?w.aidDependencies.get(c.offer().identity()):null;
   if(mission!=null&&scoped(w,mission.goal(),c)){
    int advisedQty=w.scopes.get(c.offer().identity()).get(mission.goal().key());
    if(c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))w.withdrawAllowance=advisedQty;
    if(c.offer().kind()==WorkDirector.Kind.PRODUCE||c.offer().kind()==WorkDirector.Kind.HAUL&&w.withdrawAllowance>0||dep!=null&&c.offer().kind()==WorkDirector.Kind.PICKUP)
      c=new Candidate(c.offer(),c.pos(),c.item(),c.offer().kind()==WorkDirector.Kind.PRODUCE?advisedQty:Math.min(advisedQty,c.quantity()),c.enemy(),c.drop(),c.claim());
    report(w,"L0_DEPENDENCY","goal="+mission.goal().key()+" next="+c.offer().kind()+" item="+c.item()+" planned="+advisedQty);
   }
   String role=dep==null?constructionRole(w,c):null;
   if(role!=null&&!w.group.board.reserve(role,a.getUUID(),now,now+300))return;
   var task=ledger.start(a.getUUID(),o,c.claim(),now);
   if(task.isEmpty()){if(role!=null)w.group.board.release(role,a.getUUID());return;}
   w.stockClaim=null;
   if(isAid(c)&&!startAid(w,c,mission,now)){ledger.finish(task.get());w.cooldown.put(c.offer().identity(),now+30);return;}
   if(isRelay(c)&&!startRelay(w,c,mission,now)){ledger.finish(task.get());w.cooldown.put(c.offer().identity(),now+30);return;}
   if(c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")){
     String warehouseRole=c.offer().target().split(":",3)[1];var wh=w.warehouses.get(warehouseRole);
     int need=withdrawalNeed(w,c);
     int qty=wh==null?0:Math.min(Math.min(c.quantity(),need),w.group.stock.available(wh.store(),c.item(),now,STOCK_AGE));
     if(dep!=null)qty=Math.min(qty,aidSourceLimit(w,c,now));
     if(qty>0)w.stockClaim=w.group.stock.reserve(wh.store(),c.item(),a.getUUID(),mission==null?null:mission.id(),qty,now,now+600,STOCK_AGE).orElse(null);
     if(w.stockClaim==null){ledger.finish(task.get());w.cooldown.put(c.offer().identity(),now+30);return;}
     report(w,"STOCK_RESERVED","store="+wh.store()+" item="+c.item()+" qty="+qty+" claim="+w.stockClaim.id());
   }
   w.activeCraft=mission==null?null:w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).get(mission.goal().key());
   w.activeCraftMission=w.activeCraft==null?null:mission.id();w.activeCraftEmergency=false;
   if(w.activeCraft==null&&urgentFood(w,c)&&c.offer().target().startsWith("rule:")){
     w.activeCraft=w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).get("SUPPLY:food");
     w.activeCraftEmergency=w.activeCraft!=null;
   }
   w.taskMission=mission!=null&&!w.activeCraftEmergency&&!safety(describe(w,c))&&allowed(w,mission.goal(),c,describe(w,c))?mission.id():null;
   if(collectHeat(c)&&mission!=null&&w.group.heat!=null&&Objects.equals(w.group.heat.work().mission(),mission.id()))w.taskMission=mission.id();
   w.activeAidDependency=dep;w.buildRole=role;w.task=task.get();w.selected=c;w.phase="START";w.blocked=0;w.transferred=0;
   w.beforeItem=c.item()==null?0:count(CraftBackend.plainStock(a.inventory().stage()),c.item());
   researchBegin(w);
   if(dep!=null)report(w,"AID_DEPENDENCY","request="+dep.request()+" mode="+dep.step().mode()+" item="+dep.step().item()+" qty="+c.quantity()+" recipe="+dep.step().reference());
   if(mission!=null&&mission.id().equals(w.interruptedMission)&&!safety(describe(w,c))&&!urgentFood(w,c)){
     report(w,"MISSION_REPLANNED","id="+mission.id()+" new_task="+w.task.id()+" old_action_not_replayed=true");w.interruptedMission=null;
   }
   report(w,"DECISION","kind="+o.kind()+" target="+o.target()+" score="+decision.get().score()+" site="+(c.pos()==null?"none":c.pos().asLong()));advance(w);
 }
 private void requestSupport(Worker w,SettlementCommitments.Mission m){
   String needed=null;
   var g=m.goal();w.lastSupportAt=w.level.getGameTime();
   var advice=g.purpose()==Purpose.PLAYER_AID?w.aidAdvice:w.advice;
   if(w.furnace==null&&advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.missing().contains("station:furnace")))needed="FACILITY:furnace";
   if(w.station==null&&advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.missing().contains("station:table")))needed="FACILITY:table";
   if(g.purpose()==Purpose.EQUIP&&w.station==null||g.purpose()==Purpose.CULTIVATE&&hoeSlot(w)<0&&w.station==null)needed="FACILITY:table";
   if(g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")&&!hasPick(w))needed="EQUIP:basic_pick";
   if(g.purpose()==Purpose.FACILITY)needed="SUPPLY:"+(g.subject().equals("furnace")?"minerals":"materials");
   if(g.purpose()==Purpose.SUPPLY&&g.delivery()&&w.warehouses.values().stream().noneMatch(wh->wh.category().equals(g.subject())))needed="FACILITY:"+g.subject();
   if(needed==null){report(w,"ASSIST_REQUEST","goal="+g.key()+" reason=local route or capability unresolved; no confirmed compatible helper goal");return;}
   final String key=needed;
   var authorized=w.group.goals.stream().filter(x->x.key().equals(key)).findFirst().orElse(null);
   if(authorized==null){report(w,"L1_REVIEW_REQUIRED","parent="+m.id()+" unmet="+key+" reason=outside current delegated portfolio");w.group.planDirty=true;return;}
   if(w.group.commitments.request(w.actor.getUUID(),key,w.level.getGameTime(),w.level.getGameTime()+60)){
     report(w,"ASSIST_REQUEST","parent="+m.id()+" need="+key+" requester="+w.actor.getUUID());
     if(w.group.commitments.available(authorized))report(w,"L2_ASSIST_PENDING","parent="+m.id()+" need="+key+" only idle qualified members");
     else report(w,"L2_ASSIST_EXISTING","parent="+m.id()+" need="+key+" existing commitments retained");
   }
 }
 private boolean urgentFood(Worker w,Candidate c){
   if(w.actor.hunger>=16)return false;
   var o=describe(w,c);
   return "food".equals(o.role())&&(!w.restricted.contains(c.offer().identity())||o.kind()==WorkDirector.Kind.PRODUCE&&w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).containsKey("SUPPLY:food"))&&(o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.ACQUIRE_FOOD||o.kind()==WorkDirector.Kind.HAUL&&o.taking()||o.kind()==WorkDirector.Kind.PRODUCE);
 }
 private void observeMission(Worker w,boolean ok,String outcome){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(m==null)return;
   var c=w.selected;var g=m.goal();var o=describe(w,c);int credit=0;
   var disposition=MissionActionAccounting.classify(c.offer().kind(),outcome,m.id().equals(w.taskMission));
   if(disposition==MissionActionAccounting.Disposition.INTERRUPTED){
     if(!m.id().equals(w.taskMission))return;
     w.interruptedMission=m.id();report(w,"MISSION_INTERRUPTED","id="+m.id()+" reason="+outcome+" replan=true");return;
   }
   if(disposition!=MissionActionAccounting.Disposition.MISSION_ACTION)return;
   if(collectHeat(c)&&(!outcome.equals("HEAT_COLLECTED")||w.group.heat==null||!Objects.equals(w.group.heat.work().mission(),m.id())))return;
   if(ok){
     int gain=c.item()==null?0:Math.max(0,count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item())-w.beforeItem);
     if(collectHeat(c))gain=outcome.equals("HEAT_COLLECTED")?c.quantity():0;
     boolean matching=Objects.equals(g.subject(),o.role());
     credit=switch(g.purpose()){
       case FACILITY -> o.kind()==WorkDirector.Kind.FACILITY&&matching&&w.group.board.site(g.subject()).isPresent()?1:0;
       case EQUIP -> g.subject().equals("basic_pick")?supports(w,Blocks.STONE.defaultBlockState())?1:0:g.subject().equals("pick")?ironOreTool(w)?1:0:g.subject().equals("deep_pick")?deepTool(w)?1:0:weapon(w)?1:0;
       case PLAYER_AID -> isAid(c)&&outcome.equals("AID_DELIVERED")?1:0;
       case REBALANCE -> isRelay(c)&&outcome.equals("RELAY_DELIVERED")?1:0;
        case DELIVER -> o.kind()==WorkDirector.Kind.HAUL&&matching&&!o.taking()&&!isRelay(c)?w.transferred:0;
       case SUPPLY -> matching?(g.delivery()?o.kind()==WorkDirector.Kind.HAUL&&!o.taking()?w.transferred:0:(o.kind()==WorkDirector.Kind.ACQUIRE||o.kind()==WorkDirector.Kind.ACQUIRE_FOOD||o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.PRODUCE)?gain:0)*("food".equals(g.subject())?nutrition(w,c.item()):1):0;
       case RECOVER -> o.kind()==WorkDirector.Kind.PICKUP&&matching?gain:0;
       case SURVEY -> o.kind()==WorkDirector.Kind.SCOUT&&outcome.equals("SURVEY_GAIN")?1:0;
       case INFRASTRUCTURE -> o.kind()==WorkDirector.Kind.LIGHT||o.kind()==WorkDirector.Kind.ROAD?1:0;
       case INSPECT -> o.kind()==WorkDirector.Kind.INSPECT&&matching?1:0;
       case CULTIVATE -> (o.kind()==WorkDirector.Kind.PLANT||o.kind()==WorkDirector.Kind.HARVEST&&outcome.equals("RENEWAL_OBSERVED"))
         &&w.group.farm.get(c.pos()).filter(plot->plot.stage()==FarmLedger.Stage.PLANTED).isPresent()?1:0;
     };
   }
   var revised=w.group.commitments.observe(w.actor.getUUID(),m.id(),w.task.id(),ok,credit,outcome+" kind="+o.kind()+" item="+c.item()+" transfer="+w.transferred).orElse(null);
   if(revised==null)return;
   report(w,"MISSION_PROGRESS","id="+m.id()+" goal="+g.key()+" delta="+credit+" progress="+revised.progress()+"/"+g.quantity()+" steps="+revised.steps()+" outcome="+outcome);
   if(g.purpose()==Purpose.SURVEY&&outcome.equals("SURVEY_NO_NEW_EVIDENCE"))closeMission(w,SettlementCommitments.State.PAUSED,"no relevant new survey evidence");
   else if(revised.progress()>=g.quantity())closeMission(w,SettlementCommitments.State.ACCEPTED,"confirmed task acceptance");
   else if(revised.steps()>=3&&credit==0&&w.level.getGameTime()-w.lastSupportAt>=100&&w.advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.status()!=RecipeNeedAdvisor.Status.FOUND&&x.status()!=RecipeNeedAdvisor.Status.ALREADY))requestSupport(w,revised);
 }
 private int withdrawalNeed(Worker w,Candidate c){
   var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return 0;
   var inv=w.actor.inventory().stage();var st=new ItemStack(BuiltInRegistries.ITEM.get(id));int d=reserve(w,st,inv);
   return Math.max(w.withdrawAllowance,d==Integer.MAX_VALUE?0:Math.max(0,d-count(CraftBackend.plainStock(inv),c.item())));
 }
 private static boolean farmNear(Worker w,BlockPos p,int radius){
   if(w.group.farm.owns(p))return true;if(radius==0)return false;for(var d:Direction.values())if(w.group.farm.owns(p.relative(d)))return true;return false;
 }
 private void chooseBase(Worker w){
   var g=w.group;if(g.baseSite!=null)return;
   if(!g.board.snapshot().isEmpty()){
     g.baseSite=g.board.site("table").orElseGet(()->g.board.snapshot().values().iterator().next()).immutable();
     report(w,"BASE_SELECTED","site="+g.baseSite.toShortString()+" source=existing_facility");return;
   }
   var candidates=new ArrayList<BaseSiteAdvisor.Site>();var a=w.actor;var origin=a.blockPosition();
   for(int dx:new int[]{0,-2,2,-4,4})for(int dz:new int[]{0,-2,2,-4,4}){
     var p=origin.offset(dx,0,dz);
     if(p.distSqr(g.anchor)>144||!land(w,p)||!walkStand(w,p)||!walkSight(w,p))continue;
     int faces=0;for(var d:Direction.Plane.HORIZONTAL)if(walkStand(w,p.relative(d))&&land(w,p.relative(d)))faces++;
     boolean water=g.water.keySet().stream().anyMatch(q->q.distSqr(p)<=64&&known(w,q)&&w.level.getBlockState(q).is(Blocks.WATER));
     candidates.add(new BaseSiteAdvisor.Site(new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),faces,Math.sqrt(p.distSqr(g.anchor)),water,true));
   }
   BaseSiteAdvisor.select(candidates).ifPresent(site->{var c=site.cell();g.baseSite=new BlockPos(c.x(),c.y(),c.z());
     report(w,"BASE_SELECTED","site="+g.baseSite.toShortString()+" clear_faces="+site.clearNeighbors()+" water="+site.waterNearby());});
 }
 private static boolean inBase(Worker w,BlockPos p){
   var b=w.group.baseSite;
   return b!=null&&BaseSiteAdvisor.inDistrict(new VoxelTerrain.Cell(b.getX(),b.getY(),b.getZ()),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),8);
 }
 /** Keep the shared plaza and observed service approaches clear. No terrain is claimed by advice. */
 private static boolean baseAccess(Worker w,BlockPos p){
   var b=w.group.baseSite;
   if(b!=null&&BaseLayoutAdvisor.central(resourceCell(b),resourceCell(p)))return true;
   if(w.group.traffic.getOrDefault(p,0)>=2)return true;
   for(var q:w.group.board.snapshot().values()){
     if(q.equals(p))return true;
     if(Math.abs(q.getY()-p.getY())<=1&&Math.abs(q.getX()-p.getX())+Math.abs(q.getZ()-p.getZ())==1)return true;
   }
   return false;
 }
 private static double facilityScore(Worker w,BlockPos p,String role){
   if(w.group.baseSite==null||baseAccess(w,p)||!placeable(w,p,false))return Double.NEGATIVE_INFINITY;
   int faces=0;
   for(var d:Direction.Plane.HORIZONTAL)if(walkStand(w,p.relative(d))&&land(w,p.relative(d))&&!farmNear(w,p.relative(d),0))faces++;
   var sites=new HashMap<String,VoxelTerrain.Cell>();
   w.group.board.snapshot().forEach((k,v)->sites.put(k,resourceCell(v)));
   var site=new BaseLayoutAdvisor.Site(resourceCell(p),faces,Math.sqrt(p.distSqr(w.actor.blockPosition())),w.group.traffic.getOrDefault(p,0),true);
   return BaseLayoutAdvisor.score(resourceCell(w.group.baseSite),site,role,sites,Set.of());
 }
 private List<BlockPos> facilitySites(Worker w){
   if(w.group.baseSite==null)return List.of();
   var center=w.actor.blockPosition();var candidates=new ArrayList<BlockPos>();
   var offsets=new ArrayList<BlockPos>();
   for(int dx=-5;dx<=5;dx++)for(int dz=-5;dz<=5;dz++)if(Math.abs(dx)+Math.abs(dz)>=2&&Math.abs(dx)+Math.abs(dz)<=6)for(int dy:new int[]{0,-1,1})offsets.add(new BlockPos(dx,dy,dz));
   offsets.sort(Comparator.comparingDouble(x->x.distSqr(BlockPos.ZERO)));
   for(int i=0;i<Math.min(24,offsets.size());i++){
     var p=center.offset(offsets.get(Math.floorMod(w.siteCursor++,offsets.size())));
     if(inBase(w,p)&&!baseAccess(w,p)&&placeable(w,p,false))candidates.add(p.immutable());
   }
   return List.copyOf(candidates);
 }
 private static boolean placeable(Worker w,BlockPos p){return placeable(w,p,true);}
 private static boolean placeable(Worker w,BlockPos p,boolean requireReach){
   return !farmNear(w,p,1)&&land(w,p)&&(requireReach?reach(w,p,true):sight(w,p,true))&&stand(w,p)&&!w.actor.getBoundingBox().intersects(new AABB(p))&&w.level.getEntities(w.actor,new AABB(p)).isEmpty();
 }
 private static boolean chestClear(Worker w,BlockPos p){
   for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(!known(w,q)||w.level.getBlockState(q).is(Blocks.CHEST))return false;}return true;
 }
 private static boolean playerUsing(Worker w,Warehouse c){
   Long until=w.group.playerAccess.get(c.store());if(until==null)return false;
   var entity=w.group.sponsor==null?null:w.level.getEntity(w.group.sponsor);
   if(entity instanceof net.minecraft.server.level.ServerPlayer player&&player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(c.pos()))<=64&&player.containerMenu!=player.inventoryMenu)return true;
   if(w.level.getGameTime()<=until)return true;
   w.group.playerAccess.remove(c.store());return false;
 }
 /** A summoning player explicitly invoking the group may open its own shared chest with empty hand.
  * Real edits still go through normal HumanProtection. No arbitrary player inventory access. */
 boolean sharedAccess(ServerLevel level,BlockPos pos,UUID player){
   for(var w:workers.values())if(w.level==level&&player.equals(w.group.sponsor)){
     for(var wh:w.group.warehouses.values())if(wh.pos().equals(pos)&&warehouseLive(w,wh)){
       w.group.playerAccess.put(wh.store(),level.getGameTime()+40);w.group.stock.invalidate(wh.store());w.group.saturatedStores.remove(wh.store());w.group.emptySlots.remove(wh.store());w.group.relayLocks.invalidate(wh.store());w.group.planDirty=true;
       report(w,"PLAYER_SHARED_ACCESS","role="+wh.category()+" store="+wh.store()+" stock_invalidated=true");return true;
     }
   }return false;
 }
 private static boolean markerMatchesStatic(Worker w,Warehouse c){
    var marker=RecoveryNbt.marker(c.identity());
    return marker!=null&&w.actor.recoveryIdentity!=null&&marker.matches(w.actor.recoveryIdentity,w.level.dimension().location().toString(),memoryPos(c.pos()))
      &&marker.token().equals(c.store())&&marker.role().equals(c.role());
  }
  private static boolean warehouseLive(Worker w,Warehouse c){
   return land(w,c.pos())&&w.level.getBlockEntity(c.pos())==c.identity()&&!c.identity().isRemoved()&&w.level.getBlockState(c.pos()).is(Blocks.CHEST)
      &&(w.group.sponsor==null||markerMatchesStatic(w,c));
 }
 private boolean approach(Worker w,BlockPos target){
   var origin=w.actor.blockPosition();w.routeFrom=null;w.routeTo=null;
   // Same task/target cannot loop through the same approach position indefinitely.
   if(!w.approachTried.containsKey(target)&&w.approachTried.size()>=8)return false;
   var tried=w.approachTried.computeIfAbsent(target.immutable(),k->new HashSet<>());
   if(tried.size()>=8)return false;
   // L0 returns geometric reach candidates, L4 observes and admits actual stands.
   var excluded=tried.stream().map(p->new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ())).collect(java.util.stream.Collectors.toSet());
   var from=new VoxelTerrain.Cell(origin.getX(),origin.getY(),origin.getZ());
   var destination=new VoxelTerrain.Cell(target.getX(),target.getY(),target.getZ());
   for(var c:ApproachAdvisor.stations(from,destination,w.actor.getEyePosition().y-w.actor.getY(),3.0,excluded)){
     var q=new BlockPos(c.x(),c.y(),c.z());
     if(walkStand(w,q)&&walkSight(w,q)&&move.destinationAvailable(w.actor,q)&&MoveSession.supported(origin,q)){
       move.assign(w.actor,q);
       if(move.active(w.actor)){tried.add(q.immutable());return true;}
     }
   }
   // A confirmed historical corridor may reach around a corner. Never repeat a no-op.
   if(known(w,target)&&(origin.distSqr(target)>16||!sight(w,target,w.level.getBlockState(target).isAir()))){
     var path=w.group.travel.route(origin,p->p.distSqr(target)<=4,p->inside(w,p),w.level.getGameTime(),768);
     if(!path.isEmpty()){
       BlockPos leg=null;for(int i=0;i<Math.min(5,path.size());i++){
         var q=path.get(i);
         if(walkStand(w,q)&&walkSight(w,q)&&move.destinationAvailable(w.actor,q)&&MoveSession.supported(origin,q)){
           if(!q.equals(origin)&&!tried.contains(q))leg=q;
         }else break;
       }
       if(leg!=null){move.assign(w.actor,leg);if(move.active(w.actor)){tried.add(leg.immutable());w.routeFrom=origin.immutable();w.routeTo=path.get(0);report(w,"TRAVEL_HINT_USED","waypoint="+leg.toShortString()+" target="+target.toShortString()+" remembered_route="+path.size());return true;}}
       else w.group.travel.failed(origin,path.get(0),w.level.getGameTime());
     }
   }
   BlockPos best=null;double closest=origin.distSqr(target);
   for(int dx=-5;dx<=5;dx+=2)for(int dz=-5;dz<=5;dz+=2)for(int dy=-1;dy<=1;dy++){
     var q=origin.offset(dx,dy,dz);double d=q.distSqr(target);
     if(d<closest&&!tried.contains(q)&&walkStand(w,q)&&move.destinationAvailable(w.actor,q)&&walkSight(w,q)&&MoveSession.supported(origin,q)){closest=d;best=q;}
   }
   if(best==null)return false;move.assign(w.actor,best);if(!move.active(w.actor))return false;
   tried.add(best.immutable());return true;
 }
 private boolean supportLand(Worker w,BlockPos p){
   return baseLand(w,p)&&(!inBase(w,p)||!baseAccess(w,p)||TemporarySupportSession.reserved(w.level,p))&&!farmNear(w,p,1)&&ledger.free(claim(w,p))
     &&w.group.board.snapshot().values().stream().noneMatch(q->q.distSqr(p)<=4);
 }
 private boolean tryVertical(Worker w,BlockPos target){
   if(w.support!=null||w.activeAidDependency!=null||w.task==null||w.selected.offer().kind()!=WorkDirector.Kind.ACQUIRE
     ||w.supportTried.size()>=4||w.supportTried.contains(w.actor.blockPosition())||!land(w,target)||!sight(w,target,false))return false;
   if(!freeHand(w))return false;
   var task=w.task;var actor=w.actor;
   var instance=TemporarySupportSession.start(actor,w.level,mine,target,w.selected.item(),
     p->supportLand(w,p),p->known(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true),
     ()->live(w)&&w.task==task&&ledger.current(actor.getUUID()).filter(task::equals).isPresent()
       &&w.level.getGameTime()-task.issued()<=2400&&land(w,target),()->miningPolicy(w));
   w.supportTried.add(actor.blockPosition().immutable());
   if(instance.isEmpty())return false;
   move.stop(actor);w.support=instance.get();w.phase="SUPPORT_ASCEND";
   report(w,"SUPPORT_PLAN","target="+target.toShortString()+" base="+w.support.base().toShortString());
   return true;
 }
 private void observeNewResourceDrops(Worker w){
   for(var id:mine.observedDrops(w.actor)){
     var entity=w.level.getEntity(id);
     if(!(entity instanceof ItemEntity e)||!e.isAlive()||!item(e.getItem()).equals(w.selected.item())||!baseLand(w,e.blockPosition())||!PickupSession.unrestricted(e))continue;
     if(w.resourceDrops.size()<32)w.resourceDrops.add(e.getUUID());
   }
 }
 private void collectResourceDrops(Worker w){
   w.resourceQuantity=0;
   for(var id:w.resourceDrops){var entity=w.level.getEntity(id);if(entity instanceof ItemEntity e&&e.isAlive()&&item(e.getItem()).equals(w.selected.item())&&land(w,e.blockPosition())&&PickupSession.unrestricted(e))w.resourceQuantity=Math.min(16,w.resourceQuantity+e.getItem().getCount());}
   if(w.resourceQuantity<=0){completeResource(w,false,"BLOCK_REMOVED_NO_ATTRIBUTABLE_DROP");return;}
   var ids=Set.copyOf(w.resourceDrops);var c=w.selected;
   pickup.assignScoped(w.actor,c.item(),w.resourceQuantity,e->land(w,e.blockPosition())&&ids.contains(e.getUUID()));
   w.phase="PICKUP";
 }
 private void completeResource(Worker w,boolean ok,String outcome){
   if(w.supportItem!=null&&!w.supportDebris.isEmpty()){
     var ids=Set.copyOf(w.supportDebris);int count=0;
     for(var id:ids){
       var entity=w.level.getEntity(id);
       if(entity instanceof ItemEntity e&&e.isAlive()&&item(e.getItem()).equals(w.supportItem)&&land(w,e.blockPosition())&&PickupSession.unrestricted(e))count=Math.min(5,count+e.getItem().getCount());
     }
     if(count>0){
       w.resourceOk=ok;w.resourceOutcome=outcome;
       pickup.assignScoped(w.actor,w.supportItem,count,e->land(w,e.blockPosition())&&ids.contains(e.getUUID()));
       w.phase="SUPPORT_RECLAIM";return;
     }
   }
   finish(w,ok,outcome);
 }
 private static VoxelTerrain.Cell resourceCell(BlockPos p){return new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ());}
 private boolean processLive(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return w.task!=null&&live(w)&&ledger.current(w.actor.getUUID()).filter(w.task::equals).isPresent()
     &&m!=null&&m.id().equals(w.taskMission)&&currentObjective(w,m.goal());
 }
 /** Apply the same surface/plot/facility protection to each step of a batch. */
 private static boolean resourceSurfaceSafe(Worker w,BlockPos p){
   if(p.equals(w.actor.blockPosition().below())||w.group.traffic.containsKey(p.above())
     ||farmNear(w,p,0)||farmNear(w,p.above(),0))return false;
   if(w.group.board.snapshot().values().stream().anyMatch(q->q.equals(p)||q.below().equals(p)))return false;
   return !baseAccess(w,p.above());
 }
 private boolean startResourceMining(Worker w,BlockPos p){
   if(!processLive(w)||!land(w,p)||!resourceSurfaceSafe(w,p)||!reach(w,p,false)||w.resourceExpected==null||!w.level.getBlockState(p).equals(w.resourceExpected))return false;
   if(!freeHand(w)||!MiningAuthority.grant(w.actor,w.level,p,p)||!mine.assign(w.actor,p,miningPolicy(w)))return false;
   w.phase="MINING";return true;
 }
 private boolean continueResourceProcess(Worker w,BlockPos last){
   if(w.harvestProcess==null||w.activeAidDependency!=null||!processLive(w)||w.batchRemoved>=6)return false;
   if(w.support!=null&&!w.support.readySafe())return false;
   for(var c:w.harvestProcess.candidates()){
     var p=new BlockPos(c.x(),c.y(),c.z());
     if(!land(w,p)||!sight(w,p,false)||!ledger.free(claim(w,p))||!resourceSurfaceSafe(w,p))continue;
     var state=w.level.getBlockState(p);
     if(!canMine(w,state)||!Objects.equals(resource(w,p,state),w.harvestProcess.item()))continue;
     boolean reachable=reach(w,p,false);
     boolean elevated=!reachable&&w.support!=null&&p.getY()>w.actor.blockPosition().getY();
     if(!reachable&&!elevated&&(w.support!=null||w.batchMoves>=2))continue;
     if(!w.harvestProcess.attempt(c)||!ledger.extend(w.task,claim(w,p)))continue;
     w.activeResourcePos=p.immutable();w.resourceExpected=state;
     if(reachable&&startResourceMining(w,p)){
       report(w,"RESOURCE_PROCESS_CONTINUE","target="+p.toShortString()+" removed="+w.batchRemoved+" method="+(w.support==null?"ground":"platform"));return true;
     }
     if(elevated&&w.support.extendTo(p,q->known(w,q)&&w.level.getBlockState(q).isAir()&&sight(w,q,true))){
       w.phase="SUPPORT_ASCEND";report(w,"RESOURCE_PROCESS_CONTINUE","target="+p.toShortString()+" removed="+w.batchRemoved+" method=extend_platform");return true;
     }
     if(w.support==null&&!reachable&&w.batchMoves<2){
       w.batchMoves++;
       if(tryVertical(w,p)){
         report(w,"RESOURCE_PROCESS_CONTINUE","target="+p.toShortString()+" removed="+w.batchRemoved+" method=new_platform");return true;
       }
       if(approach(w,p)){
         w.phase="RESOURCE_APPROACH";report(w,"RESOURCE_PROCESS_CONTINUE","target="+p.toShortString()+" removed="+w.batchRemoved+" method=approach");return true;
       }
     }
     MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(w.task,claim(w,p));
   }
   return false;
 }
 private void finishResource(Worker w,String failure){
   if(w.support!=null&&w.support.state()==TemporarySupportSession.State.READY){
     if(w.support.beginDescent()){
       w.afterSupport=failure;w.phase="SUPPORT_DESCEND";return;
     }
     finish(w,false,"SUPPORT_DESCENT_UNAVAILABLE");return;
   }
   if(failure!=null&&w.batchRemoved==0)completeResource(w,false,failure);
   else {if(failure!=null)report(w,"RESOURCE_BATCH_PARTIAL","removed="+w.batchRemoved+" final_reason="+failure);collectResourceDrops(w);}
 }
 private void finish(Worker w,boolean ok,String outcome){
   researchEnd(w,ok,outcome);
   if(w.activeAidDependency!=null)report(w,"AID_DEPENDENCY_RESULT","request="+w.activeAidDependency.request()+" mode="+w.activeAidDependency.step().mode()+" item="+w.activeAidDependency.step().item()+" outcome="+outcome+" confirmed="+ok);
   if(w.selected.offer().kind()==WorkDirector.Kind.SCOUT&&!outcome.startsWith("PREEMPTED_BY_")){
     if(ok||outcome.equals("SURVEY_NO_NEW_EVIDENCE"))w.group.frontier.surveyed(w.selected.pos(),w.level.getGameTime());
     else w.group.frontier.blocked(w.selected.pos(),w.level.getGameTime());
   }
   if(!ok&&outcome.contains("NO_REACHABLE_DROP")){
     if(w.selected.drop()!=null&&w.group.dropRetry.size()<256)w.group.dropRetry.put(w.selected.drop(),w.level.getGameTime()+200);
     for(var id:w.resourceDrops)if(w.group.dropRetry.size()<256)w.group.dropRetry.put(id,w.level.getGameTime()+200);
   }
   report(w,outcome.equals("HEAT_LOADED_PENDING_OUTPUT")?"HEAT_LOAD_EFFECT":ok?"EFFECT_OBSERVED":"TASK_BLOCKED",outcome+" kind="+w.selected.offer().kind()+" target="+w.selected.offer().target());
   if(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))captureRecovery(w,true);
    else if(!ok)captureRecovery(w,false);
    else w.actor.recoveryCheckpoint=null;
    observeMission(w,ok,outcome);
    cancelAid(w,outcome);cancelRelay(w,outcome);
   w.group.stock.release(w.stockClaim);w.stockClaim=null;w.withdrawAllowance=0;
   if(w.buildRole!=null){if(!ok||w.selected.offer().kind()==WorkDirector.Kind.FACILITY)w.group.board.release(w.buildRole,w.actor.getUUID());else if(w.group.commitments.current(w.actor.getUUID()).isPresent())w.group.board.reserve(w.buildRole,w.actor.getUUID(),w.level.getGameTime(),w.level.getGameTime()+300);w.buildRole=null;}
   if(!outcome.startsWith("PREEMPTED_BY_"))w.cooldown.put(w.selected.offer().identity(),w.level.getGameTime()+(ok?30:180));
   if(w.cooldown.size()>1024)w.cooldown.clear();
   if(!ok&&w.actor.visualAction()==ActionPresentation.EAT)w.actor.clearPresentation(ActionPresentation.EAT);halt(w);ledger.finish(w.task);w.task=null;w.selected=null;w.phase="IDLE";w.activeAidDependency=null;w.activeCraft=null;w.activeCraftMission=null;w.activeCraftEmergency=false;w.taskMission=null;w.food=null;w.expected=null;w.approachTried.clear();w.supportTried.clear();w.resourceDrops.clear();w.batchTried.clear();w.activeResourcePos=null;w.batchRemoved=0;w.harvestProcess=null;w.resourceExpected=null;w.batchMoves=0;w.surveyEvidence=null;w.surveyWaitAt=0;w.resourceQuantity=0;w.afterSupport=null;w.supportDebris.clear();w.supportItem=null;w.resourceOutcome=null;w.resourceOk=false;w.ready=0;w.routeFrom=null;w.routeTo=null;
   if(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))revoke(w.actor);
 }
 private boolean freeHand(Worker w){
   var s=w.actor.getMainHandItem();if(s.isEmpty())return true;
   var inv=w.actor.inventory().stage();if(!inv.addItem(s.copy()).isEmpty())return false;
   w.actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);w.actor.inventory().commit(inv);return true;
 }
 private void advance(Worker w){
   var a=w.actor;var c=w.selected;long now=w.level.getGameTime();
   if(!ledger.current(a.getUUID()).filter(w.task::equals).isPresent()){revoke(a);return;}
   if(now-w.task.issued()>2400){finish(w,false,"TASK_TIMEOUT");return;}
   if(w.activeAidDependency!=null&&!aidDependencyLive(w,w.activeAidDependency)){finish(w,false,"AID_REQUEST_CHANGED");return;}
    if(w.aid!=null){advanceAid(w);return;}
    if(w.relay!=null){advanceRelay(w);return;}
   if(w.phase.equals("APPROACH")){
     if(move.active(a))return;
     if(!move.status(a).equals("ARRIVED")){
       String failure=move.status(a);
       if(w.routeFrom!=null&&w.routeTo!=null)w.group.travel.failed(w.routeFrom,w.routeTo,now);
       // Within this L3 task, try another actual stand for recoverable route failures.
       // Threat, execution errors and invalid/expired authority do not permit blind retry.
       if(c.pos()!=null&&live(w)&&Set.of("INSUFFICIENT_EVIDENCE","NOT_FOUND","BUDGET_EXHAUSTED","BLOCKED_RETRY_LIMIT","OUT_OF_RANGE","NO_PROGRESS").contains(failure)){
         if(tryVertical(w,c.pos())||approach(w,c.offer().kind()==WorkDirector.Kind.TILL?c.pos().below():c.pos()))return;
       }
       finish(w,false,"APPROACH_"+failure);return;
     }
     w.routeFrom=null;w.routeTo=null;w.phase="START";
   }
   if(w.phase.equals("SCOUT")){
     if(move.active(a))return;
     if(!move.status(a).equals("ARRIVED")){finish(w,false,move.status(a));return;}
     if(c.offer().target().startsWith("base-return:")){
       boolean progress=w.group.baseSite!=null&&a.blockPosition().distSqr(w.group.baseSite)<w.baseReturnDistance;
       finish(w,progress,progress?"BASE_APPROACH_OBSERVED":"BASE_APPROACH_NO_PROGRESS");return;
     }
     if(w.surveyEvidence==null){finish(w,false,"SURVEY_STATE_LOST");return;}
     w.surveyWaitAt=now;w.surveyArrivalSamples=w.surveyEvidence.samples();w.scanOrigin=null;w.phase="SURVEY_SAMPLE";return;
   }
   if(w.phase.equals("SURVEY_SAMPLE")){
     var evidence=w.surveyEvidence;
     if(evidence==null){finish(w,false,"SURVEY_STATE_LOST");return;}
     if(evidence.samples()-w.surveyArrivalSamples<2&&now-w.surveyWaitAt<60)return;
     int gain=evidence.relevant();
     report(w,"SURVEY_RESULT","focus="+evidence.focus()+" relevant="+gain+" new_facts="+evidence.total()+" samples="+evidence.samples()+" site="+c.pos().toShortString());
     if(gain==0)w.group.frontier.surveyed(c.pos(),now);
     finish(w,gain>0,gain>0?"SURVEY_GAIN":"SURVEY_NO_NEW_EVIDENCE");return;
   }
   if(w.phase.equals("EVADE")){
     if(move.active(a))return;finish(w,move.status(a).equals("ARRIVED"),move.status(a));return;
   }
   if(w.phase.equals("COMBAT_APPROACH")){
     if(move.active(a))return;
     if(c.enemy()==null||!c.enemy().isAlive()||!a.hasLineOfSight(c.enemy())){finish(w,false,"CONTACT_LOST");return;}
     if(a.isWithinMeleeAttackRange(c.enemy())&&combat.assign(a,c.enemy())){w.phase="COMBAT";return;}
     if(move.status(a).equals("ARRIVED")&&now-w.task.issued()<240&&move.assignApproach(a,c.enemy()))return;
     if(move.assignRetreat(a)){w.phase="EVADE";return;}finish(w,false,"COMBAT_APPROACH_FAILED");return;
   }
   if(w.phase.equals("COMBAT")){
     if(combat.busy(a))return;
     // Defeat/loss is not equivalent to kill attribution.
     String result=combat.status(a);report(w,"COMBAT_REPORT",combat.evidenceStatus(a)+" status="+result);
     finish(w,result.equals("TARGET_DEFEATED")||result.endsWith("_RETREAT_ARRIVED"),"COMBAT_"+result);return;
   }
   if(w.phase.equals("SUPPORT_ASCEND")||w.phase.equals("SUPPORT_DESCEND")){
     if(w.phase.equals("SUPPORT_ASCEND")&&w.harvestProcess!=null&&!processLive(w)){finish(w,false,"RESOURCE_PROCESS_AUTHORITY_LOST");return;}
     var support=w.support;if(support==null){finish(w,false,"SUPPORT_STATE_LOST");return;}
     support.tick();
     if(support.state()==TemporarySupportSession.State.FAILED){
       String failure=support.failure();
       if(w.phase.equals("SUPPORT_ASCEND")&&support.recoverDescent()){
         w.afterSupport=failure;w.phase="SUPPORT_DESCEND";
         report(w,"SUPPORT_RECOVERY_DESCENT","reason="+failure+" remaining="+support.remaining());return;
       }
       finish(w,false,failure);return;
     }
     if(w.phase.equals("SUPPORT_ASCEND")&&support.state()==TemporarySupportSession.State.READY){
       report(w,"SUPPORT_ASCENDED","target="+(w.activeResourcePos==null?c.pos():w.activeResourcePos).toShortString()+" height="+support.remaining());
       if(w.harvestProcess!=null&&w.batchRemoved>0){
         if(!startResourceMining(w,w.activeResourcePos)){finishResource(w,"NEXT_RESOURCE_UNREACHABLE");return;}
         return;
       }
       w.phase="START";
     }else if(w.phase.equals("SUPPORT_DESCEND")&&support.state()==TemporarySupportSession.State.DONE){
       report(w,"SUPPORT_RETURNED","base="+support.base().toShortString()+" remaining=0");
       w.supportDebris.addAll(support.debris());w.supportItem=support.materialKey();w.support=null;
       if(w.afterSupport!=null&&w.batchRemoved==0)completeResource(w,false,w.afterSupport);
       else {if(w.afterSupport!=null)report(w,"RESOURCE_BATCH_PARTIAL","removed="+w.batchRemoved+" final_reason="+w.afterSupport);collectResourceDrops(w);}
       return;
     }else return;
   }
   if(w.phase.equals("RESOURCE_APPROACH")){
     if(move.active(a))return;
     if(!processLive(w)){finishResource(w,"RESOURCE_PROCESS_REVOKED");return;}
     if(move.status(a).equals("ARRIVED")&&startResourceMining(w,w.activeResourcePos))return;
     if(w.batchMoves<2&&land(w,w.activeResourcePos)&&sight(w,w.activeResourcePos,false)){
       w.batchMoves++;
       if(tryVertical(w,w.activeResourcePos))return;
       if(approach(w,w.activeResourcePos))return;
     }
     finishResource(w,"NEXT_RESOURCE_APPROACH_FAILED");return;
   }
   if(w.phase.equals("MINING")){
     if(mine.active(a))return;
     String result=mine.status(a);
     if(!result.equals("BLOCK_REMOVED_LOOT_UNVERIFIED")){
       if(result.contains("UNCONFIRMED")||result.contains("UNKNOWN")||result.contains("UNVERIFIED")){finish(w,false,"RESOURCE_EFFECT_UNKNOWN "+result);return;}
       finishResource(w,result);return;
     }
     var removed=w.activeResourcePos==null?c.pos():w.activeResourcePos;
     w.batchRemoved++;
     if(w.harvestProcess!=null)w.harvestProcess.observedRemoval(resourceCell(removed));
     report(w,"BLOCK_OBSERVED","removed="+removed+" loot_unverified");
     if(Boolean.getBoolean("skylyn.research.snapshot")){
       var evidence=new LinkedHashMap<String,Object>();evidence.put("actor",a.getUUID().toString());
       evidence.put("group",w.group.id.toString());evidence.put("task",w.task.id().toString());
       evidence.put("server_tick",w.level.getServer().getTickCount());evidence.put("site",List.of(removed.getX(),removed.getY(),removed.getZ()));
       evidence.put("item",c.item());evidence.put("ordinal",w.batchRemoved);
       evidence.put("air",known(w,removed)&&w.level.getBlockState(removed).isAir());
       SkyLynMod.LOG.info("SKYLYN_RESOURCE_STEP "+new com.google.gson.Gson().toJson(evidence));
     }
     w.resources.remove(removed);w.group.resources.remove(removed);forget(w,WorldMemory.Kind.RESOURCE,removed);MiningAuthority.revoke(a.getUUID());
     var mission=w.group.commitments.current(a.getUUID()).orElse(null);
     if(mission!=null){
       var p=removed;w.resourceProcess.observedRemoval(mission.id(),c.item(),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),now);
       probeContinuation(w);
     }
     observeNewResourceDrops(w);
     if(continueResourceProcess(w,removed))return;
     finishResource(w,null);return;
   }
   if(w.phase.equals("SUPPORT_RECLAIM")){
     if(pickup.active(a))return;
     String receipt=pickup.status(a);report(w,"SUPPORT_RECLAIM_RESULT",receipt);
     if(receipt.contains("UNCONFIRMED")||receipt.contains("UNKNOWN"))finish(w,false,receipt);
     else finish(w,w.resourceOk,w.resourceOutcome+" support_reclaim="+receipt);
     return;
   }
   if(w.phase.equals("PICKUP")){
     if(pickup.active(a))return;
     String receipt=pickup.status(a);boolean ok=receipt.equals("COMPLETED")||receipt.startsWith("PARTIAL_CONFIRMED");
     if(c.offer().kind()==WorkDirector.Kind.ACQUIRE&&!receipt.contains("UNCONFIRMED")&&!receipt.contains("UNKNOWN"))completeResource(w,ok,receipt);
     else finish(w,ok,receipt);
     return;
   }
   if(w.phase.equals("SMELT")){
     if(smelt.active(a))return;
     finish(w,smelt.status(a).equals("COMPLETE"),smelt.status(a));return;
   }
   if(w.phase.equals("CRAFT")){
     if(production.active(a))return;
     finish(w,production.status(a).equals("COMPLETED"),production.status(a));return;
   }
   if(w.phase.equals("EAT")){
     if(!FoodExecution.valid(a,w.food)){a.clearPresentation(ActionPresentation.EAT);finish(w,false,"FOOD_STALE");return;}
     if(now<w.ready){a.present(ActionPresentation.EAT,w.food.expected(),null,Math.min(200,(int)(w.ready-now)+3),false);return;}
     String result=FoodExecution.finish(a,w.level,w.food);finish(w,result.equals("NUTRITION_OBSERVED"),result);return;
   }
   switch(c.offer().kind()){
     case DEFEND -> {if(combat.assign(a,c.enemy()))w.phase="COMBAT";else if(!a.isWithinMeleeAttackRange(c.enemy())&&move.assignApproach(a,c.enemy()))w.phase="COMBAT_APPROACH";else if(move.assignRetreat(a))w.phase="EVADE";else finish(w,false,"DEFENSE_UNAVAILABLE");}
     case EVADE -> {if(move.assignRetreat(a))w.phase="EVADE";else finish(w,false,"RETREAT_UNAVAILABLE");}
     case EAT -> {w.food=FoodExecution.choose(a,16).orElse(null);if(w.food==null)finish(w,false,"FOOD_STALE");else{w.ready=now+w.food.duration();w.phase="EAT";a.present(ActionPresentation.EAT,w.food.expected(),null,w.food.duration(),false);}}
     case SCOUT -> {
       if(c.offer().target().startsWith("base-return:"))w.baseReturnDistance=w.group.baseSite==null?0:a.blockPosition().distSqr(w.group.baseSite);
       else w.surveyEvidence=new SurveyEvidence(surveyFocus(w));
       report(w,"TRAVEL_PURPOSE","focus="+(w.surveyEvidence==null?"base-return":w.surveyEvidence.focus())+" target="+c.pos().toShortString());
       move.assign(a,c.pos());if(move.active(a))w.phase="SCOUT";else finish(w,false,"SCOUT_NO_ROUTE");
     }
     case PICKUP -> {pickup.assignScoped(a,c.item(),c.quantity(),e->land(w,e.blockPosition())&&e.getUUID().equals(c.drop()));w.phase="PICKUP";}
     case ACQUIRE_FOOD -> {
       if(c.drop()!=null){pickup.assignScoped(a,c.item(),1,e->land(w,e.blockPosition())&&e.getUUID().equals(c.drop()));w.phase="PICKUP";return;}
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FOOD_APPROACH_FAILED");return;}
       String result=harvestBerries(w,c.pos());finish(w,result.equals("RENEWAL_OBSERVED"),result);
     }
     case ACQUIRE -> {
       var seen=w.group.resources.get(c.pos());
       if(seen==null||!land(w,c.pos())||!resourceSurfaceSafe(w,c.pos())||!w.level.getBlockState(c.pos()).equals(seen.state())){finishResource(w,"RESOURCE_STALE");return;}
       if(!reach(w,c.pos(),false)){
         if(w.support!=null){finishResource(w,"SUPPORT_TARGET_UNREACHABLE");return;}
         if(w.approachTried.getOrDefault(c.pos(),Set.of()).size()>=2&&tryVertical(w,c.pos()))return;
         if(approach(w,c.pos()))w.phase="APPROACH";
         else if(!tryVertical(w,c.pos()))finish(w,false,"NO_RESOURCE_APPROACH");
         return;
       }
       if(!freeHand(w)||!MiningAuthority.grant(a,w.level,c.pos(),c.pos())||!mine.assign(a,c.pos(),miningPolicy(w))){finishResource(w,"MINING_DENIED");return;}
       w.activeResourcePos=c.pos();w.resourceExpected=seen.state();w.phase="MINING";
       if(w.activeAidDependency==null&&processLive(w)&&(seen.state().is(BlockTags.LOGS)||MiningResources.mineral(seen.state())!=null&&!c.item().contains("cobblestone"))){
         w.harvestProcess=new ResourceProcessAdvisor(resourceCell(c.pos()),c.item(),6);w.harvestProcess.attempt(resourceCell(c.pos()));
         report(w,"RESOURCE_PROCESS_BEGIN","target="+c.pos().toShortString()+" item="+c.item()+" limit=6");
       }
     }
     case PRODUCE -> {
       if(w.activeAidDependency!=null&&w.activeAidDependency.step().mode()==RecipeNeedAdvisor.Mode.CRAFT){
         var dep=w.activeAidDependency;
         if(c.pos()!=null&&(!land(w,c.pos())||!CraftBackend.station(a,w.level,c.pos()))){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"AID_STATION_APPROACH_FAILED");return;}
         var task=w.task;var mission=w.group.commitments.current(a.getUUID()).orElseThrow();
          String result=production.craftAdvised(a,c.pos(),dep.revision(),dep.step(),
            ()->live(w)&&w.task==task&&w.selected==c&&w.activeAidDependency==dep&&ledger.current(a.getUUID()).filter(task::equals).isPresent()
              &&w.group.commitments.current(a.getUUID()).filter(m->m.id().equals(mission.id())).isPresent()
              &&aidDependencyLive(w,dep)&&(c.pos()==null||land(w,c.pos())&&w.group.board.site("table").filter(c.pos()::equals).isPresent()),
            used->aidCanConsume(w,used));
         if(result.equals("COMMITTED"))a.present(ActionPresentation.CRAFT,a.inventory().presentationStack(c.item()),c.pos(),14,true);
         finish(w,result.equals("COMMITTED"),result.equals("COMMITTED")?"AID_CRAFT_OBSERVED":result);return;
       }
       if(c.offer().target().startsWith("heat:")||c.offer().target().startsWith("aid-heat:")||collectHeat(c)){
         if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FURNACE_APPROACH_FAILED");return;}
         if(!furnaceAuthorized(w,c.pos())){finish(w,false,"FURNACE_AUTHORITY_LOST");return;}
         if(collectHeat(c)){
           var h=w.group.heat;if(h==null||!h.pos().equals(c.pos())||!h.work().actor().equals(a.getUUID())||!h.work().due(now)){finish(w,false,"HEAT_STALE");return;}
           String result=NativeHeat.inspectCollect(a,c.pos(),h.facility(),h.work(),now);
           if(result.equals("HEAT_COLLECTED")){a.present(ActionPresentation.SMELT,a.inventory().presentationStack(c.item()),c.pos(),14,true);w.group.planDirty=true;report(w,"HEAT_COLLECTED","batch="+h.work().id()+" item="+c.item()+" qty="+c.quantity());finish(w,true,result);w.group.heat=null;}
           else if(result.contains("UNKNOWN")||result.equals("HEAT_FACILITY_CHANGED")){h.work().abandon();w.group.heat=null;report(w,"HEAT_ABANDONED","batch="+h.work().id()+" reason="+result);finish(w,false,result);}
           else if(result.equals("HEAT_NOT_READY"))finish(w,false,"HEAT_WAITING_NATIVE");
           else finish(w,false,result);
           return;
         }
         if(w.group.heat!=null||smelt.reserved(a,c.pos())){finish(w,false,"HEAT_RESERVED");return;}
         var dep=w.activeAidDependency;
         var parts=dep!=null&&dep.step().mode()==RecipeNeedAdvisor.Mode.SMELT?new String[]{dep.step().reference(),dep.step().consumed().get(0),dep.step().consumed().get(1)}:c.offer().target().substring(5).split("[|]",-1);
         var spec=parts.length==3?NativeHeat.verify(w.level,parts[0],parts[1],parts[2],c.item(),c.quantity()).orElse(null):null;
         var f=FurnaceBackend.access(a,c.pos());if(spec==null||f==null){finish(w,false,"HEAT_RULE_CHANGED");return;}
         var parent=w.group.commitments.current(a.getUUID()).orElse(null);
         if(dep!=null){
           var catalog=production.adviceView(w.level);
           if(catalog==null||!catalog.revision().equals(dep.revision())){finish(w,false,"AID_RULE_CHANGED");return;}
           var consumed=new HashMap<String,Integer>();consumed.merge(spec.input(),spec.quantity(),Integer::sum);consumed.merge(spec.fuel(),1,Integer::sum);
           if(!aidDependencyLive(w,dep)||!aidCanConsume(w,consumed)){finish(w,false,"AID_INPUT_RESERVED");return;}
         }
         String result=NativeHeat.load(a,c.pos(),f,spec);
         if(!result.equals("HEAT_LOADED")){finish(w,false,result);return;}
         w.group.heat=new Heating(c.pos().immutable(),f,new HeatWork(a.getUUID(),parent==null?null:parent.id(),spec,now));
         w.group.aidHeatRequest=dep==null?null:dep.request();
         a.present(ActionPresentation.SMELT,new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(spec.input()))),c.pos(),14,true);
         report(w,"HEAT_LOADED","batch="+w.group.heat.work().id()+" recipe="+spec.recipe()+" input="+spec.input()+" qty="+spec.quantity()+" fuel="+spec.fuel()+" native_wait=true");
         finish(w,true,"HEAT_LOADED_PENDING_OUTPUT");
         if(dep!=null)closeMission(w,SettlementCommitments.State.PAUSED,"native heat pending; no aid delivery credit");
         return;
       }
       if(c.pos()!=null&&(!land(w,c.pos())||!CraftBackend.station(a,w.level,c.pos()))){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"STATION_APPROACH_FAILED");return;}
       if(c.offer().target().startsWith("rule:")){
         var advice=w.activeCraft;var task=w.task;var mid=w.activeCraftMission;
         if(advice==null||mid==null&&!w.activeCraftEmergency||advice.first().isEmpty()){finish(w,false,"CRAFT_PLAN_STALE");return;}
         var step=advice.first().orElseThrow();
         if(step.mode()!=RecipeNeedAdvisor.Mode.CRAFT||!step.item().equals(c.item())){finish(w,false,"CRAFT_PLAN_STALE");return;}
         String result=production.craftAdvised(a,c.pos(),advice.revision(),step,
           ()->live(w)&&w.task==task&&w.selected==c&&w.activeCraft==advice&&ledger.current(a.getUUID()).filter(task::equals).isPresent()
             &&(w.activeCraftEmergency?w.actor.hunger<16&&urgentFood(w,c):w.group.commitments.current(a.getUUID()).filter(m->m.id().equals(mid)&&currentObjective(w,m.goal())).isPresent())
             &&(c.pos()==null||land(w,c.pos())&&w.group.board.site("table").filter(c.pos()::equals).isPresent()),
           used->used.entrySet().stream().allMatch(e->count(CraftBackend.plainStock(a.inventory().stage()),e.getKey())>=e.getValue()));
         if(result.equals("COMMITTED"))a.present(ActionPresentation.CRAFT,a.inventory().presentationStack(c.item()),c.pos(),14,true);
         finish(w,result.equals("COMMITTED"),result.equals("COMMITTED")?"NATIVE_CRAFT_OBSERVED":result);return;
       }
       if(production.assign(a,c.pos(),c.item(),c.quantity()))w.phase="CRAFT";else finish(w,false,"CRAFT_DENIED");
     }
     case SEED_GATHER -> {
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"SEED_APPROACH_FAILED");return;}
       String result=collectSeed(w,c.pos());finish(w,result.startsWith("SEED_OBSERVED")||result.startsWith("SEED_SOURCE_EXHAUSTED"),result);
     }
     case TILL -> {
       if(!reach(w,c.pos().below(),false)){if(approach(w,c.pos().below()))w.phase="APPROACH";else finish(w,false,"SOIL_APPROACH_FAILED");return;}
       String result=till(w,c.pos());finish(w,result.equals("SOIL_TILLED"),result);
     }
     case PLANT -> {
       if(!reach(w,c.pos(),true)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"PLOT_APPROACH_FAILED");return;}
       String result=plant(w,c.pos());finish(w,result.equals("CROP_PLANTED"),result);
     }
     case HARVEST -> {
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"HARVEST_APPROACH_FAILED");return;}
       String result=harvest(w,c.pos());finish(w,result.equals("RENEWAL_OBSERVED")||result.equals("HARVEST_OBSERVED_NEEDS_SEED"),result);
     }
     case FACILITY,LIGHT,ROAD -> {
       if(!reach(w,c.pos(),c.offer().kind()!=WorkDirector.Kind.ROAD)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"PLACEMENT_APPROACH_FAILED");return;}
       String result=build(w,c);finish(w,result.equals("PLACED"),result);
     }
     case INSPECT -> {
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"INSPECT_APPROACH_FAILED");return;}
       var wh=w.warehouses.get(c.offer().target());
       if(wh==null||playerUsing(w,wh)||!warehouseLive(w,wh)||StorageExecution.visible(a,w.level,wh.pos()).orElse(null)!=wh.identity()){finish(w,false,"WAREHOUSE_STALE");return;}
       var actual=observeWarehouse(w,wh,StorageExecution.snapshot(wh.identity()),now);
       report(w,"WAREHOUSE_OBSERVED","store="+wh.store()+" role="+wh.category()+" stock="+actual);finish(w,true,"WAREHOUSE_INSPECTED");
     }
     case HAUL -> {
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"WAREHOUSE_APPROACH_FAILED");return;}
       String result=transfer(w,c);finish(w,result.equals("TRANSFER_OBSERVED"),result);
     }
   }
 }
 /** L4 native block state and inventory change; source debit first, no retry on ambiguous effect. */
 private String build(Worker w,Candidate c){
   var p=c.pos();var l=w.level;boolean road=c.offer().kind()==WorkDirector.Kind.ROAD;
   if(!live(w)||!land(w,p)||!reach(w,p,!road)||c.offer().kind()==WorkDirector.Kind.FACILITY&&!inBase(w,p))return "PLACEMENT_DENIED";
   if(road){var old=l.getBlockState(p);if(!(old.is(Blocks.DIRT)||old.is(Blocks.GRASS_BLOCK))||!stand(w,p.above()))return "ROAD_STALE";}
   else if(!placeable(w,p))return "PLACEMENT_STALE";
   var block=road?Blocks.COBBLESTONE:c.item().equals("minecraft:torch")?Blocks.TORCH:c.item().equals("minecraft:chest")?Blocks.CHEST:c.item().equals("minecraft:furnace")?Blocks.FURNACE:Blocks.CRAFTING_TABLE;
   if(!road&&baseAccess(w,p))return "BASE_ACCESS_RESERVED";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY&&(w.buildRole==null||!Double.isFinite(facilityScore(w,p,w.buildRole))))return "BASE_LAYOUT_CHANGED";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     if(mission==null||mission.goal().purpose()!=Purpose.FACILITY||!Objects.equals(mission.goal().subject(),w.buildRole)||!currentObjective(w,mission.goal()))return "FACILITY_DEMAND_CHANGED";
   }
   if(block==Blocks.CHEST&&!chestClear(w,p))return "CHEST_SPACING";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY&&(w.buildRole==null||!w.group.board.reserve(w.buildRole,w.actor.getUUID(),l.getGameTime(),l.getGameTime()+300)))return "FACILITY_ALREADY_AVAILABLE";
   var state=block.defaultBlockState();if(!state.canSurvive(l,p))return "SUPPORT_INVALID";
   var staged=w.actor.inventory().stage();boolean found=false;ItemStack shown=ItemStack.EMPTY;
   for(int i=0;i<staged.getContainerSize();i++){var s=staged.getItem(i);if(!s.isEmpty()&&s.getComponentsPatch().isEmpty()&&item(s).equals(c.item())){shown=s.copyWithCount(1);s.shrink(1);found=true;break;}}
   if(!found)return "INPUT_MISSING";
   w.actor.inventory().commit(staged);
   if(!l.setBlock(p,state,Block.UPDATE_ALL)||!l.getBlockState(p).is(block))return "PLACEMENT_UNCONFIRMED_INPUT_CONSUMED";
   w.actor.present(ActionPresentation.PLACE,shown,p,12,true);
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){if(!w.group.board.confirm(w.buildRole,w.actor.getUUID(),p.immutable(),l.getGameTime()))return "FACILITY_REGISTRATION_UNCONFIRMED";remember(w,WorldMemory.Kind.FACILITY,p,w.buildRole);w.group.planDirty=true;report(w,"FACILITY_SHARED","group="+w.group.id+" role="+w.buildRole+" site="+p.toShortString());}
   if(block==Blocks.CRAFTING_TABLE)w.station=p.immutable();
   if(block==Blocks.FURNACE){w.furnace=p.immutable();w.group.furnaceToken=UUID.randomUUID();markFacility(w,p,"furnace",w.group.furnaceToken);}
   if(block==Blocks.CHEST&&!(l.getBlockEntity(p) instanceof ChestBlockEntity))return "FACILITY_REGISTRATION_UNCONFIRMED";
   if(block==Blocks.CHEST&&l.getBlockEntity(p) instanceof ChestBlockEntity chest){
     String role=c.offer().target().split(":",2)[0];String category=WarehouseNetwork.category(role);var shared=new Warehouse(UUID.randomUUID(),p.immutable(),chest,role,category,new HashMap<>());markFacility(w,p,role,shared.store());w.group.warehouses.put(role,shared);w.warehouses.put(role,shared);observeWarehouse(w,shared,StorageExecution.snapshot(chest),l.getGameTime());
   }
   return "PLACED";
 }
 private String harvestBerries(Worker w,BlockPos p){
   var l=w.level;var a=w.actor;
   if(!live(w)||!land(w,p)||!reach(w,p,false))return "FOOD_DENIED";
   var old=l.getBlockState(p);
   if(!old.is(Blocks.SWEET_BERRY_BUSH)||old.getValue(SweetBerryBushBlock.AGE)<2)return "FOOD_STALE";
   var before=a.inventory().stage();var staged=a.inventory().stage();
   var drops=Block.getDrops(old,l,p,null,a,ItemStack.EMPTY);int berries=0;
   for(var drop:drops){
     if(drop.isEmpty())continue;
     if(!drop.is(Items.SWEET_BERRIES)||!drop.getComponentsPatch().isEmpty())return "UNSUPPORTED_BERRY_LOOT";
     berries+=drop.getCount();if(!staged.addItem(drop.copy()).isEmpty())return "FOOD_INVENTORY_FULL";
   }
   if(berries<1)return "NO_NATIVE_BERRY_LOOT";
   var young=old.setValue(SweetBerryBushBlock.AGE,1);
   if(!young.canSurvive(l,p)||!land(w,p)||!l.getBlockState(p).equals(old)||!StorageExecution.same(before,a.inventory().stage()))return "FOOD_STALE";
   if(!l.setBlock(p,young,Block.UPDATE_ALL)||!l.getBlockState(p).equals(young))return "HARVEST_UNCONFIRMED";
   a.inventory().commit(staged);w.resources.remove(p);w.group.resources.remove(p);
   if(StorageExecution.same(staged,a.inventory().stage()))a.present(ActionPresentation.HARVEST,a.inventory().presentationStack("minecraft:sweet_berries"),p,12,true);
   return StorageExecution.same(staged,a.inventory().stage())?"RENEWAL_OBSERVED":"HARVEST_UNCONFIRMED";
 }
 /** Existing visible water is an L4 fact, never an implicit authorization to redirect a stream. */
 private static boolean waterNear(Worker w,BlockPos crop){
   var soil=crop.below();for(var q:w.group.water.keySet()){
     if(Math.abs(q.getX()-soil.getX())<=4&&Math.abs(q.getZ()-soil.getZ())<=4&&q.getY()>=soil.getY()&&q.getY()<=soil.getY()+1&&known(w,q)&&w.level.getBlockState(q).is(Blocks.WATER))return true;
   }return false;
 }
 private static boolean soilSuitable(Worker w,BlockPos crop){return soilSuitable(w,crop,true);}
 private static boolean soilSuitable(Worker w,BlockPos crop,boolean requireReach){
   var soil=crop.below();var l=w.level;
   if(!land(w,crop)||!land(w,soil)||!known(w,crop.above())||!l.getBlockState(crop).isAir()||!l.getBlockState(crop.above()).isAir()||(requireReach?!reach(w,soil,false):!sight(w,soil,false)))return false;
   var state=l.getBlockState(soil);
   if(!(state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT))||!waterNear(w,crop)||Math.max(l.getBrightness(LightLayer.SKY,crop),l.getBrightness(LightLayer.BLOCK,crop))<9)return false;
   if(baseAccess(w,crop)||w.group.traffic.getOrDefault(crop,0)>0||w.group.farm.owns(crop)||!l.getEntities(w.actor,new AABB(crop)).isEmpty()||w.actor.getBoundingBox().intersects(new AABB(crop)))return false;
   if(w.group.board.snapshot().values().stream().anyMatch(p->p.distSqr(crop)<=4))return false;
   int faces=0;for(var d:Direction.Plane.HORIZONTAL)if(walkStand(w,crop.relative(d))&&!farmNear(w,crop.relative(d),0))faces++;
   return faces>0;
 }
 private void farmOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var l=w.level;var a=w.actor;long now=l.getGameTime();
   boolean seed=count(stock,"minecraft:wheat_seeds")>0;
   for(var plot:w.group.farm.snapshot()){
     var p=plot.cell();if(HumanProtection.protectedNear(l,p)||HumanProtection.protectedNear(l,p.below())){
       w.group.farm.invalidate(p);forget(w,WorldMemory.Kind.FARM,p);w.group.planDirty=true;report(w,"PLOT_INVALID","site="+p.toShortString()+" reason=protected");continue;
     }
     if(!known(w,p)||!known(w,p.below())||p.distSqr(a.blockPosition())>100)continue;
     var state=l.getBlockState(p);boolean visible=sight(w,p,state.isAir());
     if(!visible)continue;
     if(!l.getBlockState(p.below()).is(Blocks.FARMLAND)||!state.isAir()&&!state.is(Blocks.WHEAT)){
       w.group.farm.invalidate(p);forget(w,WorldMemory.Kind.FARM,p);w.group.planDirty=true;report(w,"PLOT_INVALID","site="+p.toShortString()+" reason=changed");continue;
     }
     var stage=state.isAir()?FarmLedger.Stage.TILLED:state.getBlock() instanceof CropBlock crop&&crop.isMaxAge(state)?FarmLedger.Stage.MATURE:FarmLedger.Stage.PLANTED;
     if(!w.group.farm.observe(p,stage,now)||!w.group.farm.owns(p)){w.group.planDirty=true;continue;}
     if(stage!=plot.stage())w.group.planDirty=true;
     if(stage==FarmLedger.Stage.TILLED&&seed&&waterNear(w,p))offer(out,w,WorkDirector.Kind.PLANT,p.toShortString(),p,"minecraft:wheat_seeds",1,100,Math.sqrt(a.blockPosition().distSqr(p))/6,null,null,true);
     if(stage==FarmLedger.Stage.MATURE)offer(out,w,WorkDirector.Kind.HARVEST,p.toShortString(),p,"minecraft:wheat",1,104,Math.sqrt(a.blockPosition().distSqr(p))/6,null,null,true);
   }
   if(w.group.farm.planted()>=w.group.desiredPlots||w.group.farm.snapshot().size()>=w.group.desiredPlots)return;
   if(!seed||hoeSlot(w)<0||w.group.water.isEmpty()){
     if(now-w.lastFarmDiagnostic>=200){w.lastFarmDiagnostic=now;report(w,"FARM_BLOCKED","seed="+seed+" hoe="+(hoeSlot(w)>=0)+" water_evidence="+w.group.water.size());}
     return;
   }
   var soils=new ArrayList<FoodSecurityAdvisor.Soil>();var cells=new HashMap<String,BlockPos>();
   var origin=a.blockPosition();int examined=0;
   // Nearby verified soil; bounded scan, no remote construction.
   var offsets=SOIL_OFFSETS;
   for(int i=0;i<Math.min(32,offsets.size());i++){
     var offset=offsets.get(Math.floorMod(w.soilCursor++,offsets.size()));var p=origin.offset(offset);if(!soilSuitable(w,p,false))continue;
     int near=0;for(var d:Direction.Plane.HORIZONTAL)if(w.group.farm.owns(p.relative(d)))near++;
     var key=p.toShortString();cells.put(key,p);soils.add(new FoodSecurityAdvisor.Soil(key,true,true,true,true,false,false,false,near,Math.sqrt(p.distSqr(origin))));
   }
   if(soils.isEmpty()&&now-w.lastFarmDiagnostic>=200){
     w.lastFarmDiagnostic=now;report(w,"FARM_BLOCKED","seed=true hoe=true water_evidence="+w.group.water.size()+" soil_candidates=0");
   }
   for(var soil:FoodSecurityAdvisor.rank(soils).stream().limit(4).toList()){
     var p=cells.get(soil.id());offer(out,w,WorkDirector.Kind.TILL,soil.id(),p,"minecraft:wooden_hoe",1,90,soil.distance()/6,null,null,true);
   }
 }
 private String collectSeed(Worker w,BlockPos p){
   var l=w.level;var a=w.actor;if(!live(w)||!land(w,p)||!reach(w,p,false))return "SEED_DENIED";
   var old=l.getBlockState(p);if(!old.is(Blocks.SHORT_GRASS))return "SEED_STALE";
   var initial=a.inventory().stage();var staged=a.inventory().stage();int qty=0;
   // Sample native loot once. If it yields nothing, the observed grass removal still consumes the source.
   for(var drop:Block.getDrops(old,l,p,null,a,ItemStack.EMPTY)){
     if(drop.isEmpty())continue;if(!drop.is(Items.WHEAT_SEEDS)||!drop.getComponentsPatch().isEmpty())return "UNSUPPORTED_SEED_LOOT";
     qty+=drop.getCount();if(!staged.addItem(drop.copy()).isEmpty())return "SEED_INVENTORY_FULL";
   }
   if(!land(w,p)||!l.getBlockState(p).equals(old)||!StorageExecution.same(initial,a.inventory().stage()))return "SEED_STALE";
   if(!l.destroyBlock(p,false,a)||!l.getBlockState(p).isAir())return "SEED_HARVEST_UNCONFIRMED";
   a.inventory().commit(staged);if(!StorageExecution.same(staged,a.inventory().stage()))return "SEED_HARVEST_UNCONFIRMED";
   w.resources.remove(p);w.group.resources.remove(p);w.group.seeds.remove(p);a.present(ActionPresentation.HARVEST,qty>0?new ItemStack(Items.WHEAT_SEEDS):ItemStack.EMPTY,p,12,true);
   report(w,"SEED_YIELD","site="+p.toShortString()+" quantity="+qty+" group_held_before="+w.group.heldSeeds+" shared_before="+w.group.sharedSeeds);
   w.group.planDirty=true;
   return qty>0?"SEED_OBSERVED quantity="+qty:"SEED_SOURCE_EXHAUSTED quantity=0";
 }
 private String till(Worker w,BlockPos p){
   var a=w.actor;var l=w.level;if(!live(w)||w.group.farm.snapshot().size()>=w.group.desiredPlots||!soilSuitable(w,p)||count(CraftBackend.plainStock(a.inventory().stage()),"minecraft:wheat_seeds")==0)return "SOIL_STALE";
   int slot=hoeSlot(w);if(slot<0)return "HOE_MISSING";var tool=a.inventory().toolAt(slot);var expected=tool.copy();int damage=tool.getDamageValue()+1;
   if(damage>=tool.getMaxDamage())expected.shrink(1);else expected.setDamageValue(damage);
   var soil=p.below();var state=Blocks.FARMLAND.defaultBlockState();if(!state.canSurvive(l,soil)||!a.inventory().sameTool(slot,tool))return "SOIL_STALE";
   a.inventory().wearTool(slot,tool);
   if(!ItemStack.matches(expected,a.inventory().toolAt(slot))||!l.setBlock(soil,state,Block.UPDATE_ALL)||!l.getBlockState(soil).is(Blocks.FARMLAND))return "TILL_UNCONFIRMED";
   if(!w.group.farm.prepare(p.immutable(),l.getGameTime(),true))return "PLOT_REGISTRATION_UNCONFIRMED";
   remember(w,WorldMemory.Kind.FARM,p,"TILLED");
   w.group.planDirty=true;a.present(ActionPresentation.PLACE,tool,p.below(),12,true);report(w,"PLOT_TILLED","site="+p.toShortString());return "SOIL_TILLED";
 }
 private String plant(Worker w,BlockPos p){
   var a=w.actor;var l=w.level;
   if(!live(w)||!land(w,p)||!land(w,p.below())||!reach(w,p,true)||!waterNear(w,p)||!l.getBlockState(p.below()).is(Blocks.FARMLAND)||!l.getBlockState(p).isAir()||Math.max(l.getBrightness(LightLayer.SKY,p),l.getBrightness(LightLayer.BLOCK,p))<9||w.group.farm.get(p).filter(x->x.stage()==FarmLedger.Stage.TILLED).isEmpty())return "PLOT_STALE";
   var before=a.inventory().stage();var inv=a.inventory().stage();boolean found=false;
   for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);if(st.is(Items.WHEAT_SEEDS)&&st.getComponentsPatch().isEmpty()){st.shrink(1);found=true;break;}}
   var crop=Blocks.WHEAT.defaultBlockState();if(!found||!crop.canSurvive(l,p)||!StorageExecution.same(before,a.inventory().stage())||!land(w,p))return "PLANT_DENIED";
   a.inventory().commit(inv);if(!StorageExecution.same(inv,a.inventory().stage())||!l.setBlock(p,crop,Block.UPDATE_ALL)||!l.getBlockState(p).equals(crop))return "PLANT_UNCONFIRMED";
   if(!w.group.farm.plant(p,l.getGameTime(),true))return "PLOT_REGISTRATION_UNCONFIRMED";
   remember(w,WorldMemory.Kind.FARM,p,"PLANTED");
   w.group.planDirty=true;a.present(ActionPresentation.PLACE,new ItemStack(Items.WHEAT_SEEDS),p,12,true);report(w,"PLOT_PLANTED","site="+p.toShortString());return "CROP_PLANTED";
 }
 private String harvest(Worker w,BlockPos p){
   var a=w.actor;var l=w.level;long now=l.getGameTime();
   if(!live(w)||!land(w,p)||!land(w,p.below())||!reach(w,p,false)||!l.getBlockState(p).is(Blocks.WHEAT)||w.group.farm.get(p).filter(x->x.stage()==FarmLedger.Stage.MATURE).isEmpty())return "HARVEST_STALE";
   var old=l.getBlockState(p);if(!(old.getBlock() instanceof CropBlock crop)||!crop.isMaxAge(old)||!l.getBlockState(p.below()).is(Blocks.FARMLAND)||!CropSource.visibleMature(a,l,p))return "HARVEST_STALE";
   var before=a.inventory().stage();var inv=a.inventory().stage();
   // Validate minimal capacity before sampling; ordinary wheat and seeds only.
   var trial=a.inventory().stage();if(!trial.addItem(new ItemStack(Items.WHEAT)).isEmpty()||!trial.addItem(new ItemStack(Items.WHEAT_SEEDS,4)).isEmpty())return "HARVEST_INVENTORY_FULL";
   var drops=Block.getDrops(old,l,p,null,a,ItemStack.EMPTY);
   boolean reserved=false;int wheat=0;
   for(var drop:drops){
     if(drop.isEmpty())continue;if(!drop.getComponentsPatch().isEmpty()||!drop.is(Items.WHEAT)&&!drop.is(Items.WHEAT_SEEDS))return "UNSUPPORTED_CROP_LOOT";
     var copy=drop.copy();if(copy.is(Items.WHEAT))wheat+=copy.getCount();
     if(!reserved&&copy.is(Items.WHEAT_SEEDS)){copy.shrink(1);reserved=true;}
     if(!copy.isEmpty()&&!inv.addItem(copy).isEmpty())return "HARVEST_INVENTORY_FULL";
   }
   if(!reserved)for(int i=0;i<inv.getContainerSize();i++){
     var st=inv.getItem(i);if(st.is(Items.WHEAT_SEEDS)&&st.getComponentsPatch().isEmpty()){st.shrink(1);reserved=true;break;}
   }
   // No retry for a zero-yield sample. If no actual seed is available, keep owned tilled soil for a later authorized planting.
   var young=reserved?Blocks.WHEAT.defaultBlockState():Blocks.AIR.defaultBlockState();
   if(!young.canSurvive(l,p)||!land(w,p)||!l.getBlockState(p).equals(old)||!StorageExecution.same(before,a.inventory().stage()))return "HARVEST_STALE";
   if(!l.setBlock(p,young,Block.UPDATE_ALL)||!l.getBlockState(p).equals(young))return "HARVEST_UNCONFIRMED";
   a.inventory().commit(inv);if(!StorageExecution.same(inv,a.inventory().stage()))return "HARVEST_UNCONFIRMED";
   boolean registered=reserved?w.group.farm.renew(p,now,true):w.group.farm.harvestBare(p,now,true);
   if(!registered)return "PLOT_RENEWAL_UNCONFIRMED";
   remember(w,WorldMemory.Kind.FARM,p,reserved?"PLANTED":"TILLED");
   w.group.planDirty=true;a.present(ActionPresentation.HARVEST,a.inventory().presentationStack("minecraft:wheat"),p,14,true);
   report(w,reserved?"PLOT_RENEWED":"PLOT_NEEDS_SEED","site="+p.toShortString()+" wheat="+wheat+" harvests="+w.group.farm.get(p).orElseThrow().harvests());
   return reserved?"RENEWAL_OBSERVED":"HARVEST_OBSERVED_NEEDS_SEED";
 }
  /** Sponsor-only, explicit in-world request. Holding a sample never transfers it to us. */
  String requestAid(SkyLynMod.Actor actor,net.minecraft.server.level.ServerPlayer player,ItemStack sample){
    var w=workers.get(actor.getUUID());
    if(w==null||!live(w)||!Objects.equals(w.group.sponsor,player.getUUID())||player.level()!=w.level
      ||player.isSpectator()||player.isCreative()||!player.isAlive()||actor.distanceToSqr(player)>16||!actor.hasLineOfSight(player))return "Aid unavailable: only the summoning survival player can request from this group.";
    long now=w.level.getGameTime();var g=w.group;
    if(now-g.lastAidInteraction<10)return "SkyLyn: interaction already received.";
    g.lastAidInteraction=now;
    if(g.aidRequest!=null&&g.aidRequest.open(now)){
      g.aidRequest.cancel(player.getUUID());g.planDirty=true;report(w,"PLAYER_AID_CANCELLED","request="+g.aidRequest.id()+" player="+player.getUUID());
      return "SkyLyn: request cancelled. Any undelivered cargo remains with the group.";
    }
    String role=sample.isEmpty()?"food":aidCategory(w,sample);
    if(role==null)return "SkyLyn: unsupported sample. Use empty hand for food or an ordinary supported item.";
    var goal=new Goal(Purpose.PLAYER_AID,role,1,84,true,1);
    if(!g.profile.permits(goal))return "SkyLyn: this request is outside the group's delegated scope.";
    g.aidRequest=new PlayerAidRequest(player.getUUID(),role,sample.isEmpty()?null:item(sample),sample.isEmpty()?4:1,now+(g.profile==DelegationProfile.LOGISTICS?2400:12000));
    g.planDirty=true;
    report(w,"PLAYER_AID_REQUESTED","request="+g.aidRequest.id()+" player="+player.getUUID()+" role="+role+" item="+(sample.isEmpty()?"any_food":item(sample))+" qty="+g.aidRequest.requested());
    return "SkyLyn: request recorded ("+g.aidRequest.requested()+" "+(sample.isEmpty()?"food items":item(sample))+"). Surplus first; production if delegated and feasible. Stay nearby. Sneak-right-click again to cancel.";
  }
  private static String aidCategory(Worker w,ItemStack st){
    if(st.isEmpty()||!st.getComponentsPatch().isEmpty()||!BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace().equals("minecraft"))return null;
    if(st.is(net.minecraft.tags.ItemTags.PICKAXES)||st.is(net.minecraft.tags.ItemTags.SWORDS)||st.getItem() instanceof net.minecraft.world.item.HoeItem)return "equipment";
    return category(w,st);
  }
  private static int aidKeep(Worker w,ItemStack st,net.minecraft.world.SimpleContainer inv){
    return "equipment".equals(aidCategory(w,st))?1:reserve(w,st,inv);
  }
  private static boolean isAid(Candidate c){return c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("aid:");}
  private net.minecraft.server.level.ServerPlayer aidPlayer(Worker w,PlayerAidRequest request){
    if(!Objects.equals(w.group.sponsor,request.player()))return null;
    var entity=w.level.getEntity(request.player());
    if(!(entity instanceof net.minecraft.server.level.ServerPlayer p)||!p.isAlive()||p.isSpectator()||p.isCreative()||!known(w,p.blockPosition()))return null;
    return p;
  }
  private int aidShared(Worker w,Warehouse wh,ItemStack st,int available,int remaining){
    String role=aidCategory(w,st);if(!wh.category().equals(role)||!w.group.aidFloor.containsKey(role))return 0;
    return PlayerAidAdvisor.shared(available,w.group.aidFloor.get(role),role.equals("food")?nutrition(w,item(st)):1,remaining);
  }
  private void aidOffers(Worker w,List<Candidate> out){
    var req=w.group.aidRequest;long now=w.level.getGameTime();
    if(req==null||!req.open(now)||req.busy(now)||!w.group.profile.permits(PlayerAidAdvisor.goal(req)))return;
    var player=aidPlayer(w,req);if(player==null)return;
    var inv=w.actor.inventory().stage();var stock=CraftBackend.plainStock(inv);var seen=new HashSet<String>();
    for(int i=0;i<inv.getContainerSize();i++){
      var st=inv.getItem(i);String role=aidCategory(w,st);String key=item(st);
      if(role==null||!req.matches(key,role)||!seen.add(key))continue;
      int qty=PlayerAidAdvisor.personal(stock.getOrDefault(key,0),aidKeep(w,st,inv),req.remaining());
      if(qty>0)offer(out,w,WorkDirector.Kind.HAUL,"aid:"+role+":"+req.id()+":held:"+key,null,key,qty,108,Math.sqrt(w.actor.distanceToSqr(player))/8,null,null,false);
    }
    for(var wh:w.warehouses.values()){
      if(!wh.category().equals(req.category())||!warehouseLive(w,wh)||playerUsing(w,wh)||w.group.relayLocks.locked(wh.store(),now)||!w.group.stock.fresh(wh.store(),now,STOCK_AGE))continue;
      for(String key:wh.observed().keySet()){
        var id=net.minecraft.resources.ResourceLocation.tryParse(key);if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
        var st=new ItemStack(BuiltInRegistries.ITEM.get(id));String role=aidCategory(w,st);
        if(role==null||!req.matches(key,role))continue;
        // Do not borrow from shared stores unless this carrier already retains its own reserve.
        if(stock.getOrDefault(key,0)<aidKeep(w,st,inv))continue;
        int qty=aidShared(w,wh,st,w.group.stock.available(wh.store(),key,now,STOCK_AGE),req.remaining());
        if(qty<=0||!w.actor.inventory().stage().addItem(st.copyWithCount(qty)).isEmpty())continue;
        double effort=(Math.sqrt(w.actor.blockPosition().distSqr(wh.pos()))+Math.sqrt(wh.pos().distSqr(player.blockPosition())))/8;
        offer(out,w,WorkDirector.Kind.HAUL,"aid:"+role+":"+req.id()+":"+wh.store()+":"+key,wh.pos(),key,qty,92,effort,null,null,true);
      }
    }
  }
  private boolean startAid(Worker w,Candidate c,SettlementCommitments.Mission m,long now){
    var req=w.group.aidRequest;var parts=c.offer().target().split(":",5);
    if(req==null||m==null||!PlayerAidAdvisor.matches(m.goal(),req)||!w.group.profile.permits(m.goal())
      ||!req.id().toString().equals(parts[2])||aidPlayer(w,req)==null)return false;
    var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return false;
    var st=new ItemStack(BuiltInRegistries.ITEM.get(id));var role=aidCategory(w,st);
    if(role==null||!req.matches(c.item(),role))return false;
    var inv=w.actor.inventory().stage();int baseline=count(CraftBackend.plainStock(inv),c.item());
    Warehouse source=parts[3].equals("held")?null:byStore(w,UUID.fromString(parts[3]));
    if(source==null&&!parts[3].equals("held"))return false;
    if(source==null&&PlayerAidAdvisor.personal(baseline,aidKeep(w,st,inv),req.remaining())<c.quantity())return false;
    if(source!=null&&(!warehouseLive(w,source)||playerUsing(w,source)||w.group.relayLocks.locked(source.store(),now)
      ||baseline<aidKeep(w,st,inv)||aidShared(w,source,st,w.group.stock.available(source.store(),c.item(),now,STOCK_AGE),req.remaining())<c.quantity()))return false;
    var claim=req.reserve(w.actor.getUUID(),c.item(),role,c.quantity(),now).orElse(null);if(claim==null)return false;
    if(source!=null){
      w.stockClaim=w.group.stock.reserve(source.store(),c.item(),w.actor.getUUID(),m.id(),c.quantity(),now,now+1200,STOCK_AGE).orElse(null);
      if(w.stockClaim==null){req.release(claim);return false;}
    }
    w.aid=new PlayerAid(req,claim,m.id(),source,baseline,source==null);w.group.planDirty=true;
    report(w,"PLAYER_AID_ASSIGNED","request="+req.id()+" attempt="+claim.id()+" player="+req.player()+" item="+c.item()+" qty="+claim.quantity()+" source="+(source==null?"held":source.store()));
    return true;
  }
  private boolean aidLive(Worker w){
    var a=w.aid;long now=w.level.getGameTime();
    return a!=null&&live(w)&&w.group.aidRequest==a.request()&&a.request().valid(a.claim(),now)&&aidPlayer(w,a.request())!=null
      &&w.group.commitments.current(w.actor.getUUID()).filter(m->m.id().equals(a.mission())&&PlayerAidAdvisor.matches(m.goal(),a.request())&&w.group.profile.permits(m.goal())).isPresent()
      &&(a.picked()||a.source()!=null&&warehouseLive(w,a.source())&&!playerUsing(w,a.source())&&!w.group.relayLocks.locked(a.source().store(),now));
  }
  private void cancelAid(Worker w,String reason){
    var a=w.aid;if(a==null)return;
    if(reason.contains("UNCONFIRMED")||reason.startsWith("EXCEPTION_")){
      a.request().uncertain();
      if(a.source()!=null){w.group.stock.invalidate(a.source().store());w.group.emptySlots.remove(a.source().store());w.group.saturatedStores.remove(a.source().store());}
    }else a.request().release(a.claim());
    w.group.stock.release(w.stockClaim);w.stockClaim=null;w.aid=null;w.group.planDirty=true;
    if(!reason.equals("AID_DELIVERED"))report(w,"PLAYER_AID_STOPPED","request="+a.request().id()+" attempt="+a.claim().id()+" state="+a.request().state()+" reason="+reason+" synthetic_recovery=false");
  }
  private static net.minecraft.world.SimpleContainer playerStage(net.minecraft.server.level.ServerPlayer player){
    var inv=new net.minecraft.world.SimpleContainer(36);
    for(int i=0;i<36;i++)inv.setItem(i,player.getInventory().getItem(i).copy());
    return inv;
  }
  private static boolean stageMove(net.minecraft.world.SimpleContainer src,net.minecraft.world.SimpleContainer dst,String key,int qty){
    int left=qty;
    for(int i=0;i<src.getContainerSize()&&left>0;i++){
      var st=src.getItem(i);if(st.isEmpty()||!item(st).equals(key)||!st.getComponentsPatch().isEmpty())continue;
      int n=Math.min(left,st.getCount());if(!dst.addItem(st.copyWithCount(n)).isEmpty())return false;
      st.shrink(n);left-=n;
    }
    return left==0;
  }
  private void advanceAid(Worker w){
    if(!aidLive(w)){finish(w,false,"AID_AUTHORITY_LOST");return;}
    var a=w.aid;var p=aidPlayer(w,a.request());long now=w.level.getGameTime();String key=a.claim().item();int qty=a.claim().quantity();
    if(move.active(w.actor))return;
    if(w.phase.equals("AID_APPROACH")&&!move.status(w.actor).equals("ARRIVED")){finish(w,false,"AID_ROUTE_FAILED");return;}
    var target=a.picked()?p.blockPosition():a.source().pos();
    boolean close=a.picked()?w.actor.distanceToSqr(p)<=9&&w.actor.hasLineOfSight(p):reach(w,target,false);
    if(!close){
      if(approach(w,target)){w.phase="AID_APPROACH";return;}
      finish(w,false,"AID_NO_ROUTE");return;
    }
    w.phase="AID_TRANSFER";w.routeFrom=null;w.routeTo=null;
    var invBefore=w.actor.inventory().stage();var inv=w.actor.inventory().stage();
    int personal=count(CraftBackend.plainStock(invBefore),key);
    var id=net.minecraft.resources.ResourceLocation.tryParse(key);
    if(id==null||!BuiltInRegistries.ITEM.containsKey(id)){finish(w,false,"AID_ITEM_STALE");return;}
    var st=new ItemStack(BuiltInRegistries.ITEM.get(id));int keep=aidKeep(w,st,invBefore);
    if(!a.picked()){
      var wh=a.source();
      if(personal!=a.baseline()||personal<keep||StorageExecution.visible(w.actor,w.level,wh.pos()).orElse(null)!=wh.identity()){
        finish(w,false,"AID_SOURCE_STALE");return;
      }
      var chestBefore=StorageExecution.snapshot(wh.identity());var chest=StorageExecution.snapshot(wh.identity());
      int stored=count(CraftBackend.plainStock(chestBefore),key);observeWarehouse(w,wh,chestBefore,now);planGroup(w);
      var claim=w.stockClaim;
      if(claim==null||!w.group.stock.admission(claim,stored,now)
        ||aidShared(w,wh,st,Math.max(0,stored-w.group.stock.reserved(wh.store(),key,now)+claim.quantity()),qty)<qty
        ||!stageMove(chest,inv,key,qty)){finish(w,false,"AID_STOCK_OR_CAPACITY");return;}
      if(!aidLive(w)||StorageExecution.visible(w.actor,w.level,wh.pos()).orElse(null)!=wh.identity()||!StorageExecution.same(chestBefore,StorageExecution.snapshot(wh.identity()))||!StorageExecution.same(invBefore,w.actor.inventory().stage())){
        finish(w,false,"AID_SOURCE_STALE");return;
      }
      StorageExecution.write(wh.identity(),chest);
      if(!StorageExecution.same(chest,StorageExecution.snapshot(wh.identity()))){finish(w,false,"AID_EFFECT_UNCONFIRMED");return;}
      w.actor.inventory().commit(inv);
      if(!StorageExecution.same(inv,w.actor.inventory().stage())||!w.group.stock.confirm(claim,stored,count(CraftBackend.plainStock(StorageExecution.snapshot(wh.identity())),key),count(CraftBackend.plainStock(w.actor.inventory().stage()),key)-personal,now)){
        finish(w,false,"AID_EFFECT_UNCONFIRMED");return;
      }
      w.stockClaim=null;observeWarehouse(w,wh,chest,now);w.aid=a.collected();w.phase="AID_TRANSIT";w.group.planDirty=true;
      report(w,"STOCK_DELTA","role="+wh.category()+" store="+wh.store()+" item="+key+" delta="+(-qty)+" request="+a.request().id());
      report(w,"PLAYER_AID_PICKED","request="+a.request().id()+" attempt="+a.claim().id()+" player="+p.getUUID()+" item="+key+" qty="+qty);
      w.actor.present(ActionPresentation.TRANSFER,st,wh.pos(),14,true);return;
    }
    // Direct, consented deposit into the 36 ordinary player inventory slots; never take player items.
    if(p.containerMenu!=p.inventoryMenu||personal!=a.baseline()+(a.source()==null?0:qty)||personal-qty<keep){
      finish(w,false,"AID_RECIPIENT_OR_RESERVE_CHANGED");return;
    }
    var playerBefore=playerStage(p);var playerAfter=playerStage(p);
    int receivedBefore=count(CraftBackend.plainStock(playerBefore),key);
    if(!stageMove(inv,playerAfter,key,qty)){finish(w,false,"AID_PLAYER_CAPACITY");return;}
    if(!aidLive(w)||w.actor.distanceToSqr(p)>9||!w.actor.hasLineOfSight(p)||p.containerMenu!=p.inventoryMenu
      ||!StorageExecution.same(playerBefore,playerStage(p))||!StorageExecution.same(invBefore,w.actor.inventory().stage())){
      finish(w,false,"AID_RECIPIENT_STALE");return;
    }
    w.actor.inventory().commit(inv);
    if(!StorageExecution.same(inv,w.actor.inventory().stage())){finish(w,false,"AID_EFFECT_UNCONFIRMED");return;}
    for(int i=0;i<36;i++)if(!ItemStack.matches(playerBefore.getItem(i),playerAfter.getItem(i)))p.getInventory().setItem(i,playerAfter.getItem(i).copy());
    p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
    if(!StorageExecution.same(playerAfter,playerStage(p))||!a.request().confirm(a.claim(),p.getUUID(),personal-count(CraftBackend.plainStock(w.actor.inventory().stage()),key),count(CraftBackend.plainStock(playerStage(p)),key)-receivedBefore,now)){
      finish(w,false,"AID_EFFECT_UNCONFIRMED");return;
    }
    w.transferred=qty;w.group.planDirty=true;
    report(w,"PLAYER_AID_DELIVERED","request="+a.request().id()+" attempt="+a.claim().id()+" player="+p.getUUID()+" item="+key+" qty="+qty+" remaining="+a.request().remaining());
    p.displayClientMessage(net.minecraft.network.chat.Component.literal("SkyLyn delivered "+qty+" "+key+"; remaining "+a.request().remaining()),false);
    w.actor.present(ActionPresentation.TRANSFER,st,p.blockPosition(),14,true);finish(w,true,"AID_DELIVERED");
  }
  private static boolean isRelay(Candidate c){return c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("relay:");}
  private Warehouse byStore(Worker w,UUID id){
    return w.warehouses.values().stream().filter(x->x.store().equals(id)).findFirst().orElse(null);
  }
  private void relayOffers(Worker w,List<Candidate> out){
    long now=w.level.getGameTime();
    if(w.group.relayLocks.current(now).isPresent())return;
    for(var p:w.group.relayAdvice){
      var from=byStore(w,p.source());var to=byStore(w,p.destination());
      if(from==null||to==null||!warehouseLive(w,from)||!warehouseLive(w,to)||playerUsing(w,from)||playerUsing(w,to)
        ||!ledger.free(claim(w,from.pos()))||!ledger.free(claim(w,to.pos())))continue;
      var id=net.minecraft.resources.ResourceLocation.tryParse(p.item());
      if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
      var stack=new ItemStack(BuiltInRegistries.ITEM.get(id));
      if(!p.category().equals(category(w,stack)))continue;
      int qty=Math.min(p.quantity(),stack.getMaxStackSize());
      if(qty<=0||!w.actor.inventory().stage().addItem(stack.copyWithCount(qty)).isEmpty())continue;
      String name="relay:"+p.category()+":"+p.source()+":"+p.destination()+":"+p.item();
      double effort=(Math.sqrt(w.actor.blockPosition().distSqr(from.pos()))+Math.sqrt(from.pos().distSqr(to.pos())))/8;
      offer(out,w,WorkDirector.Kind.HAUL,name,from.pos(),p.item(),qty,82,effort,null,null,true);
    }
  }
  private boolean startRelay(Worker w,Candidate c,SettlementCommitments.Mission m,long now){
    if(m==null||m.goal().purpose()!=Purpose.REBALANCE||!w.group.profile.permits(m.goal()))return false;
    var parts=c.offer().target().split(":",5);
    var from=byStore(w,UUID.fromString(parts[2]));var to=byStore(w,UUID.fromString(parts[3]));
    if(from==null||to==null||!m.goal().subject().equals(from.category())||!from.category().equals(to.category())
      ||!warehouseLive(w,from)||!warehouseLive(w,to)||playerUsing(w,from)||playerUsing(w,to)
      ||!ledger.free(claim(w,to.pos()))||!w.group.stock.fresh(to.store(),now,STOCK_AGE)
      ||w.group.emptySlots.getOrDefault(to.store(),0)<2||w.group.emptySlots.getOrDefault(from.store(),0)>0
      ||!w.group.stock.fresh(from.store(),now,STOCK_AGE)
      ||w.group.stock.available(from.store(),c.item(),now,STOCK_AGE)-w.group.stock.available(to.store(),c.item(),now,STOCK_AGE)<2*c.quantity())return false;
    var lease=w.group.relayLocks.reserve(w.actor.getUUID(),from.store(),to.store(),now,now+1200).orElse(null);
    if(lease==null)return false;
    var stock=w.group.stock.reserve(from.store(),c.item(),w.actor.getUUID(),m.id(),c.quantity(),now,now+1200,STOCK_AGE).orElse(null);
    if(stock==null){w.group.relayLocks.release(lease);return false;}
    int baseline=count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item());
    w.stockClaim=stock;
    w.relay=new Relay(from,to,new HaulTicket(w.actor.getUUID(),from.store(),to.store(),c.item(),c.quantity(),now+1200),lease,m.id(),baseline);
    report(w,"RELAY_RESERVED","haul="+w.relay.ticket().id()+" source="+from.store()+" destination="+to.store()+" item="+c.item()+" qty="+c.quantity());
    w.group.planDirty=true;return true;
  }
  private boolean relayLive(Worker w){
    var r=w.relay;long now=w.level.getGameTime();
    return r!=null&&live(w)&&w.group.relayLocks.valid(r.lease(),now)
      &&w.group.commitments.current(w.actor.getUUID()).filter(m->m.id().equals(r.mission())&&w.group.profile.permits(m.goal())).isPresent()
      &&warehouseLive(w,r.from())&&warehouseLive(w,r.to())&&!playerUsing(w,r.from())&&!playerUsing(w,r.to());
  }
  private void cancelRelay(Worker w,String reason){
    var r=w.relay;if(r==null)return;
    if(reason.contains("UNCONFIRMED")||reason.startsWith("EXCEPTION_")){
      r.ticket().uncertain();
      for(var wh:List.of(r.from(),r.to())){w.group.stock.invalidate(wh.store());w.group.emptySlots.remove(wh.store());w.group.saturatedStores.remove(wh.store());}
    }else r.ticket().cancel();w.group.relayLocks.release(r.lease());w.group.stock.release(w.stockClaim);w.stockClaim=null;
    w.relay=null;w.group.planDirty=true;
    if(r.ticket().state()!=HaulTicket.State.DELIVERED)report(w,"RELAY_STOPPED","haul="+r.ticket().id()+" state="+r.ticket().state()+" last_confirmed_cargo="+r.ticket().cargo()+" delivered="+r.ticket().delivered()+" reason="+reason+" synthetic_recovery=false");
  }
  /** Only a confirmed full native transfer advances a leg; never manufacture or retry unknown effects. */
  private void advanceRelay(Worker w){
    if(!relayLive(w)){finish(w,false,"RELAY_AUTHORITY_LOST");return;}
    var r=w.relay;var ticket=r.ticket();long now=w.level.getGameTime();
    boolean taking=ticket.state()==HaulTicket.State.RESERVED;
    if(!taking&&ticket.state()!=HaulTicket.State.IN_TRANSIT){finish(w,false,"RELAY_STATE_INVALID");return;}
    var wh=taking?r.from():r.to();
    if(move.active(w.actor))return;
    if(w.phase.equals("RELAY_APPROACH")&&!move.status(w.actor).equals("ARRIVED")){
      if(w.routeFrom!=null&&w.routeTo!=null)w.group.travel.failed(w.routeFrom,w.routeTo,now);
      finish(w,false,"RELAY_ROUTE_FAILED");return;
    }
    if(!reach(w,wh.pos(),false)){
      if(approach(w,wh.pos())){w.phase="RELAY_APPROACH";return;}
      finish(w,false,"RELAY_NO_ROUTE");return;
    }
    w.phase="RELAY_TRANSFER";w.routeFrom=null;w.routeTo=null;
    if(StorageExecution.visible(w.actor,w.level,wh.pos()).orElse(null)!=wh.identity()){finish(w,false,"RELAY_WAREHOUSE_STALE");return;}
    var before=w.actor.inventory().stage();var chestBefore=StorageExecution.snapshot(wh.identity());
    var local=w.actor.inventory().stage();var chest=StorageExecution.snapshot(wh.identity());
    int personal=count(CraftBackend.plainStock(before),ticket.item());
    int stored=count(CraftBackend.plainStock(chestBefore),ticket.item());
    int qty=taking?ticket.quantity():ticket.cargo();
    if(personal!=r.baseline()+(taking?0:qty)){finish(w,false,"RELAY_CARGO_CHANGED");return;}
    observeWarehouse(w,wh,chestBefore,now);
    if(taking&&(w.stockClaim==null||!w.group.stock.admission(w.stockClaim,stored,now)
      ||!w.group.stock.fresh(r.to().store(),now,STOCK_AGE)
      ||stored-r.to().observed().getOrDefault(ticket.item(),0)<2*qty)){finish(w,false,"RELAY_SOURCE_STALE");return;}
    var src=taking?chest:local;var dst=taking?local:chest;
    int left=qty;ItemStack shown=ItemStack.EMPTY;
    for(int i=0;i<src.getContainerSize()&&left>0;i++){
      var stack=src.getItem(i);if(stack.isEmpty()||!item(stack).equals(ticket.item())||!stack.getComponentsPatch().isEmpty())continue;
      int n=Math.min(left,stack.getCount());if(shown.isEmpty())shown=stack.copyWithCount(1);
      if(!dst.addItem(stack.copyWithCount(n)).isEmpty()){finish(w,false,"RELAY_CAPACITY_CHANGED");return;}
      stack.shrink(n);left-=n;
    }
    if(left!=0){finish(w,false,"RELAY_STOCK_CHANGED");return;}
    if(!relayLive(w)||StorageExecution.visible(w.actor,w.level,wh.pos()).orElse(null)!=wh.identity()
      ||!StorageExecution.same(before,w.actor.inventory().stage())||!StorageExecution.same(chestBefore,StorageExecution.snapshot(wh.identity()))){
      finish(w,false,"RELAY_STALE");return;
    }
    if(taking){
      StorageExecution.write(wh.identity(),chest);
      if(!StorageExecution.same(chest,StorageExecution.snapshot(wh.identity()))){finish(w,false,"RELAY_EFFECT_UNCONFIRMED");return;}
      w.actor.inventory().commit(local);
    }else{
      w.actor.inventory().commit(local);
      if(!StorageExecution.same(local,w.actor.inventory().stage())){finish(w,false,"RELAY_EFFECT_UNCONFIRMED");return;}
      StorageExecution.write(wh.identity(),chest);
    }
    if(!StorageExecution.same(chest,StorageExecution.snapshot(wh.identity()))||!StorageExecution.same(local,w.actor.inventory().stage())){
      finish(w,false,"RELAY_EFFECT_UNCONFIRMED");return;
    }
    int afterPersonal=count(CraftBackend.plainStock(w.actor.inventory().stage()),ticket.item());
    int afterStored=count(CraftBackend.plainStock(StorageExecution.snapshot(wh.identity())),ticket.item());
    if(taking){
      if(!w.group.stock.confirm(w.stockClaim,stored,afterStored,afterPersonal-personal,now)
        ||!ticket.pickup(now,true,stored-afterStored,afterPersonal-personal)){finish(w,false,"RELAY_EFFECT_UNCONFIRMED");return;}
      w.stockClaim=null;
    }else if(!ticket.deliver(now,true,personal-afterPersonal,afterStored-stored)||ticket.state()!=HaulTicket.State.DELIVERED){
      finish(w,false,"RELAY_EFFECT_UNCONFIRMED");return;
    }
    observeWarehouse(w,wh,chest,now);w.group.planDirty=true;
    report(w,"STOCK_DELTA","role="+wh.category()+" store="+wh.store()+" item="+ticket.item()+" delta="+(taking?-qty:qty)+" haul="+ticket.id());
    w.actor.present(ActionPresentation.TRANSFER,shown,wh.pos(),14,true);
    report(w,taking?"RELAY_PICKED":"RELAY_DELIVERED","haul="+ticket.id()+" source="+r.from().store()+" destination="+r.to().store()+" item="+ticket.item()+" qty="+qty);
    if(taking){w.phase="RELAY_TRANSIT";return;}
    w.transferred=qty;finish(w,true,"RELAY_DELIVERED");
  }
  /** Only native, reachable chest observations update stock and capacity evidence. */
  private Map<String,Integer> observeWarehouse(Worker w,Warehouse wh,net.minecraft.world.SimpleContainer snapshot,long now){
    var actual=CraftBackend.plainStock(snapshot);
    boolean saturated=true;int empty=0;
    for(int i=0;i<snapshot.getContainerSize();i++){var stack=snapshot.getItem(i);if(stack.isEmpty()){empty++;saturated=false;}else if(stack.getCount()<stack.getMaxStackSize())saturated=false;}
    var room=new HashMap<String,Integer>();
    for(int i=0;i<snapshot.getContainerSize();i++){
      var stack=snapshot.getItem(i);
      if(!stack.isEmpty()&&stack.getComponentsPatch().isEmpty())room.merge(item(stack),Math.max(0,stack.getMaxStackSize()-stack.getCount()),Integer::sum);
    }
    var capacity=new WarehouseCapacityAdvisor.Capacity(empty,snapshot.getContainerSize(),room);
    if(!capacity.equals(w.group.capacities.put(wh.store(),capacity))){
      w.group.planDirty=true;report(w,"WAREHOUSE_CAPACITY","role="+wh.role()+" store="+wh.store()+" slots="+capacity.slots()+" empty="+capacity.empty()+" merge_types="+capacity.mergeRoom().size());
    }
    Integer priorEmpty=w.group.emptySlots.put(wh.store(),empty);if(!Objects.equals(priorEmpty,empty))w.group.planDirty=true;
    boolean changed=saturated?w.group.saturatedStores.add(wh.store()):w.group.saturatedStores.remove(wh.store());
    if(changed||!w.group.stock.fresh(wh.store(),now,STOCK_AGE)||!actual.equals(wh.observed()))w.group.planDirty=true;
    wh.observed().clear();wh.observed().putAll(actual);w.group.stock.observe(wh.store(),actual,now);
    return actual;
  }
  private String transfer(Worker w,Candidate c){
   boolean take=c.offer().target().startsWith("take:");String type=c.offer().target().split(":",take?3:2)[take?1:0];var dest=w.warehouses.get(type);
   if(dest==null||w.group.relayLocks.locked(dest.store(),w.level.getGameTime())||playerUsing(w,dest)||!dest.pos().equals(c.pos())||!warehouseLive(w,dest)||StorageExecution.visible(w.actor,w.level,c.pos()).orElse(null)!=dest.identity())return "WAREHOUSE_STALE";
   var before=w.actor.inventory().stage();var local=w.actor.inventory().stage();var chestBefore=StorageExecution.snapshot(dest.identity());var chest=StorageExecution.snapshot(dest.identity());
   int total=CraftBackend.plainStock(local).getOrDefault(c.item(),0);int sourceBefore=CraftBackend.plainStock(chestBefore).getOrDefault(c.item(),0);long now=w.level.getGameTime();
   if(take){
     observeWarehouse(w,dest,chestBefore,now);
     var ticket=w.stockClaim;var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     if(ticket==null||!ticket.store().equals(dest.store())||!ticket.item().equals(c.item())||!ticket.actor().equals(w.actor.getUUID())||ticket.mission()!=null&&(m==null||!ticket.mission().equals(m.id()))||!w.group.stock.admission(ticket,sourceBefore,now))return "STOCK_RESERVATION_STALE";
     if(w.activeAidDependency!=null){
       planGroup(w);
       int unreserved=Math.max(0,sourceBefore-w.group.stock.reserved(dest.store(),c.item(),now)+ticket.quantity());
       int safe=PlayerAidAdvisor.shared(unreserved,w.group.aidFloor.getOrDefault(dest.category(),Integer.MAX_VALUE),dest.category().equals("food")?nutrition(w,c.item()):1,ticket.quantity());
       if(!aidDependencyLive(w,w.activeAidDependency)||safe<ticket.quantity())return "AID_SHARED_RESERVE_CHANGED";
     }
   }
   var src=take?chest:local;var dst=take?local:chest;
   for(int i=0;i<src.getContainerSize();i++){
     var s=src.getItem(i);if(s.isEmpty()||!item(s).equals(c.item())||!s.getComponentsPatch().isEmpty())continue;
     if(!take&&!Objects.equals(category(w,s),dest.category()))return "WAREHOUSE_CATEGORY_CHANGED";
     int demand=reserve(w,s,local);int n=Math.min(s.getCount(),take?Math.min(w.stockClaim.quantity(),Math.min(c.quantity(),Math.max(w.withdrawAllowance,Math.max(0,demand==Integer.MAX_VALUE?0:demand-total)))):excess(total,demand,c.quantity()));if(n==0)return "NO_SURPLUS";
     var shown=s.copyWithCount(1);var remainder=dst.addItem(s.copyWithCount(n));int moved=n-remainder.getCount();if(moved<=0){observeWarehouse(w,dest,chestBefore,now);return "WAREHOUSE_FULL";}
     s.shrink(moved);
     if(!warehouseLive(w,dest)||!StorageExecution.same(before,w.actor.inventory().stage())||!StorageExecution.same(chestBefore,StorageExecution.snapshot(dest.identity())))return "STALE_TRANSFER";
     if(take){
       StorageExecution.write(dest.identity(),chest);if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity())))return "TRANSFER_UNCONFIRMED";w.actor.inventory().commit(local);
     }else{
       w.actor.inventory().commit(local);if(!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";StorageExecution.write(dest.identity(),chest);
     }
     if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity()))||!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";
     var confirmedStock=CraftBackend.plainStock(chest);var actualLocal=CraftBackend.plainStock(w.actor.inventory().stage());
     if(take&&!w.group.stock.confirm(w.stockClaim,sourceBefore,confirmedStock.getOrDefault(c.item(),0),actualLocal.getOrDefault(c.item(),0)-total,now))return "RESERVATION_EFFECT_UNCONFIRMED";
     observeWarehouse(w,dest,chest,now);w.transferred=moved;w.group.planDirty=true;report(w,"STOCK_DELTA","role="+dest.category()+" store="+dest.store()+" item="+c.item()+" delta="+(take?-moved:moved));w.actor.present(ActionPresentation.TRANSFER,shown,c.pos(),14,true);return "TRANSFER_OBSERVED";
   }observeWarehouse(w,dest,chest,now);return "NO_STOCK";
 }
 boolean heatReserved(ServerLevel l,BlockPos p){return workers.values().stream().anyMatch(w->w.level==l&&w.group.heat!=null&&w.group.heat.pos().equals(p));}
 boolean infrastructureAt(ServerLevel l,BlockPos p){
   for(var w:workers.values())if(w.level==l&&(p.equals(w.station)||p.equals(w.furnace)||w.warehouses.values().stream().anyMatch(c->p.equals(c.pos()))||w.group.farm.owns(p)||w.group.farm.owns(p.above())))return true;return false;
 }
}
