package skylyn.minecraft.host;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Chicken;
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
 private record AidAdviceKey(UUID request,String revision,Map<String,Integer> stock,Map<String,Integer> floors,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots,AdviceRuntime.Scope scope){}
 private record AidDependency(UUID request,String revision,RecipeNeedAdvisor.Step step){}
 private record AdviceKey(String revision,Map<String,Integer> stock,boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots,AdviceRuntime.Scope scope){}
 private record Heating(BlockPos pos,FurnaceBlockEntity facility,HeatWork work,HeatSiteRetry.Site<BlockPos> site){}
 private record Warehouse(UUID store,BlockPos pos,ChestBlockEntity identity,String role,String category,Map<String,Integer> observed){}
 private static final long STOCK_AGE=600;
  private record PlayerAid(PlayerAidRequest request,PlayerAidRequest.Claim claim,UUID mission,Warehouse source,int baseline,boolean picked){
    PlayerAid collected(){return new PlayerAid(request,claim,mission,source,baseline,true);}
  }
  private record Relay(Warehouse from,Warehouse to,HaulTicket ticket,RelayReservations.Lease lease,UUID mission,int baseline){}
 static final class Group {
   final UUID id;final ServerLevel level;final DelegationProfile profile;final UUID sponsor;final SharedFacilityBoard<BlockPos> board=new SharedFacilityBoard<>();final ExpeditionHints expeditionHints=new ExpeditionHints();MineSitePlan mineSite;final Set<String> mineEntrances=new LinkedHashSet<>();final Set<VoxelTerrain.Cell> excavatedMineCells=new HashSet<>(),mineSupports=new HashSet<>();long mineProgressAt,mineServiceRetryAt;int workRadius=HORIZONTAL;final FacilitySitePlan<BlockPos> facilityPlan=new FacilitySitePlan<>();final FacilitySiteRecovery<BlockPos> facilitySiteRecovery=new FacilitySiteRecovery<>();final ProductionDistricts districts=new ProductionDistricts();
   final Map<String,Warehouse> warehouses=new HashMap<>();
   Heating heat;UUID aidHeatRequest;UUID furnaceToken;boolean recoveryEnabled,archiveRestored;final Set<UUID> recoveryDeferred=new HashSet<>();String toolRevision="";List<String> pickOutputs=List.of();
   final Set<BlockPos> uncertainHeatSites=new HashSet<>();
   final HeatSiteRetry<BlockPos> heatRetry=new HeatSiteRetry<>();
   FacilityCommitment facilityTasks; final FacilityPreparations preparations=new FacilityPreparations(); Map<String,BottleneckAdvisor.Bottleneck> bottlenecks=Map.of();long bottleneckAt=-100,bottleneckRevision=-1,preparedAt=-100,preparedRevision=-1;boolean preparationsDirty=true; final SettlementCommitments commitments=new SettlementCommitments();final MaterialDemandBoard materialDemands=new MaterialDemandBoard();EngineeringProject accessProject,shelterProject,lightProject;WorkshopShelter.Plan shelterPlan;boolean standaloneShelter;long lightPlanAt=-100,lightProgressAt;int roadRounds;final Set<VoxelTerrain.Cell> roadHistory=new HashSet<>();final TerrainDistress distress=new TerrainDistress();long accessPlanAt=-100;long shelterPlanAt=-100,shelterProgressAt,shelterStallReportAt=-4800;boolean accessTerminalReported;long accessAuditAt=-100;
   final ForestryWorkJournal forestryProjects=new ForestryWorkJournal();
   final ObservedWorldMap observedMap=new ObservedWorldMap(16384);final ForestMemory forest=new ForestMemory();long livestockSeen=-1;final Map<UUID,AnimalSighting> livestock=new LinkedHashMap<>();
   final WarehouseLedger stock=new WarehouseLedger();final OrganizationKnowledge knowledge=new OrganizationKnowledge();final EngineeringAssets engineering=new EngineeringAssets();final WorkExperience experience=new WorkExperience();final ActionEconomics.ProjectCosts engineeringCosts=new ActionEconomics.ProjectCosts();long assetAuditAt=-100,assetCaptureAt=-100;int assetAuditCursor;final RelayReservations relayLocks=new RelayReservations(2);final Map<UUID,Integer> emptySlots=new HashMap<>();final Map<UUID,WarehouseCapacityAdvisor.Capacity> capacities=new HashMap<>();List<RelayAdvisor.Proposal> relayAdvice=List.of();PlayerAidRequest aidRequest;UUID aidExpiryReported;long lastAidInteraction=-100;Map<String,Integer> aidFloor=Map.of();final FarmLedger<BlockPos> farm=new FarmLedger<>();
   UUID farmContinuationActor;long farmContinuationUntil=-1;
   final ContextJournal context=new ContextJournal();final FrontierMemory<BlockPos> frontier=new FrontierMemory<>(2048);final TravelMemory<BlockPos> travel=new TravelMemory<>(4096,12);List<ContextJournal.Opportunity> opportunities=List.of();final Set<String> reviewed=new HashSet<>();
   final Map<BlockPos,Long> water=new LinkedHashMap<>(),seeds=new LinkedHashMap<>();
   BlockPos anchor,memoryAnchor,baseSite;boolean cx0,cx4,cx5;SettlementSpaceAdvisor.Layout layout;EngineeringTemplates.BasePlan baseTemplate;Set<VoxelTerrain.Cell> layoutStands=Set.of();long layoutAt=-100,facilityPlanAt=-100,baseSearchAt=-1;int layoutProbe,templateProbe;WorldMemory.Key memoryKey;String foodRevision="";List<String> foodOutputs=List.of();Map<String,Integer> foodEffects=Map.of();RecipeNeedAdvisor.Index foodIndex;
   final Map<UUID,Long> playerAccess=new HashMap<>();final Set<UUID> saturatedStores=new HashSet<>();int desiredPlots,foodNeed,materialNeed,mineralNeed,memberCount,heldSeeds,sharedSeeds;
   List<Goal> goals=List.of(); Map<UUID,StrategicContinuity.Retention> retainedMissions=Map.of();
   Map<String,StrategicStockAdvisor.Assessment> strategicStock=Map.of();
   final StrategicContinuity.RelayPolicy relayPolicy=new StrategicContinuity.RelayPolicy(2,8);boolean bucketReady;BlockPos irrigationBasin;OpportunityWindow<BlockPos> irrigationWindow;final Map<BlockPos,Long> irrigationRetry=new HashMap<>();final Set<BlockPos> irrigationSites=new HashSet<>();long portfolioRevision;long planned=-100,lastWorkload=-100;boolean planDirty=true,explorationPressure;final SurveyRetryMemory surveyRetry=new SurveyRetryMemory();long commissioningAt=-100,baseSelectionAt=-100;int commissioningProbe;int surveyLimit=1,toolGap,toolInbound;Map<String,Integer> inbound=Map.of(),confirmedShared=Map.of(),committedInbound=Map.of();CollectiveWorkAdvisor.Coverage coverage;
   final Map<UUID,Long> seenDrops=new LinkedHashMap<>(),dropRetry=new LinkedHashMap<>();
   final LinkedHashMap<String,Long> surveyFacts=new LinkedHashMap<>();
   long lastFarmProbeSample=-1200;
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   Group(ServerLevel l){this(l,DelegationProfile.FULL);}
   Group(ServerLevel l,DelegationProfile profile){this(l,profile,null);}
   Group(ServerLevel l,DelegationProfile profile,UUID sponsor){this(l,profile,sponsor,UUID.randomUUID());}
   Group(ServerLevel l,DelegationProfile profile,UUID sponsor,UUID id){level=l;this.profile=Objects.requireNonNull(profile);this.sponsor=sponsor;this.id=Objects.requireNonNull(id);}
 }
 private record AnimalSighting(String species,boolean juvenile,long observedAt){}
 private record Seen(BlockPos pos,BlockState state,String output,long at,UUID observer,UUID generation){}
 private static final class Worker {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos home;long expires;final Group group;
   // Per-registration identities: a new grant must never revive an earlier placement proposal.
   final UUID interactionGeneration=UUID.randomUUID(),interactionEpoch=UUID.randomUUID();
   long lastAssetAt=-100,lastAssetReport=-100,lastMinePlanning=-100,lastMineBlockedReport=-100;
   UUID techHeatBatch;List<Map<String,Object>> techHeatSlots=List.of();
   final Set<BlockPos> techObserved=new HashSet<>();
   UUID sharedDiscoveryObserver;long sharedDiscoveryAt;WorkExperience.Key experienceKey;
   FacilityIntent facilityIntent;MissionIntent intent;int tableHeld;
   final Map<String,Long> cooldown=new HashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<String,Warehouse> warehouses=new HashMap<>();
   final LinkedHashMap<BlockPos,Long> observedFarmSoils=new LinkedHashMap<>();
   int visualFrame;long visionRays,visionRejected,visionSamples,heardSounds,lastHearingLook=-1,lastAttentionTurn=-100,lastPerceptionReport=-100,lastVisualAt=-100;
   List<DirectionalPerception.ObjectHint> visualObjects=List.of();
   DirectionalPerception.Hearing heard;
   BlockPos last,station,furnace,routeFrom,routeTo,movementDestination;int siteCursor,scoutCursor,surveyRecoveryCursor,memoryCursor,soilCursor,shoreCursor,mapProbeCursor;long nextSurveyRecovery;long sample,lastStarve,lastHeartbeat,lastHeal,lastThreatCheck=-100,nextDecision,lastBlocked=-100;Mob cachedThreat;String buildRole;String mineOfferGate;String mineOfferDenialDetail="";String surveyOfferGate;WorkDirector.Ledger.Task task;Candidate selected;
   Map<String,Object> researchBefore;boolean revoked;int surveyMapGain,surveySectorsBefore,surveyActorSectors,surveyNewSectors;
   long lastDecision=-1,idleSince=-1,blockedSince=-1,lastIdleReport=-100;
   IdleWorkAdvisor.Reason idleReason=IdleWorkAdvisor.Reason.DECISION_QUEUE;
   final EnumMap<IdleWorkAdvisor.Reason,Long> workTicks=new EnumMap<>(IdleWorkAdvisor.Reason.class);
   int beforeItem,transferred,blocked,withdrawAllowance,withdrawTarget;WarehouseLedger.Claim stockClaim;Relay relay;PlayerAid aid;long missionBlockedAt,lastSupportAt=-100,lastFarmDiagnostic=-200;
   AdviceKey adviceKey;Future<AdviceRuntime.Result> adviceFuture;List<RecipeNeedAdvisor.Advice> advice=List.of();long adviceStarted,adviceAt;final Map<String,String> rootReports=new LinkedHashMap<>();final Map<String,Long> rootReportAt=new HashMap<>();
   List<RecipeNeedAdvisor.Source> adviceSources=List.of();
   AidAdviceKey aidAdviceKey;Future<AdviceRuntime.Result> aidFuture;List<RecipeNeedAdvisor.Advice> aidAdvice=List.of();long aidAdviceAt=-100,lastAidPlanReport=-100;
   final Map<String,AidDependency> aidDependencies=new HashMap<>();AidDependency activeAidDependency;
   final Set<String> restricted=new HashSet<>();final Map<String,Map<String,Integer>> scopes=new HashMap<>();final Map<String,MaterialDemandBoard.Receipt> receiptOffers=new HashMap<>();
   final Map<String,Map<String,RecipeNeedAdvisor.Advice>> craftAdvice=new HashMap<>();
   final DirectedWorkMemory directedWork=new DirectedWorkMemory();final LeadContinuity leadContinuity=new LeadContinuity();String attentionLead;UUID attentionMission;BlockPos directedOrigin;boolean verifiedApproach,verifiedMineAdvance;long recipeGraceAt=-1,lastRecipeGrace=-100;int irrigationCursor,decisionFurnaces,decisionChests;final MissionProgressBudget missionBudget=new MissionProgressBudget();boolean verifiedPlanAdvance;final Set<UUID> reportedProcesses=new HashSet<>();LocalProductionPlan localPlan;RecipeNeedAdvisor.Step activePlanStep;Map<String,Integer> planBefore=Map.of();final Map<String,Map<String,RecipeNeedAdvisor.Advice>> planOffers=new HashMap<>();
   RecipeNeedAdvisor.Advice activeCraft;UUID activeCraftMission,interruptedMission,taskMission;boolean activeCraftEmergency;
   final Map<String,Long> goalCooldown=new HashMap<>();
   final Map<BlockPos,Set<BlockPos>> approachTried=new HashMap<>();
   final ResourceContinuation resourceProcess=new ResourceContinuation();
   final Set<BlockPos> supportTried=new HashSet<>();boolean supportPreparationAttempted;int supportPrepBefore;String supportPrepItem;long supportPrepAt;BlockPos supportPrepTarget;
   final Set<VoxelTerrain.Cell> batchTried=new HashSet<>();BlockPos activeResourcePos;int batchRemoved;
   ResourceProcessAdvisor harvestProcess;TreeWorkEvidence treeWork;ForestryWorkJournal.Binding forestryBinding;int forestryInspectionMoves,recoveryRetries;boolean recoveryAfterReturn;final Set<UUID> forestryPickupReceipts=new HashSet<>();final Set<UUID> forestryRemovalReceipts=new HashSet<>();final Map<BlockPos,BlockState> stemStates=new HashMap<>();final Set<UUID> dependencyDrops=new HashSet<>();BlockPos clearancePos,clearanceTarget;BlockState clearanceExpected,clearanceTargetExpected;String clearanceResume;
   BlockState resourceExpected;int batchMoves;Set<BlockPos> stemRemaining=new LinkedHashSet<>();int stemLength;
   SurveyEvidence surveyEvidence;long surveyWaitAt;int surveyArrivalSamples;double baseReturnDistance;
   final Set<UUID> resourceDrops=new HashSet<>(),supportDebris=new HashSet<>();final Map<UUID,Integer> supportDropCaps=new HashMap<>();final ResourceRecovery recovery=new ResourceRecovery();int lastRecoveryRemoval;boolean resumeHarvestAfterPickup;
   String supportItem,resourceOutcome;boolean resourceOk;
   TemporarySupportSession support;String afterSupport;int resourceQuantity;ReturnJourney returnJourney;BlockPos returnClearancePos,returnClearanceNext,distressGap;final TerrainRouteAdvisor.Budget terrainBudget=new TerrainRouteAdvisor.Budget(4);BlockPos terrainGoal,terrainNext,terrainCut;String terrainResume;int terrainEdits;boolean terrainExact;int returnClearanceCount,returnFillCount;BreedingPlan breedingPlan;boolean pairConfirmed;int animalApproaches,farmObserveCursor,forestObserveCursor,forestRenewalCursor;
   CapabilityProcess movementProcess,pickupProcess,miningProcess;String phase="IDLE";long ready;FoodExecution.Candidate food;NutritionCapability.Selection foodSelection;CapabilityRegistry.Attempt<NutritionCapability.Context> foodAttempt;BlockState expected;
   Worker(SkyLynMod.Actor a,ServerLevel l,Group g,BlockPos originalHome){actor=a;level=l;group=g;home=originalHome.immutable();expires=l.getGameTime()+LEASE;}
 }
 private final Map<UUID,Worker> workers=new LinkedHashMap<>();
 private final MemoryCheckpoint memory;
 private final WorkDirector.Ledger ledger=new WorkDirector.Ledger();
 private final UUID interactionSession=UUID.randomUUID();
 private final PlacementInteraction placementInteraction=new PlacementInteraction(4096);
 private final Map<UUID,FacilityCommitment> facilityTaskHistory=new LinkedHashMap<>();
 private final OrganizationCheckpoint organization;
 private final Map<PlacementInteraction.Site,Set<UUID>> recoveryFences=new HashMap<>();
 private final Set<PlacementInteraction.Site> restrictedMutationFences=new HashSet<>();
 private final NutritionCapability nutritionCapability=new NutritionCapability();
 private final Map<ServerLevel,LocalTargetClaims> localTargets=new IdentityHashMap<>();
 private final MoveSession move;private final MiningSession mine;private final PickupSession pickup;
 private final ProductionSession production;private final CombatSession combat;private final SmeltSession smelt;
 private final FairWork observations=new FairWork(),urgent=new FairWork();
 private long acousticTick=-1;private int acousticBudget,acousticCursor,acousticEvents;
 private static final int SOUND_CHECKS_PER_TICK=16;
 private static final List<BlockPos> SCOUT_OFFSETS=scoutOffsets();
 private static List<BlockPos> scoutOffsets(){
   var out=new ArrayList<BlockPos>();for(int r:new int[]{3,5,1})for(int dy:new int[]{0,-1,1,-2,2,-3,3,-4,4})for(int dx:new int[]{-r,0,r})for(int dz:new int[]{-r,0,r})if(dx!=0||dz!=0)out.add(new BlockPos(dx,dy,dz));
   return List.copyOf(out);
 }
 // Wider visible fallback stays inside the existing 12-block sight limit.
 private static final List<BlockPos> SURVEY_RECOVERY_OFFSETS=surveyRecoveryOffsets();
 private static List<BlockPos> surveyRecoveryOffsets(){
   var out=new ArrayList<BlockPos>();
   for(int r:new int[]{7,8})for(int dy:new int[]{0,-1,1,-2,2,-3,3,-4,4})for(int dx:new int[]{-r,0,r})for(int dz:new int[]{-r,0,r})
     if((dx!=0||dz!=0)&&dx*dx+dy*dy+dz*dz<=121)out.add(new BlockPos(dx,dy,dz));
   return List.copyOf(out);
 }
 private static final List<BlockPos> SENSE_OFFSETS=offsets();
 private static final List<VoxelTerrain.Cell> SHORE_OFFSETS=CultivationSupplyAdvisor.shorelineOffsets();
 private static final List<BlockPos> SOIL_OFFSETS=SENSE_OFFSETS.stream().filter(o->Math.abs(o.getY())<=1&&Math.abs(o.getX())<=5&&Math.abs(o.getZ())<=5&&o.distSqr(BlockPos.ZERO)<=36).toList();
 private static List<BlockPos> offsets(){var out=new ArrayList<BlockPos>();for(int y=-4;y<=8;y++)for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)out.add(new BlockPos(x,y,z));out.sort(Comparator.comparingDouble(p->p.distSqr(BlockPos.ZERO)));return List.copyOf(out);}
 SettlementSession(MoveSession m,MiningSession n,PickupSession p,ProductionSession c,CombatSession b,SmeltSession s,java.nio.file.Path memoryPath){move=m;mine=n;pickup=p;production=c;combat=b;smelt=s;memory=new MemoryCheckpoint(memoryPath);organization=new OrganizationCheckpoint(memoryPath.resolveSibling("skylyn-organization.bin"));
   for(var e:organization.entries())for(var t:e.tasks())
     if(e.current().containsValue(t.id())&&(t.state()==FacilityCommitment.State.UNCERTAIN||t.state()==FacilityCommitment.State.ACTIVE))
       recoveryFences.computeIfAbsent(t.site(),k->new HashSet<>()).add(e.key().group());
  }
 /** Test-only G2-A8P precondition. Called only via skylyn_testfixture while -Dskylyn.testfixture=true. */
 boolean testFixturePreseedPlot(BlockPos crop){
   for(var w:workers.values())if(live(w)){
     if(!w.level.getBlockState(crop).isAir()||!w.level.getBlockState(crop.below()).is(Blocks.FARMLAND))return false;
     if(!w.group.farm.prepare(crop.immutable(),w.level.getGameTime(),true))return false;
     w.group.planDirty=true;return true;
   }
   return false;
 }
  boolean testFixtureClearWater(){
    for(var w:workers.values())if(live(w)){
      w.group.water.clear();w.group.planDirty=true;return true;
    }
    return false;
  }
 /** Host-only world simulation eligibility. Native reads here never publish L0 knowledge or credit. */
 Set<FarmSimulation.Site> farmSimulationSites(){
   var result=new LinkedHashSet<FarmSimulation.Site>();
   // One scan per live group, with any authorized member able to support its registered plot.
   var groups=new LinkedHashMap<Group,List<Worker>>();
   for(var w:workers.values())if(live(w)&&inside(w,w.actor.blockPosition())&&w.group.profile==DelegationProfile.FULL&&!w.group.cx0)
     groups.computeIfAbsent(w.group,k->new ArrayList<>()).add(w);
   for(var entry:groups.entrySet()){
     var g=entry.getKey();var l=g.level;
     for(var plot:g.farm.snapshot()){
       if(plot.stage()!=FarmLedger.Stage.PLANTED)continue;
       var p=plot.cell();
       if(!l.hasChunkAt(p)||!l.hasChunkAt(p.below())||!l.getBlockState(p).is(Blocks.WHEAT)||!l.getBlockState(p.below()).is(Blocks.FARMLAND))continue;
       if(l.getBlockState(p).getValue(CropBlock.AGE)>=7)continue;
       if(entry.getValue().stream().noneMatch(w->land(w,p)&&land(w,p.below())))continue;
       var chunk=new ChunkPos(p);
       // A human (or another mod's simulated player) already enabling native ticks needs no new ticket.
       if(!l.getChunkSource().chunkMap.getPlayersCloseForSpawning(chunk).isEmpty())continue;
       result.add(new FarmSimulation.Site(l,chunk));
     }
   }
   return result;
 }
 /** Live OA is sampled on the server thread. Never uses a saved snapshot
  * to restore an inventory, native capability or execution lease. */
 private OrganizationKnowledge.Assets observeAssets(Worker w){
   if(!live(w))return null;
   long now=w.level.getGameTime();var a=w.actor;
   try{
     var capabilities=new TreeSet<String>();
     var inventory=a.inventory().stage();
     var stone=Blocks.STONE.defaultBlockState();var iron=Blocks.IRON_ORE.defaultBlockState();var deep=Blocks.DIAMOND_ORE.defaultBlockState();
     var main=a.getMainHandItem();
     for(int i=-1;i<inventory.getContainerSize();i++){
       var stack=i<0?main:inventory.getItem(i);if(stack.isEmpty())continue;
       if(MiningSession.supportedTool(stack)){
         if(stack.isCorrectToolForDrops(stone))capabilities.add("basic_pick");
         if(stack.isCorrectToolForDrops(iron))capabilities.add("iron_pick");
         if(stack.isCorrectToolForDrops(deep))capabilities.add("deep_pick");
       }
       for(String need:List.of("weapon","bucket","shield","chest_armor"))
         if((i>=0||need.equals("weapon")||need.equals("bucket"))&&equipmentMatches(w,stack,need))capabilities.add(need);
     }
     if(equipmentMatches(w,a.getOffhandItem(),"shield"))capabilities.add("shield");
     if(equipmentMatches(w,a.getItemBySlot(EquipmentSlot.CHEST),"chest_armor"))capabilities.add("chest_armor");
     if(a.inventory().bowReady(a))capabilities.add("ranged");
     var mission=w.group.commitments.current(a.getUUID()).orElse(null);
     var claim=w.stockClaim;
     var withdrawal=claim!=null&&w.group.stock.current(claim,now)?new OrganizationKnowledge.Withdrawal(claim.id(),claim.store(),claim.item(),claim.quantity(),claim.expires()):null;
     var assets=new OrganizationKnowledge.Assets(a.getUUID(),w.interactionGeneration,now,a.inventory().assetSlots(a,w.level.registryAccess()),
       capabilities,mission==null?null:mission.id(),w.task==null?null:w.task.id(),withdrawal);
     if(!w.group.knowledge.observe(assets)){w.lastAssetAt=now;w.group.knowledge.invalidateObservation(a.getUUID(),w.interactionGeneration);report(w,"OA_OBSERVATION_REJECTED","generation="+w.interactionGeneration);return null;}
     w.lastAssetAt=now;
     if(Boolean.getBoolean("skylyn.research.snapshot")&&now-w.lastAssetReport>=100){
       w.lastAssetReport=now;
       report(w,"OA_ASSETS_OBSERVED","generation="+w.interactionGeneration+" occupied_slots="+assets.slots().size()+" item_types="+assets.holdings().size()
          +" incomplete_components="+assets.slots().stream().filter(slot->slot.detail()==OrganizationKnowledge.Detail.OMITTED||slot.detail()==OrganizationKnowledge.Detail.UNAVAILABLE).count()
          +" capabilities="+String.join(",",capabilities)+" historical_only=false");
     }
     return assets;
   }catch(RuntimeException ex){w.lastAssetAt=now;w.group.knowledge.invalidateObservation(a.getUUID(),w.interactionGeneration);
     report(w,"OA_OBSERVATION_REJECTED","reason="+ex.getClass().getSimpleName());return null;}
 }
 private List<OrganizationKnowledge.View> organizationAssets(Worker requester,boolean history){
   if(!live(requester))return List.of();
   var g=requester.group;
   return g.knowledge.view(requester.actor.getUUID(),requester.level.getGameTime(),60,history,actor->{
     var peer=workers.get(actor);
     return history||peer!=null&&peer.group==g&&live(peer);
   });
 }
 void checkpointMemory(){
   memory.checkpoint();var seen=new HashSet<UUID>();
   for(var w:workers.values())if(live(w))observeAssets(w);
   for(var w:workers.values())if(seen.add(w.group.id))archiveGroup(w);
   organization.checkpoint();
 }
 private OrganizationArchive.Key archiveKey(Worker w){
   var g=w.group;return new OrganizationArchive.Key(g.id,g.sponsor,w.level.dimension().location().toString(),g.profile,
       memoryPos(g.memoryAnchor==null?g.anchor:g.memoryAnchor),g.workRadius);
 }
 private boolean archiveGroup(Worker w){
   if(w.group.sponsor==null||w.group.cx0)return true;
   try{
     var g=w.group;var key=archiveKey(w);rememberEngineering(w);
     boolean ok=organization.record(new OrganizationArchive.Entry(key,w.level.getGameTime(),g.facilityTasks.snapshot(),g.facilityTasks.currentIds(),g.stock.dependencies(),g.knowledge.history(),g.observedMap.snapshot(c->OrganizationArchive.within(key,c)),
       g.travel.snapshot(512).stream().filter(t->OrganizationArchive.within(key,resourceCell(t.from()))&&OrganizationArchive.within(key,resourceCell(t.to()))).map(t->new TravelMemory.Traversal<>(resourceCell(t.from()),resourceCell(t.to()),t.at())).toList(),
       g.engineering.snapshot().stream().filter(a->OrganizationArchive.within(key,a.anchor())&&a.cells().stream().allMatch(c->OrganizationArchive.within(key,c.cell()))).toList(),
       g.experience.snapshot().stream().filter(e->OrganizationArchive.within(key,e.key().from())&&OrganizationArchive.within(key,e.key().to())).toList()));
     if(!ok)report(w,"ORG_ARCHIVE_REJECTED","group="+g.id+" historical_only=true");
     return ok;
   }catch(RuntimeException ex){report(w,"ORG_ARCHIVE_REJECTED","reason="+ex.getClass().getSimpleName());return false;}
 }
 private boolean siteFenced(PlacementInteraction.Site site){return placementInteraction.fenced(site)||recoveryFences.containsKey(site)||restrictedMutationFences.contains(site);}

 /** Startup census is observation-only, for a fresh 16 FULL radius-24 research batch. */
 void traceFoodStartup(Group group,BlockPos origin,int requested,int actual){
   if(!Boolean.getBoolean("skylyn.research.snapshot")||!Boolean.getBoolean("skylyn.research.food_startup")
       ||requested!=16||actual!=16
       ||group.profile!=DelegationProfile.FULL||group.workRadius!=HORIZONTAL||group.sponsor!=null)return;
   try{
     var homes=new LinkedHashMap<UUID,BlockPos>();var actors=new LinkedHashMap<UUID,SkyLynMod.Actor>();
     for(var w:workers.values())if(w.group==group){homes.put(w.actor.getUUID(),w.home);actors.put(w.actor.getUUID(),w.actor);}
     FoodStartupTrace.emit(group.level,group.id,origin,homes,actors);
   }catch(RuntimeException ex){
     SkyLynMod.LOG.warn("SKYLYN_FOOD_STARTUP_ERROR group="+group.id+" error="+ex.getClass().getSimpleName());
   }
 }
 int size(){return workers.size();}
 int availableSlots(){return Math.max(0,MAX_ACTORS-workers.size());}
 boolean owns(SkyLynMod.Actor a){return workers.containsKey(a.getUUID());}
 boolean grant(SkyLynMod.Actor a,Group group){return grant(a,group,a.blockPosition(),false);}
 private boolean grant(SkyLynMod.Actor a,Group group,BlockPos home,boolean recovered){
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||a.isPassenger()||workers.size()>=MAX_ACTORS||group.level!=l||workers.containsKey(a.getUUID())||l.getEntity(a.getUUID())!=a)return false;
   var w=new Worker(a,l,group,home);if(!inside(w,a.blockPosition()))return false;boolean loadedArchive=false;
   if(group.anchor==null)group.anchor=a.blockPosition().immutable();
   if(group.sponsor!=null&&!group.cx0){
     var key=archiveKey(w);
     if(!organization.permits(key)){SkyLynMod.LOG.warn("SKYLYN_ORG_ARCHIVE grant denied group={} reason=archive_disabled_capacity_or_identity_conflict",group.id);return false;}
     if(!facilityTaskHistory.containsKey(group.id)){
       var old=organization.entry(group.id).orElse(null);
       if(old!=null){
         if(l.getGameTime()<old.tick())return false; // possible save rollback; no automatic cross-timeline recovery
         group.facilityTasks=FacilityCommitment.restore(old.tasks(),old.current());
         group.stock.restoreHistory(old.dependencies());
         if(group.knowledge.history().isEmpty())group.knowledge.restoreHistory(old.assets());
         group.observedMap.restoreHistory(old.map());
         group.engineering.restoreHistory(old.engineering());group.experience.restoreHistory(old.experience());
         group.travel.restoreHints(old.routes().stream().map(t->new TravelMemory.Traversal<>(pos(t.from()),pos(t.to()),t.at())).toList());
         var t=group.facilityTasks.current("table").orElse(null);
         if(t!=null){
           var site=new BlockPos(t.site().x(),t.site().y(),t.site().z());
           if(!group.facilityPlan.assign("table",site))return false;
           if(t.state()==FacilityCommitment.State.UNCERTAIN)recoveryFences.computeIfAbsent(t.site(),k->new HashSet<>()).add(group.id);
         }
         group.recoveryEnabled=true;
         group.archiveRestored=true;loadedArchive=true;
         facilityTaskHistory.put(group.id,group.facilityTasks);
       }
     }
   }
   group.facilityTasks=facilityTaskHistory.computeIfAbsent(group.id,key->new FacilityCommitment());group.planDirty=true;group.preparationsDirty=true;workers.put(a.getUUID(),w);a.autonomous=true;a.technologyDelegated=technology(w);move.setBoundary(a,p->inside(w,p)&&!TemporarySupportSession.foreignColumn(l,p,a.getUUID()),p->insideSafe(w,p),w.home);
   if(!group.cx0&&group.sponsor!=null&&group.memoryKey==null){
     var anchor=group.memoryAnchor==null?group.anchor:group.memoryAnchor;
     try{
       group.memoryKey=new WorldMemory.Key(group.sponsor,l.dimension().location().toString(),memoryPos(anchor));
       var journal=memory.journal(group.memoryKey);
       if(journal.prune(l.getGameTime())>0)memory.changed();
       report(w,"MEMORY_ATTACHED","hints="+journal.size()+" anchor="+anchor.toShortString()+" historical_only=true");
     }catch(IllegalArgumentException ex){group.memoryKey=null;report(w,"MEMORY_UNAVAILABLE","unsupported memory scope; autonomy unchanged");}
   }
   if(!group.cx0&&group.sponsor!=null){
     try{a.recoveryIdentity=new RecoveryRecord.Identity(a.getUUID(),group.sponsor,group.id,l.dimension().location().toString(),group.profile,memoryPos(w.home),memoryPos(group.memoryAnchor==null?group.anchor:group.memoryAnchor),group.workRadius);}
     catch(IllegalArgumentException ex){a.recoveryIdentity=null;}
   }else a.recoveryIdentity=null;
   if(!recovered)a.recoveryCheckpoint=null;
   report(w,"REGISTER","group="+group.id+" zone="+group.workRadius+"x(+12/-96) profile="+group.profile+" lease="+LEASE+" generation="+w.interactionGeneration+" epoch="+w.interactionEpoch);
   if(loadedArchive)report(w,"ORG_ARCHIVE_RESTORED","group="+group.id+" tasks="+group.facilityTasks.snapshot().size()+" dependencies="+group.stock.dependencies().size()+" active_claims=0 historical_only=true");
   long evictions=group.knowledge.historyEvictions();
   if(!group.knowledge.activate(a.getUUID(),w.interactionGeneration))report(w,"OA_MEMBERSHIP_UNAVAILABLE","capacity_or_generation_conflict=true");
   else observeAssets(w);
   if(group.knowledge.historyEvictions()>evictions)report(w,"OA_HISTORY_EVICTED","inactive_only=true");
   archiveGroup(w);return true;
 }
 /** Research-only initialization. Does not move, craft, place or accept any task. */
 boolean grantCx0(SkyLynMod.Actor a,Group group,BlockPos target){
   if(!(group.cx5?Boolean.getBoolean("skylyn.research.cx5"):Boolean.getBoolean("skylyn.research.cx0"))||group.level!=a.level())return false;
   var origin=a.blockPosition();var probe=new Worker(a,group.level,group,origin);
   if(target.distSqr(origin)<4||target.distSqr(origin)>64||target.getY()!=origin.getY()||
      !land(probe,origin)||!land(probe,target)||!stand(probe,origin)||!stand(probe,target)||
      BaseLayoutAdvisor.central(resourceCell(origin),resourceCell(target))||
      !group.level.getEntities(a,new AABB(target)).isEmpty()||
      (group.cx5?!CraftBackend.plainStock(a.inventory().stage()).isEmpty():count(CraftBackend.plainStock(a.inventory().stage()),TablePlacementPort.ITEM)!=1))return false;
   group.cx0=true;group.baseSite=origin.immutable();
   if(!group.facilityPlan.assign("table",target.immutable())||!grant(a,group))return false;
   var w=workers.get(a.getUUID());
   group.goals=List.of(new Goal(Purpose.FACILITY,"table",1,105,false,1,1));
   ensureTableTask(w);
   report(w,group.cx5?"CX5_INITIALIZED":"CX0_INITIALIZED","group="+group.id+" site="+target.toShortString()+" start="+origin.toShortString()+" held="+(group.cx5?0:1)+" limit_ticks="+(group.cx5?2400:1200)+" policy=fixed_table");
   if(group.cx5){
     var stub=group.facilityTasks.current("table").orElse(null);
     var m=group.commitments.assign(a.getUUID(),group.goals.get(0),group.level.getGameTime()).orElse(null);
     if(stub==null||m==null||group.facilityTasks.attach("table",a.getUUID(),m.id()).isEmpty()){revoke(a);return false;}
     w.facilityIntent=new FacilityIntent(stub.id(),m.id(),stub.site(),Set.of(WorkDirector.Kind.ROAD,WorkDirector.Kind.LIGHT,WorkDirector.Kind.HAUL),Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN));
     report(w,"ORG_TASK_ATTACHED","org_task="+stub.id()+" mission_ref="+m.id()+" intent="+w.facilityIntent.id());
     initializeIntent(w,m);refreshTableIntent(w,0);
   }
   return true;
 }
 /** CX4: explicit initial research commitment, not a production script.
  * The command source explicitly supplies one empty, unprotected test chest.
  * No block placement or resource insertion by the autonomy during initialization. */
 boolean grantCx4(SkyLynMod.Actor requester,SkyLynMod.Actor donor,Group group,BlockPos target,BlockPos store){
   if(!Boolean.getBoolean("skylyn.research.cx4")||group.sponsor!=null||target.equals(store))return false;
   var l=group.level;var origin=requester.blockPosition();
   if(target.distSqr(origin)<4||target.distSqr(origin)>64||target.getY()!=origin.getY()||store.distSqr(origin)>9)return false;
   var probe=new Worker(requester,l,group,origin);
   if(!land(probe,target)||!stand(probe,target)||!land(probe,store)||!stand(probe,origin)||!stand(probe,donor.blockPosition())
      ||BaseLayoutAdvisor.central(resourceCell(origin),resourceCell(target))||BaseLayoutAdvisor.central(resourceCell(origin),resourceCell(store))
      ||!l.getEntities(requester,new AABB(target)).isEmpty()||!reach(probe,store,false))return false;
   var chest=StorageExecution.visible(requester,l,store).orElse(null);
   if(chest==null||RecoveryNbt.marker(chest)!=null||!StorageExecution.snapshot(chest).isEmpty())return false;
   group.cx0=true;group.cx4=true;group.baseSite=origin.immutable();group.memberCount=2;
   if(!group.facilityPlan.assign("table",target.immutable())||!group.board.recover("materials",store.immutable(),true))return false;
   var wh=new Warehouse(UUID.randomUUID(),store.immutable(),chest,"materials","materials",new HashMap<>());
   group.warehouses.put("materials",wh);
   if(!grant(requester,group)||!grant(donor,group)){revoke(requester);revoke(donor);return false;}
   var w=workers.get(requester.getUUID());var peer=workers.get(donor.getUUID());
   refreshFacilities(w);refreshFacilities(peer);
   observeWarehouse(w,wh,StorageExecution.snapshot(chest),l.getGameTime());
   group.goals=List.of(new Goal(Purpose.FACILITY,"table",1,105,false,1,1),new Goal(Purpose.DELIVER,"materials",4,95,true,1,4));
   ensureTableTask(w);
   var stub=group.facilityTasks.current("table").orElse(null);
   var m=group.commitments.assign(requester.getUUID(),group.goals.get(0),l.getGameTime()).orElse(null);
   if(stub==null||m==null||group.facilityTasks.attach("table",requester.getUUID(),m.id()).isEmpty()){revoke(requester);revoke(donor);return false;}
   w.facilityIntent=new FacilityIntent(stub.id(),m.id(),stub.site(),Set.of(),w.group.cx0?Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN):Set.of());
   report(w,"ORG_TASK_ATTACHED","org_task="+stub.id()+" mission_ref="+m.id()+" intent="+w.facilityIntent.id());
   initializeIntent(w,m);refreshTableIntent(w,0);
   // The four-plank need is an explicit experimental starting commitment.
   // Recipe selection/quantity/actual crafting still comes from the normal native advisor.
   var d=group.stock.request(stub.id(),wh.store(),"minecraft:oak_planks",4,l.getGameTime(),l.getGameTime()+600).orElse(null);
   if(d==null||!group.stock.attach(stub.id(),requester.getUUID(),m.id(),l.getGameTime())){revoke(requester);revoke(donor);return false;}
   report(w,"ORG_DEPENDENCY_REQUEST","dependency="+d.id()+" org_task="+stub.id()+" item="+d.item()+" qty=4 store="+d.store()+" mission_ref="+m.id());
   report(w,"CX4_INITIALIZED","group="+group.id+" org_task="+stub.id()+" donor="+donor.getUUID()+" store="+wh.store()+" site="+target.toShortString()+" start="+origin.toShortString()+" initial_request=4 fixture=true");
   return true;
 }
 /** Explicit sponsor gesture, never automatic NBT activation. Original home bounds are retained. */
 String resume(SkyLynMod.Actor actor,net.minecraft.server.level.ServerPlayer player){
   var i=actor.recoveryIdentity;
   if(i==null||!(actor.level() instanceof ServerLevel l)||player.level()!=l||actor.autonomous||owns(actor)
     ||actor.isPassenger()||!player.isAlive()||player.isCreative()||player.isSpectator()||!actor.isAlive()||actor.isRemoved()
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
   if(group==null){group=new Group(l,i.profile(),i.sponsor(),i.group());group.anchor=blockPos(i.anchor());group.memoryAnchor=group.anchor;group.workRadius=i.radius();}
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
   if(saved==null||saved.cargo()!=RecoveryRecord.CargoState.UNKNOWN)actor.recoveryCheckpoint=null;
   return "SkyLyn: new lease granted. Old tasks will not replay; physical inventory is retained.";
 }
 /** Sponsor explicitly reconciles only the known fixed table site. No world mutation,
  * no restoration of an old receipt, and no permission to use unrelated facilities. */
 String reconcileTable(SkyLynMod.Actor actor,net.minecraft.server.level.ServerPlayer sponsor){
   var w=workers.get(actor.getUUID());
   if(w==null||!live(w)||w.group.sponsor==null||!w.group.sponsor.equals(sponsor.getUUID())||sponsor.level()!=w.level
      ||!sponsor.isAlive()||sponsor.isSpectator()||actor.distanceToSqr(sponsor)>16||!actor.hasLineOfSight(sponsor))
     return "DENIED: current sponsor and active actor required";
   var t=w.group.facilityTasks.current("table").orElse(null);
   if(t==null||w.group.board.site("table").isPresent()||w.group.commitments.active().stream().anyMatch(m->tableGoal(m.goal())))return "DENIED: no idle unresolved table commitment";
   var site=t.site();var pos=new BlockPos(site.x(),site.y(),site.z());
   if(!baseLand(w,pos)||!reach(w,pos,w.level.getBlockState(pos).isAir())||!sight(w,pos,w.level.getBlockState(pos).isAir()))
     return "DENIED: current lawful observation and interaction range required";
   var owners=recoveryFences.getOrDefault(site,Set.of());
   if(owners.stream().anyMatch(id->!id.equals(w.group.id)))return "DENIED: another group has unresolved effects at this site";
   if(t.state()==FacilityCommitment.State.UNCERTAIN&&w.level.getBlockState(pos).isAir()){
     if(!w.group.facilityTasks.resolveAbsent("table",site,true,true))return "DENIED: state changed";
     recoveryFences.remove(site);placementInteraction.reconcileAbsent(site,true,true);
     w.group.stock.cancelTask(t.id(),"RECOVERY_RECONCILED");w.group.planDirty=true;
     archiveGroup(w);report(w,"ORG_RECOVERY_RECONCILED","org_task="+t.id()+" outcome=ABSENT_SITE historical_effect=unknown replay=false");
     return "OK: absent site reconciled; old effect remains unknown; new task requires current policy";
   }
   if(t.state()==FacilityCommitment.State.ACCEPTED&&w.group.archiveRestored&&!siteFenced(site)&&w.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)){
     if(!w.group.board.recover("table",pos.immutable(),true))return "DENIED: registration conflict";
     w.station=pos.immutable();w.group.planDirty=true;
     report(w,"ORG_RECOVERY_RECONCILED","org_task="+t.id()+" outcome=SPONSOR_AUTHORIZED_PRESENT_TABLE historical_identity=unproven replay=false");
     return "OK: present table newly authorized by sponsor; no historical identity proof";
   }
   return "DENIED: unresolved nonempty site or unsupported state; no automatic compensation";
 }
 void captureRecovery(SkyLynMod.Actor actor){
   var w=workers.get(actor.getUUID());if(w!=null)captureRecovery(w,false);
 }
 private void captureRecovery(Worker w,boolean uncertain){
   if(w.actor.recoveryIdentity==null)return;
   if(!uncertain&&w.actor.recoveryCheckpoint!=null&&w.actor.recoveryCheckpoint.cargo()==RecoveryRecord.CargoState.UNKNOWN)return;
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
   row.put("hunger",a.hunger);row.put("health",a.getHealth());
   row.put("pos",List.of(a.getX(),a.getY(),a.getZ()));
   if(c.pos()!=null&&known(w,c.pos())){
     var p=c.pos();var state=w.level.getBlockState(p);
     row.put("site",List.of(p.getX(),p.getY(),p.getZ()));
     row.put("block",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
     row.put("log",state.is(BlockTags.LOGS));row.put("mineral",MiningResources.mineral(state)!=null);
     if(known(w,p.below()))row.put("soil",BuiltInRegistries.BLOCK.getKey(w.level.getBlockState(p.below()).getBlock()).toString());
     if(state.getBlock() instanceof CropBlock crop)row.put("mature",crop.isMaxAge(state));
     if(state.is(Blocks.SWEET_BERRY_BUSH))row.put("berry_age",state.getValue(SweetBerryBushBlock.AGE));
   }
   if(c.enemy()!=null){
     var enemy=c.enemy();row.put("enemy",enemy.getUUID().toString());
     row.put("enemy_alive",enemy.isAlive());row.put("enemy_health",enemy.getHealth());
     if(enemy instanceof Animal animal){row.put("animal_in_love",animal.isInLove());row.put("animal_juvenile",animal.isBaby());}
   }
    var wt=new LinkedHashMap<String,Long>();for(var e:w.workTicks.entrySet())wt.put(e.getKey().name(),e.getValue());row.put("work_time",wt);
   return row;
 }
  private static long researchNumberDelta(Map<String,Object> before,Map<String,Object> after,String key){
    Object b=before.get(key),a=after.get(key);
    return b instanceof Number nb&&a instanceof Number na?na.longValue()-nb.longValue():0L;
  }
  private static Map<String,Object> researchDelta(Map<String,Object> before,Map<String,Object> after){
    var d=new LinkedHashMap<String,Object>();
    d.put("server_ticks",researchNumberDelta(before,after,"server_tick"));
    d.put("world_ticks",researchNumberDelta(before,after,"world_tick"));
    d.put("hunger",researchNumberDelta(before,after,"hunger"));
    Object bh=before.get("health"),ah=after.get("health");
    if(bh instanceof Number b&&ah instanceof Number a)d.put("health",a.doubleValue()-b.doubleValue());
    var sd=new TreeMap<String,Long>();
    if(before.get("stock") instanceof Map<?,?> bm&&after.get("stock") instanceof Map<?,?> am){
      var keys=new TreeSet<String>();for(var k:bm.keySet())keys.add(String.valueOf(k));for(var k:am.keySet())keys.add(String.valueOf(k));
      for(var k:keys){long b=bm.get(k) instanceof Number n?n.longValue():0;long a=am.get(k) instanceof Number n?n.longValue():0;if(a!=b)sd.put(k,a-b);}
    }
    d.put("stock",sd);
    Object bp=before.get("pos"),ap=after.get("pos");
    if(bp instanceof List<?> bl&&ap instanceof List<?> al&&bl.size()==3&&al.size()==3){
      double dx=((Number)al.get(0)).doubleValue()-((Number)bl.get(0)).doubleValue();
      double dy=((Number)al.get(1)).doubleValue()-((Number)bl.get(1)).doubleValue();
      double dz=((Number)al.get(2)).doubleValue()-((Number)bl.get(2)).doubleValue();
      d.put("pos_distance",Math.sqrt(dx*dx+dy*dy+dz*dz));
    }
    if(before.containsKey("block")||after.containsKey("block"))d.put("block_changed",!Objects.equals(before.get("block"),after.get("block")));
    if(before.containsKey("mature")||after.containsKey("mature"))d.put("mature_changed",!Objects.equals(before.get("mature"),after.get("mature")));
    Object be=before.get("enemy_health"),ae=after.get("enemy_health");
    if(be instanceof Number b&&ae instanceof Number a)d.put("enemy_health",a.doubleValue()-b.doubleValue());
    var wd=new TreeMap<String,Long>();
    if(before.get("work_time") instanceof Map<?,?> bm&&after.get("work_time") instanceof Map<?,?> am){
      var keys=new TreeSet<String>();for(var k:bm.keySet())keys.add(String.valueOf(k));for(var k:am.keySet())keys.add(String.valueOf(k));
      for(var k:keys){long b=bm.get(k) instanceof Number n?n.longValue():0;long a=am.get(k) instanceof Number n?n.longValue():0;if(a!=b)wd.put(k,a-b);}
    }
    d.put("work_time",wd);
    return d;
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
     else if(w.selected.offer().kind()==WorkDirector.Kind.EAT&&w.food!=null)row.put("item",item(w.food.expected()));
     var after=researchBoundary(w);row.put("before",w.researchBefore);row.put("after",after);row.put("delta",researchDelta(w.researchBefore,after));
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
     row.put("world_tick",w.level.getGameTime());row.put("dimension",w.level.dimension().location().toString());row.put("worker_generation",w.interactionGeneration.toString());
     row.put("alive",a.isAlive()&&!a.isRemoved()&&w.level.getEntity(a.getUUID())==a);row.put("lease_live",live(w));
     row.put("health",a.getHealth());row.put("max_health",a.getMaxHealth());row.put("hunger",a.hunger);
     row.put("pos",List.of(a.getX(),a.getY(),a.getZ()));row.put("phase",w.phase);
     row.put("task",w.task==null?"none":w.task.id().toString());
     row.put("mission",w.group.commitments.current(a.getUUID()).map(m->m.id().toString()).orElse("none"));
     if(w.intent!=null)row.put("intent",Map.of("id",w.intent.id().toString(),"state",w.intent.state().name(),"form",w.intent.constraint().form().name(),"revision",w.intent.revision(),"conditions",w.intent.conditions()));
     var assigned=w.group.commitments.current(a.getUUID()).orElse(null);
     row.put("mission_goal",assigned==null?"none":assigned.goal().key());
     row.put("mission_lane",assigned==null?"none":CollectiveWorkAdvisor.lane(assigned.goal()));
     if(w.breedingPlan!=null&&assigned!=null&&w.breedingPlan.live(assigned.id(),w.level.getGameTime())){
       var pair=w.breedingPlan;
       row.put("breeding_plan",Map.of("mission",pair.mission().toString(),"first",pair.first().toString(),"second",pair.second().toString(),"feed",pair.feed(),"expires",pair.expires()));
     }
     row.put("ranged_ready",w.actor.inventory().bowReady(w.actor));row.put("melee_ready",weapon(w));row.put("shield_ready",equipmentReady(w,"shield"));row.put("chest_armor_ready",equipmentReady(w,"chest_armor"));
     row.put("task_kind",w.selected==null?"none":w.selected.offer().kind().name());
     row.put("work_time",new TreeMap<>(w.workTicks).entrySet().stream().collect(java.util.stream.Collectors.toMap(e->e.getKey().name(),Map.Entry::getValue)));
     row.put("idle_reason",w.task!=null?"ACTIVE_TASK":w.idleReason.name());
     var inventory=a.inventory().stage();row.put("plain_stock",CraftBackend.plainStock(inventory));
     row.put("nutrition",heldNutrition(w,inventory));
     var equipped=new TreeMap<String,String>();
     for(var slot:EquipmentSlot.values()){var stack=a.getItemBySlot(slot);if(!stack.isEmpty())equipped.put(slot.name(),item(stack));}
     row.put("equipment",equipped);actors.add(row);
     if(!seen.add(w.group.id))continue;
     var g=w.group;var group=new LinkedHashMap<String,Object>();group.put("id",g.id.toString());
     if(g.baseSite!=null)group.put("base",List.of(g.baseSite.getX(),g.baseSite.getY(),g.baseSite.getZ()));
     group.put("seed_held",g.heldSeeds);group.put("seed_shared_available",g.sharedSeeds);
     group.put("bucket_ready",g.bucketReady);
     var assetRows=new ArrayList<Map<String,Object>>();
     for(var view:organizationAssets(w,true)){
       var asset=view.assets();var ar=new LinkedHashMap<String,Object>();
       ar.put("actor",asset.actor().toString());ar.put("generation",asset.generation().toString());ar.put("observed_at",asset.at());
       ar.put("freshness",view.freshness().name());ar.put("holdings",asset.holdings());ar.put("capabilities",asset.capabilities());
       ar.put("transferable",view.transferable());ar.put("transferable_at",view.transferableAt());
       ar.put("mission",asset.mission()==null?"none":asset.mission().toString());ar.put("task",asset.task()==null?"none":asset.task().toString());
       ar.put("slots",asset.slots().stream().map(slot->Map.of("location",slot.location(),"item",slot.item(),"count",slot.count(),"damage",slot.damage(),"max_damage",slot.maxDamage(),"component_detail",slot.detail().name())).toList());
       if(asset.withdrawal()!=null)ar.put("observed_withdrawal",Map.of("claim",asset.withdrawal().claim().toString(),"store",asset.withdrawal().store().toString(),"item",asset.withdrawal().item(),"quantity",asset.withdrawal().quantity(),"expires",asset.withdrawal().expires()));
       assetRows.add(ar);
     }
     group.put("oa_assets",assetRows);group.put("oa_history_evictions",g.knowledge.historyEvictions());
     group.put("irrigation_sources",g.irrigationSites.stream().map(q->{
       var sourceRow=new LinkedHashMap<String,Object>();boolean loaded=g.level.hasChunkAt(q);
       sourceRow.put("pos",List.of(q.getX(),q.getY(),q.getZ()));sourceRow.put("loaded",loaded);
       if(loaded)sourceRow.put("source",g.level.getBlockState(q).is(Blocks.WATER)&&g.level.getFluidState(q).isSource());
       return sourceRow;
     }).toList());
     group.put("shelter_project_present",g.shelterProject!=null);
     if(g.baseTemplate!=null){
       int matched=0;
       for(var e:g.baseTemplate.slots().entrySet())if(g.board.site(e.getKey()).filter(pos(e.getValue())::equals).isPresent())matched++;
       group.put("base_template",Map.of("id","starter_base","rotation",g.baseTemplate.rotation(),"slots",g.baseTemplate.slots().size(),"registered_matched",matched));
     }
     group.put("mine_support_cells",g.mineSupports.size());
     group.put("engineering_assets",g.engineering.snapshot().stream().map(asset->{
       var audit=g.engineering.audit(asset,g.level.getGameTime());var usage=g.engineering.usage(asset.id());
        var assetRow=new LinkedHashMap<String,Object>(Map.<String,Object>of("id",asset.id().toString(),"kind",asset.kind().name(),"cells",asset.cells().size(),"intact",audit.intact(),"changed",audit.changed(),"unknown",audit.unknown(),"construction_complete",audit.constructionComplete(),"road_users",usage.distinctActors(),"road_transitions",usage.transitions()));
        g.engineeringCosts.cost(asset.id()).ifPresent(cost->assetRow.put("action_cost",Map.of("actor_ticks",cost.actorTicks(),"actions",cost.actions(),"placed",cost.placed())));
        return assetRow;
     }).toList());
     group.put("travel_experience_entries",g.experience.snapshot().size());
     group.put("road_rounds",g.roadRounds);
     group.put("terrain_distress",g.distress.current(g.level.getGameTime()).stream().map(n->Map.of("actor",n.actor().toString(),"at",pos(n.at()).toShortString(),"gap",n.gap()==null?"unknown":pos(n.gap()).toShortString())).toList());
     group.put("road_history_cells",g.roadHistory.size());
      if(g.lightProject!=null){
        var lp=g.lightProject;var lightSeen=new HashMap<VoxelTerrain.Cell,String>();
        for(var e:lp.entries()){var q=pos(e.work().cell());if(g.level.hasChunkAt(q))lightSeen.put(e.work().cell(),id(g.level.getBlockState(q)));}
        var audit=lp.audit(lightSeen);
       group.put("lighting",Map.of("id",lp.id().toString(),"total",lp.entries().size(),"placed",lp.count(EngineeringProject.State.PLACED),"intact",audit.intact(),"changed",audit.changed(),"unknown",audit.unknown()));
     }
     if(g.mineSite!=null){
       var mp=g.mineSite;int checked=0,passable=0;
       for(var c:mp.completedStands()){var q=pos(c);if(known(w,q)&&known(w,q.above())&&known(w,q.below())){checked++;if(walkStand(w,q))passable++;}}
       group.put("mine_route",Map.of("id",mp.id().toString(),"completed_stands",mp.completedStands().size(),"checked",checked,"passable",passable,"removed",mp.removed(),"geometry_progress",mp.progress(),"terminal",mp.terminal()));
     }
     group.put("desired_plots",g.desiredPlots);group.put("observed_map_cells",g.observedMap.size());
     group.put("material_demands",g.materialDemands.snapshot(g.level.getGameTime(),need->materialDemandLive(g,need)).stream().map(n->Map.of(
       "mission",n.mission().toString(),"requester",n.requester().toString(),"store",n.store().toString(),"item",n.item(),"category",n.category(),"quantity",n.quantity(),"expires",n.expires())).toList());

     if(g.accessProject!=null){
       var project=g.accessProject;group.put("engineering",Map.of("id",project.id().toString(),"total",project.entries().size(),
         "placed",project.count(EngineeringProject.State.PLACED),"pending",project.count(EngineeringProject.State.PENDING),
         "invalidated",project.count(EngineeringProject.State.INVALIDATED),"unconfirmed",project.count(EngineeringProject.State.UNCONFIRMED),"materials",project.materials(),"accepted",project.accepted()));
     }
     if(g.shelterProject!=null){
       var project=g.shelterProject;var plan=g.shelterPlan;
       group.put("shelter_access_known",List.of(plan.service(),plan.entrance(),plan.outside()).stream().allMatch(c->known(w,pos(c))&&known(w,pos(c).above())&&known(w,pos(c).below())));
       var observed=new HashMap<VoxelTerrain.Cell,String>();
       for(var entry:project.entries()){var cell=entry.work().cell();var q=pos(cell);if(g.level.hasChunkAt(q))observed.put(cell,id(g.level.getBlockState(q)));}
       var audit=project.audit(observed);
       var stands=new HashSet<VoxelTerrain.Cell>();
       for(var cell:List.of(plan.table(),plan.service(),plan.entrance(),plan.outside()))if(walkStand(w,pos(cell)))stands.add(cell);
       group.put("shelter_shell_and_access_observed",WorkshopShelter.shellAndAccessObserved(plan,project,observed,stands,g.standaloneShelter));
       group.put("shelter_design",plan.work().size()==10?"open_covered_bay":"roofed_work_shelter");
       group.put("shelter",Map.of("id",project.id().toString(),"total",project.entries().size(),"placed",project.count(EngineeringProject.State.PLACED),"intact",audit.intact(),"changed",audit.changed(),"unknown",audit.unknown(),"construction_observed",project.accepted(),"entrance",List.of(plan.entrance().x(),plan.entrance().y(),plan.entrance().z()),"access_observed",walkStand(w,pos(plan.service()))&&walkStand(w,pos(plan.entrance()))&&walkStand(w,pos(plan.outside()))));
     }
     var recentAnimals=new TreeMap<String,Integer>();var recentJuveniles=new TreeMap<String,Integer>();
     for(var animal:g.livestock.values())if(g.level.getGameTime()-animal.observedAt()<=200){
       recentAnimals.merge(animal.species(),1,Integer::sum);if(animal.juvenile())recentJuveniles.merge(animal.species(),1,Integer::sum);
     }
     group.put("recent_animal_sightings",recentAnimals);group.put("recent_juvenile_sightings",recentJuveniles);
     group.put("observed_sectors",g.observedMap.observedSectors());
     if(g.layout!=null){
       group.put("base_access_cells",g.layout.access().size());group.put("base_connected_cells",g.layout.connected().size());
       group.put("base_disconnected_roles",g.layout.disconnected().stream().sorted().toList());
       var service=new TreeMap<String,Object>();g.layout.service().forEach((role,c)->service.put(role,List.of(c.x(),c.y(),c.z())));group.put("base_service",service);
     }
     group.put("workload",CollectiveWorkAdvisor.workload(g.commitments.active().stream().map(SettlementCommitments.Mission::goal).toList()));
     group.put("confirmed_shared",g.confirmedShared);group.put("inbound_excess",g.inbound);group.put("committed_delivery_forecast",g.committedInbound);
     if(g.coverage!=null)group.put("coverage_targets",Map.of("basic",g.coverage.basic(),"iron",g.coverage.iron(),"armed",g.coverage.armed(),"survey",g.coverage.survey()));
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
     group.put("organization_dependencies",g.stock.dependencies());
     group.put("facility_plan",g.facilityPlan.snapshot().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->Map.of("role",e.getKey(),"site",List.of(e.getValue().getX(),e.getValue().getY(),e.getValue().getZ()),"registered",g.board.site(e.getKey()).filter(e.getValue()::equals).isPresent())).toList());
     group.put("districts",g.districts.snapshot(g.level.getGameTime()).stream().map(d->Map.of("id",d.id().toString(),"kind",d.kind().name(),"anchor",List.of(d.anchor().x(),d.anchor().y(),d.anchor().z()),"peripheral",d.peripheral(),"observed_at",d.observedAt())).toList());
     group.put("facilities",facilities);group.put("warehouses",stores);group.put("plots",plots);groups.add(group);
   }
   var data=Map.of("schema",1,"server_tick",serverTick,"actors",actors,"groups",groups);
   SkyLynMod.LOG.info("SKYLYN_STATE "+new com.google.gson.Gson().toJson(data));
 }
 String status(SkyLynMod.Actor a){var w=workers.get(a.getUUID());return w==null?"no production lease":"group="+w.group.id+" profile="+w.group.profile+" mission="+w.group.commitments.current(a.getUUID()).map(m->m.goal().key()+" "+m.progress()+"/"+m.goal().quantity()).orElse("guard")+" phase="+w.phase+" action="+a.visualAction()+" task="+(w.task==null?"none":w.task.id()+" "+w.task.offer().identity())+" observed="+w.resources.size()+" shared_observed="+w.group.resources.size()+" roads="+w.group.traffic.size()+" warehouses="+w.warehouses.size()+" aid="+(w.group.aidRequest==null?"none":w.group.aidRequest.state()+":"+w.group.aidRequest.remaining())+" farm="+w.group.farm.planted()+"/"+w.group.desiredPlots+" movement="+move.diagnostic(a)+" until="+w.expires;}
 private static boolean live(Worker w){var a=w.actor;var l=w.level;return !w.revoked&&a.autonomous&&a.isAlive()&&!a.isRemoved()&&!a.isPassenger()&&a.level()==l&&l.getEntity(a.getUUID())==a&&l.getGameTime()<=w.expires;}
 private static boolean inside(Worker w,BlockPos p){return Math.abs(p.getX()-w.home.getX())<=w.group.workRadius&&Math.abs(p.getZ()-w.home.getZ())<=w.group.workRadius&&p.getY()-w.home.getY()<=ABOVE&&w.home.getY()-p.getY()<=BELOW;}
 private static boolean insideSafe(Worker w,BlockPos p){return BoundarySafety.safe(c->inside(w,pos(c)),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()));}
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
 private static boolean clipKnown(Worker w,Vec3 end){
   var p=BlockPos.containing(end);var from=w.actor.blockPosition();
   if(!known(w,p)||!known(w,from)||w.actor.getEyePosition().distanceToSqr(end)>144)return false;
   for(int x=Math.min(from.getX(),p.getX())>>4;x<=(Math.max(from.getX(),p.getX())>>4);x++)
     for(int z=Math.min(from.getZ(),p.getZ())>>4;z<=(Math.max(from.getZ(),p.getZ())>>4);z++)
       if(!w.level.hasChunkAt(new BlockPos(x*16,p.getY(),z*16)))return false;
   return true;
 }
 /** Native sound notification, not a direct sensor of hidden entities.
  * Event position is transient: only coarse bearing/band survive in Worker. */
 void hear(ServerLevel level,Vec3 source,DirectionalPerception.SoundKind kind,float volume,UUID self){
   if(workers.isEmpty()||volume<=0||!level.getServer().isSameThread())return;
   long tick=level.getServer().getTickCount();
   if(acousticTick!=tick){acousticTick=tick;acousticBudget=SOUND_CHECKS_PER_TICK;acousticEvents=0;}
   if(acousticBudget<=0||acousticEvents++>=16)return;
   var list=List.copyOf(workers.values());int start=Math.floorMod(acousticCursor++,list.size());
   for(int n=0;n<Math.min(32,list.size())&&acousticBudget>0;n++){
     var w=list.get((start+n)%list.size());
     if(w.level!=level||Objects.equals(self,w.actor.getUUID())||!live(w))continue;
     Vec3 eye=w.actor.getEyePosition();var delta=source.subtract(eye);
     if(DirectionalPerception.hear(kind,delta.x,delta.y,delta.z,volume,false,level.getGameTime()).isEmpty())continue;
     if(!clipKnown(w,source))continue;
     acousticBudget--;
     var hit=level.clip(new ClipContext(eye,source,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,w.actor));
     boolean blocked=hit.getType()==HitResult.Type.BLOCK&&hit.getLocation().distanceToSqr(source)>0.25;
     var cue=DirectionalPerception.hear(kind,delta.x,delta.y,delta.z,volume,blocked,level.getGameTime()).orElse(null);
     if(cue==null)continue;
     w.heardSounds++;
     // A fresh hostile cue is not displaced by ordinary ambient noise.
     if(w.heard==null||!w.heard.fresh(level.getGameTime())||w.heard.kind()!=DirectionalPerception.SoundKind.HOSTILE||kind==DirectionalPerception.SoundKind.HOSTILE)w.heard=cue;
   }
 }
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
   targets(w).release(w.actor.getUUID());
   if(w.support!=null){
     w.support.abandon();
     if(w.support.remaining()>0||w.support.uncertain())report(w,"SUPPORT_RETAINED","support_id="+w.support.id()+" base="+w.support.base().toShortString()+" blocks="+w.support.remaining()+" uncertain="+w.support.uncertain()+" reason="+w.support.failure()+" no_automatic_replay=true");
     w.support=null;
   }
   move.stop(w.actor);mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());pickup.stop(w.actor);production.stop(w.actor);combat.stop(w.actor);smelt.stop(w.actor);reportProcess(w,w.movementProcess);reportProcess(w,w.pickupProcess);reportProcess(w,w.miningProcess);w.movementProcess=null;w.movementDestination=null;w.pickupProcess=null;w.miningProcess=null;w.reportedProcesses.clear();}
 /** Experimental keep-inventory respawn: cancel a lethal event only after finding a safe
  * original spawn-area cell. No replacement entity, copied inventory or fresh lease. */
 boolean respawn(SkyLynMod.Actor a,String cause){
   var old=workers.get(a.getUUID());
   if(old==null||old.group.cx0||!a.autonomous||a.isRemoved()||a.isPassenger()||a.level()!=old.level||old.level.getGameTime()>old.expires)return false;
   var level=old.level;BlockPos dest=null;
   var spawn=level.getSharedSpawnPos();
   if(technology(old))TechChainTrace.emit(a,"DEATH",null,"cause",String.valueOf(cause));
   report(old,"ACTOR_DEATH","cause="+cause+" health="+a.getHealth()+" hunger="+a.hunger+" respawn_anchor="+spawn.toShortString());
   outer:for(int radius=0;radius<=8;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
     if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
     for(int dy:new int[]{0,1,-1,2,-2,3,-3}){
       var p=spawn.offset(dx,dy,dz);
       if(!known(old,p)||!known(old,p.above())||!known(old,p.below())||!MoveSession.stand(level,p)||TemporarySupportSession.protects(level,p.below())||TemporarySupportSession.foreignColumn(level,p,a.getUUID()))continue;
       var box=a.getBoundingBox().move(p.getX()+.5-a.getX(),p.getY()-a.getY(),p.getZ()+.5-a.getZ());
       if(!level.noCollision(a,box)||!level.getEntities(a,box.inflate(.1)).isEmpty())continue;
       dest=p.immutable();break outer;
     }
   }
   if(dest==null){
     // Do not discard inventory or teleport into an unsafe spawn. Retain the
     // actor on a safe original home cell if the shared spawn is unavailable.
     fallback:for(int radius=0;radius<=4;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
       if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
       for(int dy:new int[]{0,1,-1,2,-2,3,-3}){
         var p=old.home.offset(dx,dy,dz);
         if(!known(old,p)||!known(old,p.above())||!known(old,p.below())||!MoveSession.stand(level,p)
            ||TemporarySupportSession.protects(level,p.below())||TemporarySupportSession.foreignColumn(level,p,a.getUUID()))continue;
         var box=a.getBoundingBox().move(p.getX()+.5-a.getX(),p.getY()-a.getY(),p.getZ()+.5-a.getZ());
         if(!level.noCollision(a,box)||!level.getEntities(a,box.inflate(.1)).isEmpty())continue;
         dest=p.immutable();break fallback;
       }
     }
     if(dest==null){report(old,"RESPAWN_BLOCKED","no safe loaded spawn/home cell; normal death");return false;}
     report(old,"RESPAWN_FALLBACK","reason=shared_spawn_unavailable site="+dest.toShortString());
   }
   var before=a.inventory().stage();var equipment=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
   for(var slot:EquipmentSlot.values())equipment.put(slot,a.getItemBySlot(slot).copy());
   long expiry=old.expires;
   revoke(a,"EXPERIMENTAL_RESPAWN"); // all previous reservations, action handles and missions are released
   facilityTaskHistory.put(old.group.id,old.group.facilityTasks);
   a.setHealth(a.getMaxHealth());a.hunger=20;a.hungerTicks=0;a.setRemainingFireTicks(0);a.fallDistance=0;
   a.setDeltaMovement(Vec3.ZERO);a.moveTo(dest.getX()+.5,dest.getY(),dest.getZ()+.5,a.getYRot(),0);
   boolean restored=grant(a,old.group,old.home,true);
   if(restored)workers.get(a.getUUID()).expires=expiry;
   boolean inventoryEqual=StorageExecution.same(before,a.inventory().stage());
   boolean equipmentEqual=equipment.entrySet().stream().allMatch(e->ItemStack.matches(e.getValue(),a.getItemBySlot(e.getKey())));
   var receipt=new LinkedHashMap<String,Object>();
   receipt.put("actor",a.getUUID().toString());receipt.put("group",old.group.id.toString());receipt.put("server_tick",level.getServer().getTickCount());
   receipt.put("home",List.of(old.home.getX(),old.home.getY(),old.home.getZ()));receipt.put("site",List.of(dest.getX(),dest.getY(),dest.getZ()));
   receipt.put("old_generation",old.interactionGeneration.toString());receipt.put("new_generation",restored?workers.get(a.getUUID()).interactionGeneration.toString():"none");receipt.put("lease_restored",restored);receipt.put("inventory_equal",inventoryEqual);receipt.put("equipment_equal",equipmentEqual);
   receipt.put("expiry_unchanged",restored&&workers.get(a.getUUID()).expires==expiry);
   receipt.put("health",a.getHealth());receipt.put("hunger",a.hunger);receipt.put("cause",cause);
   receipt.put("world_spawn",List.of(spawn.getX(),spawn.getY(),spawn.getZ()));receipt.put("death_counted",true);
   SkyLynMod.LOG.info("SKYLYN_RESPAWN "+new com.google.gson.Gson().toJson(receipt));
   if(!inventoryEqual||!equipmentEqual){SkyLynMod.LOG.warn("SKYLYN_RESPAWN_UNCONFIRMED actor="+a.getUUID());if(restored)revoke(a);}
   return true;
 }
 void revoke(SkyLynMod.Actor a){revoke(a,"CONTROL_REVOKED");}
 private void revoke(SkyLynMod.Actor a,String reason){
   var w=workers.get(a.getUUID());if(w==null)return;
   if(live(w))observeAssets(w);
   if(w.forestryBinding!=null){
     settleForestryBeforeClose(w);
     closeForestryJournal(w,false,reason);
   }
   workers.remove(a.getUUID());w.revoked=true;a.autonomous=false;
   report(w,"ACTOR_CONTROL_LOST","generation="+w.interactionGeneration+" epoch="+w.interactionEpoch+" reason="+reason);
   w.group.knowledge.remove(a.getUUID(),w.interactionGeneration);move.clearBoundary(a);
   if(w.task!=null&&w.selected!=null){
     if(w.phase.equals("COMBAT")&&w.selected.offer().kind()==WorkDirector.Kind.DEFEND)recordCombatTerminal(w);
     researchEnd(w,false,"LEASE_REVOKED");
     report(w,"TASK_BLOCKED","LEASE_REVOKED kind="+w.selected.offer().kind()+" target="+w.selected.offer().target());
     if(w.intent!=null&&w.taskMission!=null&&w.intent.feedback(w.task.id(),MissionIntent.Feedback.INTERRUPTED,reason,w.level.getGameTime()))
       report(w,"L3_INTENT_FEEDBACK","intent="+w.intent.id()+" mission_ref="+w.taskMission+" lease="+w.task.id()+" feedback=INTERRUPTED state="+w.intent.state());
   }
   if(w.actor.recoveryCheckpoint==null||w.actor.recoveryCheckpoint.cargo()!=RecoveryRecord.CargoState.UNKNOWN)captureRecovery(w,false);
   if(w.group.heat!=null&&w.group.heat.work().actor().equals(a.getUUID())){var h=w.group.heat;h.work().abandon();w.group.heat=null;deferHeatSite(w,h.site(),"LEASE_LOST");report(w,"HEAT_ABANDONED","batch="+h.work().id()+" native contents retained");}
   cancelAid(w,"production lease lost");cancelRelay(w,"production lease lost");closeMission(w,SettlementCommitments.State.REVOKED,reason);w.group.commitments.workPool().forget(a.getUUID());if(w.adviceFuture!=null)w.adviceFuture.cancel(true);if(w.aidFuture!=null)w.aidFuture.cancel(true);w.group.stock.releaseActor(a.getUUID());halt(w);w.group.board.releaseActor(a.getUUID());a.clearPresentation(a.visualAction());ledger.current(a.getUUID()).ifPresent(ledger::finish);w.task=null;a.autonomous=false;
   boolean dormant=workers.values().stream().noneMatch(x->x.group==w.group);
   if(dormant)w.group.stock.releaseAllForDormancy();
   boolean recorded=archiveGroup(w);
   if(dormant&&recorded&&w.group.sponsor!=null)facilityTaskHistory.remove(w.group.id,w.group.facilityTasks);
   report(w,"REVOKED","reason="+reason+" dormant="+dormant+" archive_recorded="+recorded+" generation="+w.interactionGeneration);
 }
 void close(){for(var w:List.copyOf(workers.values()))revoke(w.actor,"SERVER_STOP");TemporarySupportSession.clearReservations();organization.close();memory.close();}
 /** Run before all native jobs each tick, so stale authority cannot submit. */
 void beforeTick(){
   for(var w:List.copyOf(workers.values())){
     if(!live(w)){revoke(w.actor,"NATIVE_CONTROL_OR_LEASE_LOST");continue;}
     if(w.group.cx0&&w.group.facilityTasks.current("table").filter(t->t.state()==FacilityCommitment.State.ACCEPTED).isPresent()){
       var site=w.group.facilityPlan.site("table").orElse(null);
       boolean visible=site!=null&&known(w,site)&&sight(w,site,false)&&land(w,site);
       String block=visible?id(w.level.getBlockState(site)):"unknown";
       int held=count(CraftBackend.plainStock(w.actor.inventory().stage()),TablePlacementPort.ITEM);
       boolean registered=site!=null&&w.group.board.site("table").filter(site::equals).isPresent();
       report(w,w.group.cx5?"CX5_FINAL_OBSERVATION":w.group.cx4?"CX4_FINAL_OBSERVATION":"CX0_FINAL_OBSERVATION","org_task="+w.group.facilityTasks.current("table").orElseThrow().id()+" site="+(site==null?"none":site.toShortString())+" block="+block+" held="+held+" registered="+registered+" elapsed="+(w.level.getGameTime()-(w.expires-LEASE)));
       revoke(w.actor);continue;
     }
     if(w.group.cx0&&w.level.getGameTime()>=w.expires-LEASE+(w.group.cx5?2400:1200)){
       report(w,w.group.cx5?"CX5_TIMEOUT":w.group.cx4?"CX4_TIMEOUT":"CX0_TIMEOUT","site="+w.group.facilityPlan.site("table").map(BlockPos::toShortString).orElse("none"));
       revoke(w.actor);continue;
     }
     if(!inside(w,w.actor.blockPosition())){
       report(w,"CONTROL_BOUNDARY_LOST","home="+w.home.toShortString()+" radius="+w.group.workRadius+" actual="+w.actor.blockPosition().toShortString()+" phase="+w.phase+" "+move.boundaryTrace(w.actor));
       revoke(w.actor,"WORK_BOUNDARY_LOST");continue;
     }
     if(w.group.irrigationWindow!=null&&!w.group.irrigationWindow.live(w.level.getGameTime()))clearIrrigationOpportunity(w,"hard_expiry");
     if(w.task!=null&&w.taskMission!=null&&!processLive(w)){
       var current=w.group.commitments.current(w.actor.getUUID()).orElse(null);
       String cause=current==null||!current.id().equals(w.taskMission)?"MISSION_BINDING_LOST":objectiveStatus(w,current.goal());
       if(cause.equals("CURRENT"))cause="EXECUTION_BINDING_OR_ADMISSION";
       report(w,"EXECUTION_INVALIDATED","group="+w.group.id+" revision="+w.group.portfolioRevision+" mission_ref="+w.taskMission+" cause="+cause+" goal="+(current==null?"none":current.goal().key()));
       finish(w,false,"INTENT_AUTHORITY_CHANGED");continue;
     }
     if(w.task!=null&&w.selected!=null&&irrigation(w.selected)&&!irrigationOpportunityLive(w)){
       finish(w,false,"PREEMPTED_BY_OPPORTUNITY_EXPIRED");continue;
     }
     if(w.task!=null&&w.taskMission!=null){
       var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
       if(active!=null&&obsoletePreparation(w,active)){retireObsoletePreparation(w,active);continue;}
     }
     if(w.task!=null&&w.support!=null&&w.support.state()==TemporarySupportSession.State.READY&&!w.support.readySafe()){
       finish(w,false,"SUPPORT_CHANGED_BEFORE_ACTION");continue;
     }
     if(w.task!=null&&w.phase.equals("EXPEDITION")&&districtTrip(w.selected)&&w.level.getGameTime()%10==0){
       var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
       if(mission==null||!districtDestinationLive(w,mission.goal(),w.selected)){
         report(w,"DISTRICT_TRIP_RESULT","lead="+w.selected.offer().target()+" result=DESTINATION_CHANGED");releaseFarmContinuation(w);finish(w,false,"DISTRICT_DESTINATION_CHANGED");continue;
       }
     }
     if(w.task!=null&&w.phase.equals("EXPEDITION")&&(!processLive(w)||!known(w,w.selected.pos())||!walkStand(w,w.selected.pos())||HumanProtection.protectedNear(w.level,w.selected.pos())||w.group.context.guarded(contextPos(w.selected.pos())))){
       report(w,districtTrip(w.selected)?"DISTRICT_TRIP_RESULT":"EXPEDITION_RESULT","lead="+w.selected.offer().target()+" result=REVOKED_OR_CHANGED");releaseFarmContinuation(w);finish(w,false,"EXPEDITION_CONDITION_CHANGED");continue;
     }
     if(w.task!=null&&w.phase.equals("RESOURCE_RETURN")&&(w.routeTo==null||!returnStand(w,w.routeTo))){
       var next=w.routeTo;
       if(w.returnJourney!=null&&w.routeFrom!=null&&w.routeFrom.equals(w.actor.blockPosition())&&processLive(w)){
         move.stop(w.actor);reportProcess(w,w.movementProcess);w.movementProcess=null;w.movementDestination=null;
         w.returnJourney.rejectPending();
         if(returnLeg(w)||next!=null&&(fillReturnGap(w,next)||startEscapeClearance(w,next)))continue;
       }
       report(w,"RESOURCE_RETURN_RESULT","status=BLOCKED reason=WAYPOINT_CHANGED legs="+(w.returnJourney==null?0:w.returnJourney.legs()));
       finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");continue;
     }
     if(w.task!=null&&w.selected.offer().kind()==WorkDirector.Kind.DEFEND&&w.selected.enemy()!=null&&w.selected.enemy().isAlive()&&!inside(w,w.selected.enemy().blockPosition())){
       finish(w,false,"THREAT_LEFT_SCOPE");continue;
     }
     if(w.task!=null&&w.selected!=null&&mineTask(w.selected)&&w.phase.equals("MINING")&&w.miningProcess!=null&&w.miningProcess.running()){
       var project=w.group.mineSite;
       if(!mineCandidateMatches(project,w.selected)||!processLive(w)
         ||!mineCellSafe(w,w.selected.pos(),pos(project.service()))){finish(w,false,"MINE_PROJECT_CONDITION_CHANGED");continue;}
     }
     if(w.task!=null&&w.harvestProcess!=null&&w.phase.equals("MINING")&&(!processLive(w)||w.activeResourcePos==null||!resourceSurfaceSafe(w,w.activeResourcePos))){
       finish(w,false,"RESOURCE_PROCESS_AUTHORITY_LOST");continue;
     }
     if(w.task!=null&&w.activeResourcePos!=null&&(w.phase.equals("MINING")||w.phase.equals("RESOURCE_APPROACH")||w.phase.equals("SUPPORT_ASCEND"))
       &&!(w.selected!=null&&mineTask(w.selected)&&w.phase.equals("MINING")&&w.miningProcess!=null&&w.miningProcess.snapshot().state()==CapabilityProcess.State.OBSERVED)
       &&(!land(w,w.activeResourcePos)||!resourceSurfaceSafe(w,w.activeResourcePos))){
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
     if(w.group.heat!=null&&w.group.heat.work().actor().equals(w.actor.getUUID())){var h=w.group.heat;h.work().expire(w.level.getGameTime());if(h.work().state()==HeatWork.State.ABANDONED||!land(w,h.pos())||!w.group.board.site("furnace").filter(h.pos()::equals).isPresent()){h.work().abandon();w.group.heat=null;deferHeatSite(w,h.site(),"EXPIRED_OR_AUTHORITY_LOST");if(w.localPlan!=null&&w.localPlan.waitingHeat(h.work().id()))w.localPlan=null;
       report(w,"HEAT_ABANDONED","batch="+h.work().id()+" expired or authorization lost; native contents retained");}}
     var p=w.actor.blockPosition().immutable();
     if(!p.equals(w.last)&&w.actor.onGround()){
       if(w.traffic.size()<4096||w.traffic.containsKey(p))w.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       if(w.group.traffic.size()<4096||w.group.traffic.containsKey(p))w.group.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       if(w.last!=null&&w.support==null&&walkStand(w,w.last)&&walkStand(w,p)
          &&!TemporarySupportSession.protects(w.level,w.last.below())&&!TemporarySupportSession.protects(w.level,p.below())
          &&Math.abs(w.last.getX()-p.getX())+Math.abs(w.last.getZ()-p.getZ())==1&&Math.abs(w.last.getY()-p.getY())<=1){
         w.group.travel.traveled(w.last,p,w.level.getGameTime());
         if(TemporarySupportSession.material(w.level.getBlockState(p.below())))
           w.group.engineering.roadUse(resourceCell(p.below()),w.actor.getUUID(),w.level.getGameTime()).ifPresent(asset->
             report(w,"ENGINEERING_ROAD_USER","asset="+asset+" physical_transition=true saved_ticks=unknown"));
       }
       w.group.frontier.arrived(p, w.level.getGameTime());if(w.actor.onGround())w.group.observedMap.stand(resourceCell(p),w.level.getGameTime(),true);remember(w,WorldMemory.Kind.VISIT,p,"walked");w.last=p;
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
     if(w.actor.onGround()&&ReturnJourney.near(resourceCell(w.home),resourceCell(w.actor.blockPosition())))w.group.distress.clear(w.actor.getUUID());
     try{
       if(w.actor.hunger==0&&now-w.lastStarve>=80){
          w.lastStarve=now;
          float damage=SurvivalVitals.starvationDamage(w.actor.hunger,w.actor.getHealth());
          if(damage>0)w.actor.hurt(w.level.damageSources().starve(),damage);
          if(!live(w))continue;
        }
       // Stagger threat sensing (up to four ticks) instead of one actor every N ticks.
       if(now-w.lastThreatCheck>=4&&(Math.floorMod(w.actor.getUUID().hashCode(),4)==Math.floorMod(now,4)||now-w.lastThreatCheck>=8)){
         w.cachedThreat=threat(w);w.lastThreatCheck=now;
       }
       var threat=w.cachedThreat;
       if(threat!=null&&(!threat.isAlive()||w.actor.distanceToSqr(threat)>64||!w.actor.hasLineOfSight(threat)))threat=w.cachedThreat=null;
       if(threat==null&&SurvivalVitals.mayRegenerate(w.actor.hunger,w.actor.getHealth(),w.actor.getMaxHealth(),
           w.level.getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION))&&now-w.lastHeal>=80){
          w.lastHeal=now;w.actor.hunger--;w.actor.heal(1.0f);
        }
       if(threat!=null&&w.task!=null&&w.selected.offer().kind()!=WorkDirector.Kind.DEFEND&&w.selected.offer().kind()!=WorkDirector.Kind.EVADE)
         finish(w,false,"PREEMPTED_BY_THREAT");
       if(threat==null&&w.task!=null&&w.actor.hunger<=7&&w.selected.offer().kind()!=WorkDirector.Kind.EAT&&w.selected.offer().kind()!=WorkDirector.Kind.DEFEND&&w.selected.offer().kind()!=WorkDirector.Kind.EVADE&&nutritionCapability.choose(w.actor,w.level,16).isPresent())
         finish(w,false,"PREEMPTED_BY_NUTRITION");
       if(w.task!=null)advance(w);
       if(live(w)&&now-w.lastAssetAt>=20&&(Math.floorMod(w.actor.getUUID().hashCode(),20)==Math.floorMod(now,20)||now-w.lastAssetAt>=40))observeAssets(w);
       if(now-w.lastHeartbeat>=100){w.lastHeartbeat=now;report(w,"OBSERVE","phase="+w.phase+" action="+w.actor.visualAction()+" movement="+move.diagnostic(w.actor)+" hunger="+w.actor.hunger+" hp="+w.actor.getHealth()+" ground="+w.actor.onGround()+" water="+w.actor.isInWater()+" resources="+w.resources.size()+" shared_resources="+w.group.resources.size()+" map_cells="+w.group.observedMap.size()+" production="+production.status(w.actor)+" pickup="+pickup.status(w.actor));}
     }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else report(w,"ERROR",ex.getClass().getSimpleName());}
   }
   progressNs+=System.nanoTime()-phaseStart;phaseStart=System.nanoTime();
   // Fixed global sensing budget, near-first. Never perform a full volume scan per actor in one tick.
   for(var w:observations.slice(ws,2))if(live(w))try{observe(w);}catch(RuntimeException ex){report(w,"OBSERVE_ERROR",ex.getClass().getSimpleName());}
   observationNs+=System.nanoTime()-phaseStart;phaseStart=System.nanoTime();
   var ready=ws.stream().filter(w->live(w)&&w.task==null&&w.actor.onGround()&&!w.actor.isInWater()&&(w.cachedThreat!=null&&w.level.getGameTime()-w.lastDecision>=5||w.level.getGameTime()>=w.nextDecision)).toList();
   // A separate urgent slot does not starve routine decisions.
   var urgentNow=urgent.slice(ready.stream().filter(w->w.cachedThreat!=null).toList(),1);
   var admitted=new ArrayList<Worker>(urgentNow);
   var routine=ready.stream().filter(w->!urgentNow.contains(w)).toList();
   var order=IdleWorkAdvisor.oldest(routine.stream().map(w->new IdleWorkAdvisor.Ready(w.actor.getUUID(),w.lastDecision)).toList(),2);
   for(var id:order)for(var w:routine)if(w.actor.getUUID().equals(id)){admitted.add(w);break;}
   for(var w:admitted)try{
     w.lastDecision=w.level.getGameTime();choose(w,w.cachedThreat);if(w.task==null)w.nextDecision=w.level.getGameTime()+5;
   }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else{w.nextDecision=w.level.getGameTime()+10;report(w,"ERROR",ex.getClass().getSimpleName());}}
   decisionNs+=System.nanoTime()-phaseStart;
   for(var w:ws)if(live(w)){
     long now=w.level.getGameTime();
     var reason=w.task!=null?IdleWorkAdvisor.Reason.ACTIVE_TASK:!w.actor.onGround()||w.actor.isInWater()?IdleWorkAdvisor.Reason.UNSUPPORTED_STANCE:w.idleReason;
     w.workTicks.merge(reason,1L,Long::sum);
     if(technology(w)&&TechChainTrace.enabled()){
       var h=w.group.heat;
       if(h!=null&&h.work().actor().equals(w.actor.getUUID())&&known(w,h.pos())&&w.level.getBlockEntity(h.pos())==h.facility()){
         var slots=TechChainTrace.furnace(h.facility());
         if(!h.work().id().equals(w.techHeatBatch)||!slots.equals(w.techHeatSlots)){
           TechChainTrace.emit(w.actor,"HEAT_SLOTS",null,"batch",h.work().id().toString(),"site",TechChainTrace.site(h.pos()),"slots",slots);
           w.techHeatBatch=h.work().id();w.techHeatSlots=slots;
         }
       }
       TechChainTrace.emit(w.actor,"SAMPLE",null,"group",w.group.id.toString());
     }
     if(w.task!=null)w.idleSince=-1;else if(w.idleSince<0)w.idleSince=now;
     if(now-w.lastIdleReport>=100){
       w.lastIdleReport=now;
       report(w,"WORK_TIME","group="+w.group.id+" state="+reason+" idle_age="+(w.idleSince<0?0:now-w.idleSince)+" ticks="+new TreeMap<>(w.workTicks));
     }
   }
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
     if(known(w,q)&&w.level.getBlockState(q).is(BlockTags.LEAVES)&&sight(w,q,false)){
       var leaf=w.level.getBlockState(q);
       if(leaf.hasProperty(LeavesBlock.PERSISTENT)&&!leaf.getValue(LeavesBlock.PERSISTENT))return true;
     }
   }return false;
 }
 private static String resource(Worker w,BlockPos p,BlockState s){
   if(s.hasBlockEntity()||!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft"))return null;
   if(s.is(BlockTags.LOGS)){
     String key=id(s);long now=w.level.getGameTime();
     if(w.group.forest.known(resourceCell(p),key,now))return key;
     if(naturalLog(w,p)){w.group.forest.canopy(resourceCell(p),key,now);return key;}
     return null;
   }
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
    for(int i=0;i<Math.min(3,hints.size());i++){
      var h=hints.get(Math.floorMod(w.memoryCursor++,hints.size()));var p=blockPos(h.pos());
      if(!result.contains(p))result.add(p);
    }
    var historical=w.group.observedMap.historicalNear(resourceCell(origin),now,32);
    if(!historical.isEmpty()){
      var h=historical.get(Math.floorMod(w.memoryCursor++,historical.size()));var p=pos(h.cell());
      if(known(w,p)&&!result.contains(p))result.add(p);
    }
    return result;
  }
  private void contextFact(Worker w,BlockPos p,ContextJournal.Signal signal,long now){
    remember(w,WorldMemory.Kind.CONTEXT,p,signal.name());
   if(w.group.context.observe(new ContextJournal.Fact(contextPos(p),signal,w.actor.getUUID(),now))&&signal!=ContextJournal.Signal.EXPOSED_STONE&&signal!=ContextJournal.Signal.DARK_AIR)
     report(w,"CONTEXT_OBSERVED","signal="+signal+" site="+p.toShortString()+" observation_only=true");
 }
 /** Registered identity is scoped to this group; negative observations are not authority. */
 private HeatSiteRetry.Site<BlockPos> heatSite(Worker w,BlockPos p){
   return p!=null&&w.group.furnaceToken!=null&&w.group.board.site("furnace").filter(p::equals).isPresent()
     ?new HeatSiteRetry.Site<>(p.immutable(),w.group.furnaceToken):null;
 }
 private boolean furnaceAvailable(Worker w){
   var p=w.furnace;
   return p!=null&&!w.group.uncertainHeatSites.contains(p)&&w.group.heat==null&&!smelt.reserved(w.actor,p)
     &&w.group.heatRetry.mayRetry(heatSite(w,p),w.level.getGameTime());
 }
 private void deferHeatSite(Worker w,HeatSiteRetry.Site<BlockPos> site,String reason){
   if(site==null||!site.equals(heatSite(w,site.position())))return;
   long now=w.level.getGameTime();
   if(!w.group.heatRetry.mayRetry(site,now))return;
   long retry=w.group.heatRetry.defer(site,now);w.group.planDirty=true;
   report(w,"HEAT_SITE_DEFERRED","site="+site.position().toShortString()+" generation="+site.generation()+" reason="+reason+" retry_at="+retry+" native_contents_retained=true");
 }
 /** Only fresh, authorized, reachable inspection may restore a deferred site early in a decision.
  * An out-of-reach site may be attempted again after the window, with native checks at submission. */
 private void reviewHeatSite(Worker w){
   var p=w.furnace;var site=heatSite(w,p);
   if(!w.group.heatRetry.tracked(site)||!furnaceAvailable(w)||!live(w)||!ledger.free(claim(w,p))
      ||!furnaceAuthorized(w,p))return;
   var exact=FurnaceBackend.access(w.actor,p);
   if(exact==null)return;
   if(NativeHeat.slotsEmpty(exact)){
     if(w.group.heatRetry.verifiedAvailable(site)){w.group.planDirty=true;
       report(w,"HEAT_SITE_AVAILABLE","site="+p.toShortString()+" generation="+site.generation()+" slots_empty=true production_credit=0");}
   }else deferHeatSite(w,site,"OBSERVED_OCCUPIED");
 }
 private boolean furnaceAuthorized(Worker w,BlockPos p){
   if(w.group.uncertainHeatSites.contains(p)||!land(w,p)||!w.group.board.site("furnace").filter(p::equals).isPresent()||!w.level.getBlockState(p).is(Blocks.FURNACE))return false;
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
   if(w.surveyEvidence!=null){
     w.surveyEvidence.observe(topic,Long.toString(p.asLong()),novel);
     if(novel&&Boolean.getBoolean("skylyn.research.snapshot")&&topic!=SurveyEvidence.Topic.WATER)
       report(w,"SURVEY_RESOURCE_DISCOVERY","topic="+topic+" site="+p.asLong()+" sector="+ObservedWorldMap.surveySector(resourceCell(p))
         +" focus="+w.surveyEvidence.focus()+" observed=true production_credit=0");
   }
 }
 private String surveyFocus(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m!=null){
     var g=m.goal();
     if(g.purpose()==Purpose.SURVEY)return groupSurveyFocus(w);
     if(g.purpose()==Purpose.CULTIVATE)return "cultivate";
     if(g.purpose()==Purpose.SUPPLY&&Set.of("materials","minerals","food").contains(g.subject()))return g.subject();
     if(g.purpose()==Purpose.FACILITY)return g.subject().equals("furnace")?"minerals":"materials";
     if(g.purpose()==Purpose.EQUIP){
       String kind=tripKind(g);
       return kind==null?"materials":kind.equals("iron")?"minerals":kind;
     }
   }
   if(w.group.farm.planted()<w.group.desiredPlots&&w.group.heldSeeds+w.group.sharedSeeds==0)return "cultivate";
   if(w.group.materialNeed>0&&w.group.resources.values().stream().noneMatch(x->x.state().is(BlockTags.LOGS)))return "materials";
   if(w.group.mineralNeed>0)return "minerals";
   if(w.group.foodNeed>0)return "food";
   return "frontier";
 }
 private String groupSurveyFocus(Worker w){
   var g=w.group;if(g.profile==DelegationProfile.EXPLORATION)return "frontier";long now=w.level.getGameTime();
   if(technology(w)){
     if(heldNutrition(w,w.actor.inventory().stage())<nutritionNeed(w.actor.hunger,8))return "food";
     return switch(technologyStage(w)){case TABLE,WOOD->"materials";case STONE,FURNACE,IRON->"minerals";case COMPLETE->"frontier";};
   }
   // Only choose the focus of an existing survey, never interrupt a mission or grant travel authority.
   if(FoodSecurityAdvisor.urgentSurveyFood(w.actor.hunger,g.foodNeed,
       ()->g.resources.values().stream().anyMatch(x->x.state().is(Blocks.SWEET_BERRY_BUSH)&&now>=x.at()&&now-x.at()<=400),
       ()->heldNutrition(w,w.actor.inventory().stage()),g.profile==DelegationProfile.FULL&&!g.cx0?12:7))return "food";
   if(g.materialNeed>0&&g.resources.values().stream().noneMatch(x->x.state().is(BlockTags.LOGS)&&now>=x.at()&&now-x.at()<=400))return "materials";
   if(g.farm.planted()<g.desiredPlots&&g.heldSeeds+g.sharedSeeds==0&&g.seeds.values().stream().noneMatch(at->now>=at&&now-at<=400))return "cultivate";
   if(g.foodNeed>0&&g.resources.values().stream().noneMatch(x->x.state().is(Blocks.SWEET_BERRY_BUSH)&&now>=x.at()&&now-x.at()<=400)
       &&(w.actor.hunger<12||g.farm.planted()==0&&g.desiredPlots==0))return "food";
   if(g.mineralNeed>0&&g.resources.values().stream().noneMatch(x->MiningResources.mineral(x.state())!=null&&now>=x.at()&&now-x.at()<=400))return "minerals";
   if(g.foodNeed>0&&g.resources.values().stream().noneMatch(x->x.state().is(Blocks.SWEET_BERRY_BUSH)&&now>=x.at()&&now-x.at()<=400))return "food";
   return "frontier";
 }
 /** Half of the existing map probes near the base are used for dense local footprint
  * observations. Remaining probes keep looking outward. No loaded-chunk map import. */
 private BlockPos mapProbe(Worker w,BlockPos origin,int index){
   var g=w.group;var center=g.baseSite==null?g.anchor:g.baseSite;
   if(center!=null&&origin.distSqr(center)<=100&&index<4){
     if(index<2&&g.baseSite!=null&&!g.cx0){
       var candidates=EngineeringTemplates.probes(resourceCell(center),g.baseTemplate);
       if(!candidates.isEmpty())return pos(candidates.get(Math.floorMod(g.templateProbe++,candidates.size())));
     }
     int q=Math.floorMod(g.layoutProbe++,15*15*3);
     int dx=q%15-7,dz=q/15%15-7,dy=q/225==0?0:q/225==1?-1:1;
     return center.offset(dx,dy,dz);
   }
   return origin.offset(SCOUT_OFFSETS.get(Math.floorMod(w.mapProbeCursor++,SCOUT_OFFSETS.size())));
 }
 private void observeDistrict(Worker w,BlockPos source,BlockPos station,String kind,long now){
   var g=w.group;if(g.baseSite==null||source.distSqr(g.baseSite)<=144||station.distSqr(g.baseSite)<=100)return;
   g.districts.observe(ProductionDistricts.resourceKind(kind),resourceCell(station),now).ifPresent(d->
     report(w,"L2_DISTRICT","kind="+d.kind()+" id="+d.id()+" anchor="+station.toShortString()+" source="+source.toShortString()+" evidence=observed_work_area"));
 }
 private record ViewSample(BlockPos pos,boolean surface){}
 private static DirectionalPerception.Surface visualType(BlockState st){
   if(st.isAir())return DirectionalPerception.Surface.AIR;
   if(st.is(BlockTags.LOGS))return DirectionalPerception.Surface.TRUNK;
   if(st.is(BlockTags.LEAVES))return DirectionalPerception.Surface.CANOPY;
   if(st.is(Blocks.WATER))return DirectionalPerception.Surface.WATER;
   if(st.is(Blocks.SHORT_GRASS))return DirectionalPerception.Surface.SEED;
   if(st.is(Blocks.SWEET_BERRY_BUSH))return DirectionalPerception.Surface.FOOD;
   String mineral=MiningResources.mineral(st);
   if(mineral!=null)return mineral.contains("cobble")?DirectionalPerception.Surface.ROCK:DirectionalPerception.Surface.ORE;
   if(st.is(Blocks.STONE)||st.is(Blocks.DEEPSLATE))return DirectionalPerception.Surface.ROCK;
   if(st.is(Blocks.DIRT)||st.is(Blocks.GRASS_BLOCK))return DirectionalPerception.Surface.SOIL;
   if(st.is(BlockTags.PLANKS)||st.is(Blocks.CHEST)||st.is(Blocks.CRAFTING_TABLE)||st.is(Blocks.FURNACE)||st.getBlock() instanceof DoorBlock)return DirectionalPerception.Surface.STRUCTURE;
   return DirectionalPerception.Surface.OTHER;
 }
 /** Active head orientation only when no native action owns the look, or
  * while sampling an ordinary survey. Never moves or changes the mission. */
 private DirectionalPerception.Aim visualAim(Worker w,List<BlockPos> memory,long now){
   var a=w.actor;var actual=new DirectionalPerception.Aim(a.getYHeadRot(),a.getXRot());
   if(w.task!=null&&!w.phase.equals("SURVEY_SAMPLE"))return actual;
   // Passive sampling follows the actual head; it does not own animation.
   if(now-w.lastAttentionTurn<(w.phase.equals("SURVEY_SAMPLE")?8:60)||!a.onGround())return actual;
   var eye=a.getEyePosition();
   DirectionalPerception.Aim desired=null;
   if(w.heard!=null&&w.heard.fresh(now)&&w.heard.tick()>w.lastHearingLook&&w.heard.kind()==DirectionalPerception.SoundKind.HOSTILE){
     desired=new DirectionalPerception.Aim(w.heard.yaw(),0);w.lastHearingLook=w.heard.tick();
   }else if(w.task!=null&&w.phase.equals("SURVEY_SAMPLE")&&w.selected!=null&&w.selected.pos()!=null){
     var d=Vec3.atCenterOf(w.selected.pos()).subtract(eye);
     if(d.horizontalDistanceSqr()>4)desired=DirectionalPerception.toward(d.x,d.y,d.z);
     else desired=new DirectionalPerception.Aim(actual.yaw()+45,0);
   }else if(!memory.isEmpty()){
     var d=Vec3.atCenterOf(memory.get(0)).subtract(eye);desired=DirectionalPerception.toward(d.x,d.y,d.z);
   }
   if(desired!=null&&Math.abs(DirectionalPerception.wrap(desired.yaw()-actual.yaw()))>15){
     var aim=DirectionalPerception.turn(actual,desired);var direction=DirectionalPerception.direction(aim.yaw(),aim.pitch());
     a.getLookControl().setLookAt(eye.x+direction.x()*6,eye.y+direction.y()*6,eye.z+direction.z()*6,10,10);
     w.lastAttentionTurn=now;
   }
   return actual;
 }
 private List<ViewSample> view(Worker w,List<BlockPos> memory,long now){
   var eye=w.actor.getEyePosition();var aim=visualAim(w,memory,now);
   var samples=new LinkedHashMap<BlockPos,ViewSample>();
   int index=0;
   for(var ray:DirectionalPerception.rays(aim,w.visualFrame++)){
     // Shorten at the observation/scope boundary; never trace into unknown chunks.
     Vec3 end=null;
     for(int radius=(int)DirectionalPerception.RANGE;radius>=3;radius-=3){
       var q=eye.add(ray.x()*radius,ray.y()*radius,ray.z()*radius);
       if(clipKnown(w,q)){end=q;break;}
     }
     if(end==null){w.visionRejected++;index++;continue;}
     w.visionRays++;
     var hit=w.level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,w.actor));
     Vec3 stop=hit.getType()==HitResult.Type.BLOCK?hit.getLocation():end;
     if(hit.getType()==HitResult.Type.BLOCK){
       var p=hit.getBlockPos();
       if(known(w,p))samples.put(p.immutable(),new ViewSample(p.immutable(),true));
     }
     // At most one sparse free-space sample for half the rays, not an
     // inference that the entire traversed voxel volume is empty.
     if(index++%2==0){
       var p=BlockPos.containing(eye.lerp(stop,0.55));
       if(known(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true))samples.putIfAbsent(p.immutable(),new ViewSample(p.immutable(),false));
     }
   }
   w.visionSamples+=samples.size();w.lastVisualAt=now;
   var naturalLeaves=new ArrayList<VoxelTerrain.Cell>();
   for(var sample:samples.values()){
     var state=w.level.getBlockState(sample.pos());
     if(sample.surface()&&state.is(BlockTags.LEAVES)&&state.hasProperty(LeavesBlock.PERSISTENT)&&!state.getValue(LeavesBlock.PERSISTENT))
       naturalLeaves.add(resourceCell(sample.pos()));
   }
   for(var sample:samples.values()){
     var state=w.level.getBlockState(sample.pos());var cell=resourceCell(sample.pos());
     if(sample.surface()&&state.is(BlockTags.LOGS)&&!w.group.forest.known(cell,id(state),now)
         &&DirectionalPerception.canopyAbove(cell,naturalLeaves))w.group.forest.canopy(cell,id(state),now);
   }
   w.visualObjects=DirectionalPerception.objects(samples.values().stream()
       .map(sample->new DirectionalPerception.Sample(resourceCell(sample.pos()),visualType(w.level.getBlockState(sample.pos())))).toList());
   return List.copyOf(samples.values());
 }
 private void observe(Worker w){
   var now=w.level.getGameTime();var origin=w.actor.blockPosition();
   observeFarm(w);
   w.resources.values().removeIf(s->now-s.at()>400||!known(w,s.pos()));
   w.group.resources.values().removeIf(s->now-s.at()>400);w.group.water.entrySet().removeIf(e->now-e.getValue()>1200);w.group.seeds.entrySet().removeIf(e->now-e.getValue()>400);
   // Passive discovery uses eye-relative rays; no cubic scan cursor reset.
   if(w.actor.onGround()&&walkStand(w,origin))w.group.observedMap.stand(resourceCell(origin),now,true);
   int extra=0;
   for(var resident:w.level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,w.actor.getBoundingBox().inflate(8),x->x.isAlive())){
     if(extra++>=4)break;if(known(w,resident.blockPosition())&&w.actor.hasLineOfSight(resident))contextFact(w,resident.blockPosition(),ContextJournal.Signal.RESIDENT,now);
   }
   int cues=0;var ownedSites=new HashSet<>(w.group.board.snapshot().values());var probes=memoryProbes(w,origin,now);
   int observedCells=0;double sampledYaw=w.actor.getYHeadRot();
   var view=view(w,probes,now);
   var candidates=new LinkedHashMap<BlockPos,Boolean>();
   for(var p:probes)candidates.put(p,false);
   for(int n=0;n<8;n++)candidates.putIfAbsent(mapProbe(w,origin,n),false);
   for(var sample:view)candidates.put(sample.pos(),true);
   for(var entry:candidates.entrySet()){
     var p=entry.getKey();if(!known(w,p))continue;
     var state=w.level.getBlockState(p);
     boolean visible=entry.getValue()||sight(w,p,state.isAir()||state.is(Blocks.WATER));
     if(!visible)continue;
     observedCells++;
     if(state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT))ObservedWorldMap.rememberRecent(w.observedFarmSoils,p.immutable(),now,64,Long::longValue);
     else w.observedFarmSoils.remove(p);
     {
       var oldResource=w.group.resources.get(p);
       if(oldResource!=null&&!oldResource.state().equals(state)){w.group.resources.remove(p,oldResource);w.resources.remove(p);}
       if(!state.is(BlockTags.LOGS))w.group.forest.invalidate(resourceCell(p));
       if(!state.is(BlockTags.LOGS)&&!state.is(Blocks.SHORT_GRASS)&&!state.is(Blocks.SWEET_BERRY_BUSH)&&MiningResources.mineral(state)==null)w.group.expeditionHints.invalidate(resourceCell(p));
       var novelty=w.group.observedMap.observeDetailed(resourceCell(p),BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),w.actor.getUUID(),now);
       if(w.surveyEvidence!=null){if(novelty.newCell())w.surveyMapGain++;if(novelty.newResidentSector())w.surveyActorSectors++;if(novelty.newDiscoveredSector())w.surveyNewSectors++;}
       if(state.isAir()&&walkStand(w,p))w.group.observedMap.stand(resourceCell(p),now,true);
       else w.group.observedMap.stand(resourceCell(p),now,false);
     }
      // Historical hints are not evidence. A visible contradiction clears only the old hint.
      if(probes.contains(p)){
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
     if(signal!=null){contextFact(w,p,signal,now);cues++;}
     if(state.is(Blocks.WATER)){
       {
          ObservedWorldMap.rememberRecent(w.group.water,p.immutable(),now,128,Long::longValue);
          surveyFact(w,SurveyEvidence.Topic.WATER,p);
          remember(w,WorldMemory.Kind.WATER,p,"minecraft:water");
          if(probes.contains(p))report(w,"MEMORY_RECHECK","kind=WATER site="+p.toShortString()+" outcome=observed");
        }continue;
     }
     if(state.is(Blocks.SHORT_GRASS)){
       if(land(w,p)&&sight(w,p,false)){
         ObservedWorldMap.rememberRecent(w.group.seeds,p.immutable(),now,128,Long::longValue);
         surveyFact(w,SurveyEvidence.Topic.SEED,p);
         if(w.actor.onGround()&&walkStand(w,origin)){w.group.expeditionHints.observe(resourceCell(p),resourceCell(origin),"seed",now);observeDistrict(w,p,origin,"seed",now);}
       }continue;
     }
     if(!(MiningResources.allowed(state)||state.is(Blocks.SWEET_BERRY_BUSH)))continue;
     if(!land(w,p))continue;
     var shared=w.group.resources.get(p);
     // Reuse a recent semantic observation ONLY after this actor independently confirms state and visibility.
     // Its original timestamp is retained so canopy recognition cannot be extended indefinitely.
     Seen observed=shared!=null&&state.equals(shared.state())&&now-shared.at()<60?shared:null;
     if(observed==null){String output=resource(w,p,state);if(output==null){w.group.resources.remove(p);w.resources.remove(p);continue;}observed=new Seen(p.immutable(),state,output,now,w.actor.getUUID(),w.interactionGeneration);}
     publishResource(w,observed);
     if(technology(w)&&TechChainTrace.enabled()&&w.techObserved.size()<8192&&w.techObserved.add(p.immutable()))
       TechChainTrace.emit(w.actor,"OBSERVE_RESOURCE",null,"site",TechChainTrace.site(p),"block",id(state),"output",observed.output());
      if(state.is(BlockTags.LOGS))surveyFact(w,SurveyEvidence.Topic.MATERIAL,p);
      else if(state.is(Blocks.SWEET_BERRY_BUSH))surveyFact(w,SurveyEvidence.Topic.FOOD,p);
      else if(MiningResources.mineral(state)!=null)surveyFact(w,SurveyEvidence.Topic.MINERAL,p);
      if(w.actor.onGround()&&walkStand(w,origin)){
        String kind=state.is(BlockTags.LOGS)?"materials":state.is(Blocks.SWEET_BERRY_BUSH)?"food":"minerals";
        w.group.expeditionHints.observe(resourceCell(p),resourceCell(origin),"minecraft:raw_iron".equals(MiningResources.mineral(state))?"iron":kind,now);observeDistrict(w,p,origin,kind,now);
      }
      remember(w,WorldMemory.Kind.RESOURCE,p,observed.output());
      if(probes.contains(p))report(w,"MEMORY_RECHECK","kind=RESOURCE site="+p.toShortString()+" outcome=observed");
   }
   if(w.surveyEvidence!=null&&observedCells>0){
     w.surveyEvidence.sample();
     if(w.phase.equals("SURVEY_SAMPLE"))w.surveyEvidence.arrivalHeading(sampledYaw);
   }
   if(Boolean.getBoolean("skylyn.research.snapshot")&&now-w.lastPerceptionReport>=100){
     w.lastPerceptionReport=now;
     var counts=new EnumMap<DirectionalPerception.Surface,Integer>(DirectionalPerception.Surface.class);
     for(var obj:w.visualObjects)counts.merge(obj.surface(),1,Integer::sum);
     SkyLynMod.LOG.info("SKYLYN_PERCEPTION actor="+w.actor.getUUID()+" tick="+now+" frames="+w.visualFrame
       +" rays="+w.visionRays+" rejected="+w.visionRejected+" samples="+w.visionSamples+" heard="+w.heardSounds
       +" objects="+counts+" cue="+(w.heard!=null&&w.heard.fresh(now)?w.heard.kind()+":"+w.heard.sector()+":"+w.heard.band():"none"));
   }
 }
 /** Newly observed legal resources must not be dropped simply because
  * a bounded recent cache is full. Keep local evidence independently of
  * shared eviction, and prefer the freshest version of a coordinate. */
 private static void rememberResource(Map<BlockPos,Seen> facts,Seen seen,int limit){
   ObservedWorldMap.rememberRecent(facts,seen.pos().immutable(),seen,limit,Seen::at);
 }
 private static void publishResource(Worker w,Seen seen){
   rememberResource(w.resources,seen,256);
   rememberResource(w.group.resources,seen,512);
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
     var seen=new Seen(p.immutable(),state,output,now,w.actor.getUUID(),w.interactionGeneration);
     publishResource(w,seen);
     remember(w,WorldMemory.Kind.RESOURCE,p,output);
   }
 }
 /** L3 query of group-owned observed resource facts. A stale/unknown fact is not a source.
  * Native accessibility and state are independently checked before any candidate is offered. */
 private List<Seen> queryResources(Worker w,long now){
   if(!live(w))return List.of();
   return ResourceSelection.recentUnion(w.resources,w.group.resources,now,400,Seen::at,r->inside(w,r.pos()));
 }
 private static Seen currentResource(Worker w,BlockPos p,long now){
   // Same evidence policy as queryResources; local evidence survives shared
   // cache eviction but must still pass the native execution gates.
   return ResourceSelection.recentAt(w.resources,w.group.resources,p,now,400,Seen::at,r->inside(w,r.pos())).orElse(null);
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
 private static boolean technology(Worker w){return w.group.profile==DelegationProfile.TECHNOLOGY;}
 private static boolean productionTerrain(Worker w){return w.group.profile==DelegationProfile.FULL||w.group.profile==DelegationProfile.PRODUCTION||technology(w);}
 private static boolean ironPickReady(Worker w){
   if(w.actor.getMainHandItem().is(Items.IRON_PICKAXE)&&MiningSession.supportedTool(w.actor.getMainHandItem()))return true;
   for(int i=0;i<36;i++){var tool=w.actor.inventory().toolAt(i);if(tool.is(Items.IRON_PICKAXE)&&MiningSession.supportedTool(tool))return true;}
   return false;
 }
 private static TechnologyProgress.Stage technologyStage(Worker w){
   return TechnologyProgress.stage(w.group.board.site("table").isPresent(),supports(w,Blocks.STONE.defaultBlockState()),ironOreTool(w),
       w.group.board.site("furnace").isPresent(),ironPickReady(w));
 }
 private static boolean mineGoal(Worker w,Goal g){
   return g.key().equals("SUPPLY:minerals")||technology(w)&&TechnologyProgress.mineGoal(g);
 }
 private static boolean canMine(Worker w,BlockState state){
   if(!state.requiresCorrectToolForDrops())return true;
   return supports(w,state);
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
   return supports(w,Blocks.IRON_ORE.defaultBlockState());
 }
 private static boolean deepTool(Worker w){return supports(w,Blocks.DIAMOND_ORE.defaultBlockState());}
 private static boolean supports(Worker w,BlockState probe){
   if(MiningSession.supportedTool(w.actor.getMainHandItem())&&w.actor.getMainHandItem().isCorrectToolForDrops(probe))return true;
   for(int i=0;i<36;i++){var stack=w.actor.inventory().toolAt(i);if(MiningSession.supportedTool(stack)&&stack.isCorrectToolForDrops(probe))return true;}return false;
 }
 private static List<String> pickTargets(Worker w,RecipeNeedAdvisor.Index index,BlockState probe){
   if(!index.revision().equals(w.group.toolRevision)){
     w.group.pickOutputs=index.outputs().stream().filter(name->{var id=net.minecraft.resources.ResourceLocation.tryParse(name);return id!=null&&id.getNamespace().equals("minecraft")&&BuiltInRegistries.ITEM.containsKey(id)&&new ItemStack(BuiltInRegistries.ITEM.get(id)).is(net.minecraft.tags.ItemTags.PICKAXES);}).sorted().toList();w.group.toolRevision=index.revision();
   }
   return w.group.pickOutputs.stream().filter(name->new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(name))).isCorrectToolForDrops(probe))
     .sorted(Comparator.<String>comparingDouble(name->new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(name))).getDestroySpeed(probe)).thenComparing(name->name)).limit(2).toList();
 }
 private static boolean equipmentMatches(Worker w,ItemStack stack,String need){
   if(stack.isEmpty())return false;
   if(stack.isDamageableItem()&&!EquipmentAdvisor.ready(stack.getMaxDamage()-stack.getDamageValue()))return false;
   return switch(need){
     case "weapon" -> stack.is(net.minecraft.tags.ItemTags.SWORDS);
     case "bucket" -> stack.is(Items.BUCKET)||stack.is(Items.WATER_BUCKET);
     case "shield" -> stack.getItem() instanceof net.minecraft.world.item.ShieldItem;
     case "chest_armor" -> stack.getItem() instanceof net.minecraft.world.item.ArmorItem&&w.actor.getEquipmentSlotForItem(stack)==EquipmentSlot.CHEST&&stack.canEquip(EquipmentSlot.CHEST,w.actor);
     default -> false;
   };
 }
 private static boolean equipmentReady(Worker w,String need){
   if(need.equals("ranged"))return w.actor.inventory().bowReady(w.actor);
   var slot=need.equals("shield")?EquipmentSlot.OFFHAND:need.equals("chest_armor")?EquipmentSlot.CHEST:EquipmentSlot.MAINHAND;
   if(equipmentMatches(w,w.actor.getItemBySlot(slot),need))return true;
   for(int i=0;i<36;i++)if(equipmentMatches(w,w.actor.inventory().toolAt(i),need))return true;
   return false;
 }
 private static boolean weapon(Worker w){return equipmentReady(w,"weapon");}
 private boolean defenseSlot(Worker w,Mob target){
   int total=0,same=0;
   for(var x:workers.values())if(x!=w&&x.group==w.group&&live(x)&&x.task!=null&&x.selected!=null&&x.selected.offer().kind()==WorkDirector.Kind.DEFEND){
     total++;if(x.selected.enemy()==target)same++;
   }
   return EquipmentAdvisor.defenseSlot(same,total,Math.max(1,w.group.memberCount));
 }
 private boolean combatPermitted(Worker w,WorkDirector.Ledger.Task task,Mob target){
   return live(w)&&w.task==task&&w.selected!=null&&w.selected.offer().kind()==WorkDirector.Kind.DEFEND&&w.selected.enemy()==target
     &&ledger.current(w.actor.getUUID()).filter(task::equals).isPresent()
     &&target.level()==w.level&&inside(w,w.actor.blockPosition())&&inside(w,target.blockPosition())&&w.actor.hunger>6;
 }
 private boolean startScopedCombat(Worker w,Mob target){
   var task=w.task;
   return task!=null&&combat.assignScoped(w.actor,target,()->combatPermitted(w,task,target));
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
   if(g.archiveRestored&&g.board.site("table").isEmpty()){
     var old=g.facilityTasks.current("table").orElse(null);
     if(old!=null&&old.state()==FacilityCommitment.State.ACCEPTED){
       var p=new BlockPos(old.site().x(),old.site().y(),old.site().z());
       if(land(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true)&&g.facilityTasks.observedLoss("table",old.site())){
         g.planDirty=true;archiveGroup(w);report(w,"ORG_RECOVERY_OBSERVED_LOSS","org_task="+old.id()+" site="+p.toShortString()+" prior_effect_retained=true");
       }
     }
   }
   for(var entry:g.board.snapshot().entrySet()){
     var p=entry.getValue();if(!w.level.hasChunkAt(p))continue;
     var block=w.level.getBlockState(p);String role=entry.getKey();var warehouse=g.warehouses.get(role);
     boolean valid=role.equals("table")?block.is(Blocks.CRAFTING_TABLE):role.equals("furnace")?block.is(Blocks.FURNACE):warehouse!=null&&block.is(Blocks.CHEST)&&w.level.getBlockEntity(p)==warehouse.identity()&&!warehouse.identity().isRemoved();
     if(valid&&g.sponsor!=null&&!role.equals("table")){
       var marker=RecoveryNbt.marker(w.level.getBlockEntity(p));
       valid=marker!=null&&marker.group().equals(g.id)&&marker.sponsor().equals(g.sponsor)&&marker.dimension().equals(w.level.dimension().location().toString())
         &&marker.pos().equals(memoryPos(p))&&marker.role().equals(role)&&(role.equals("furnace")?marker.token().equals(g.furnaceToken):warehouse!=null&&marker.token().equals(warehouse.store()));
     }
     if(!valid&&known(w,p)&&sight(w,p,block.isAir())&&!HumanProtection.protectedNear(w.level,p)){g.board.invalidate(role,p);if(role.equals("table")&&g.facilityTasks.observedLoss(role,interactionSite(w,p)))report(w,"ORG_TASK_EFFECT_LOST","role=table site="+p.toShortString());forget(w,WorldMemory.Kind.FACILITY,p);g.warehouses.remove(role);if(warehouse!=null){g.stock.invalidate(warehouse.store());g.saturatedStores.remove(warehouse.store());g.playerAccess.remove(warehouse.store());g.emptySlots.remove(warehouse.store());g.capacities.remove(warehouse.store());g.relayLocks.invalidate(warehouse.store());}g.planDirty=true;report(w,"FACILITY_INVALID","role="+role+" site="+p.toShortString()+" reason=observed_identity_changed");}
   }
   w.station=g.board.site("table").filter(p->land(w,p)).orElse(null);
   w.furnace=g.board.site("furnace").filter(p->land(w,p)).orElse(null);
   reviewHeatSite(w);
   w.warehouses.clear();for(var e:g.warehouses.entrySet())if(warehouseLive(w,e.getValue()))w.warehouses.put(e.getKey(),e.getValue());
 }
 private static boolean shareablePick(ItemStack st){
   return !st.isEmpty()&&st.getComponentsPatch().isEmpty()&&(st.is(Items.WOODEN_PICKAXE)||st.is(Items.STONE_PICKAXE));
 }
 private static boolean shareablePick(String key){return "minecraft:wooden_pickaxe".equals(key)||"minecraft:stone_pickaxe".equals(key);}
 private static String category(Worker w,ItemStack stack){
   if(shareablePick(stack))return "general";
   if(w.group.profile==DelegationProfile.FULL&&!w.group.cx0&&(stack.is(net.minecraft.tags.ItemTags.AXES)||stack.is(net.minecraft.tags.ItemTags.SHOVELS)))return null;
   if(FoodExecution.inspect(w.actor,0,stack).isPresent())return "food";
   if(stack.is(net.minecraft.tags.ItemTags.LOGS)||stack.is(net.minecraft.tags.ItemTags.PLANKS))return "materials";
   if(stack.is(Items.COBBLESTONE)||stack.is(Items.COBBLED_DEEPSLATE)||stack.is(Items.COAL)||stack.is(Items.CHARCOAL)||stack.is(Items.RAW_IRON)||stack.is(Items.IRON_INGOT)||stack.is(Items.RAW_COPPER)||stack.is(Items.COPPER_INGOT)||stack.is(Items.RAW_GOLD)||stack.is(Items.GOLD_INGOT)||stack.is(Items.DIAMOND)||stack.is(Items.REDSTONE)||stack.is(Items.LAPIS_LAZULI))return "minerals";
   if(stack.isEmpty()||!stack.getComponentsPatch().isEmpty()||stack.is(net.minecraft.tags.ItemTags.PICKAXES)||stack.is(net.minecraft.tags.ItemTags.SWORDS)||stack.getItem() instanceof net.minecraft.world.item.HoeItem||stack.getItem() instanceof net.minecraft.world.item.ArmorItem||stack.getItem() instanceof net.minecraft.world.item.ShieldItem||stack.is(Items.BOW)||stack.is(Items.CRAFTING_TABLE)||stack.is(Items.CHEST)||stack.is(Items.FURNACE)||stack.is(Items.TORCH))return null;
   return "general";
 }
 /** Query-local read of one detached inventory. Only the plain stock projection is
  * memoized; mission, tool, world, authority and category evidence remain live.
  * Never store this in Worker or reuse it after changing inventory slots. */
 private static final class ReserveRead {
   final net.minecraft.world.SimpleContainer inv;
   private Map<String,Integer> stock;
   ReserveRead(net.minecraft.world.SimpleContainer inv){this(inv,null);}
   ReserveRead(net.minecraft.world.SimpleContainer inv,Map<String,Integer> stock){this.inv=inv;this.stock=stock;}
   Map<String,Integer> stock(){
     if(stock==null)stock=CraftBackend.plainStock(inv);
     return stock;
   }
 }
 /** L0 demand advice over local inventory and current capability. Vanilla trial recipe budgets, not universal rules. */
 private static int plannedKeep(Worker w,ItemStack s,ReserveRead read,boolean safetyUse){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   boolean tech=technology(w);
   String key=item(s);
   int keep=0;
   if(m!=null&&!TechnologyProgress.bypassFurnaceRecipeRetention(tech,m.goal(),key,safetyUse)){
     var plan=w.localPlan;
     if(plan!=null&&(plan.live(m.id(),w.level.getGameTime())||w.activePlanStep!=null&&plan.matches(m.id())))
       keep=plan.keep(key,count(read.stock(),key));
     if(w.adviceKey!=null&&w.adviceKey.stock().equals(read.stock())){
       String goalKey=m.goal().key();
       keep=Math.max(keep,w.advice.stream().filter(x->(x.status()==RecipeNeedAdvisor.Status.FOUND||x.status()==RecipeNeedAdvisor.Status.PARTIAL)&&x.root().goal().equals(goalKey)).mapToInt(x->x.heldRequired().getOrDefault(key,0)).max().orElse(0));
     }
   }
   // Do not inspect tools/stage for FULL/PRODUCTION, safety use, or unrelated material.
   if(!tech||safetyUse||!s.is(Items.COBBLESTONE))return keep;
   var stage=technologyStage(w);
   if(stage!=TechnologyProgress.Stage.FURNACE)return keep;
   return Math.max(keep,TechnologyProgress.furnaceRetention(true,stage,key,read.stock(),false));
 }
 private static Map<String,Integer> terrainFree(Worker w,net.minecraft.world.SimpleContainer inv){
   return terrainFree(w,new ReserveRead(inv));
 }
 private static Map<String,Integer> terrainFree(Worker w,ReserveRead read){
   var stock=read.stock();var free=new HashMap<String,Integer>();
   for(var key:SupportMaterialAdvisor.materials()){
     int held=count(stock,key);if(held==0)continue;
     var material=BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(key));
     free.put(key,Math.max(0,held-ordinaryReserve(w,new ItemStack(material),read,false)));
   }
   return free;
 }
 private static int terrainDeficit(Worker w){return SupportMaterialAdvisor.deficit(terrainFree(w,w.actor.inventory().stage()));}
 private static int reserve(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv){
   return reserve(w,s,new ReserveRead(inv));
 }
 private static int reserve(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv,Map<String,Integer> stock){
   return reserve(w,s,new ReserveRead(inv,stock));
 }
 private static int reserve(Worker w,ItemStack s,ReserveRead read){
   int ordinary=ordinaryReserve(w,s,read,false);String key=item(s);
   return productionTerrain(w)&&!w.group.cx0&&SupportMaterialAdvisor.supported(key)
     ?ordinary==Integer.MAX_VALUE?ordinary:ordinary+SupportMaterialAdvisor.retain(key,terrainFree(w,read)):ordinary;
 }
 private static boolean betterMiningToolReady(Worker w,net.minecraft.world.SimpleContainer inv){
   var probe=Blocks.IRON_ORE.defaultBlockState();
   for(int i=-1;i<inv.getContainerSize();i++){
     var stack=i<0?w.actor.getMainHandItem():inv.getItem(i);
     if(MiningSession.supportedTool(stack)&&stack.isCorrectToolForDrops(probe)
         &&stack.getMaxDamage()-stack.getDamageValue()>=8)return true;
   }
   return false;
 }
 private static int ordinaryReserve(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv){
    return ordinaryReserve(w,s,inv,false);
  }
  private static int ordinaryReserve(Worker w,ItemStack s,net.minecraft.world.SimpleContainer inv,boolean safetyUse){
    return ordinaryReserve(w,s,new ReserveRead(inv),safetyUse);
  }
  private static int ordinaryReserve(Worker w,ItemStack s,ReserveRead read,boolean safetyUse){
   var inv=read.inv;
   String role=category(w,s);if(role==null)return Integer.MAX_VALUE;
   if(shareablePick(s)){
     boolean better=s.is(Items.WOODEN_PICKAXE)&&betterMiningToolReady(w,inv);
      return ToolAdvisor.basicPickRetention(better,plannedKeep(w,s,read,safetyUse));
   }
   if(s.is(net.minecraft.tags.ItemTags.SAPLINGS)){
     long matching=w.group.forest.opportunities(w.level.getGameTime()).stream().filter(x->x.sapling().equals(item(s))).count();
     if(matching>0)return Math.min(4,(int)matching);
   }
    if(s.is(Items.BUCKET)||s.is(Items.WATER_BUCKET))return Math.max(1,plannedKeep(w,s,read,safetyUse));
    if(s.is(Items.ARROW)&&w.actor.inventory().hasPlainBow(w.actor))return Math.max(8,plannedKeep(w,s,read,safetyUse));
   if(s.is(Items.WHEAT_SEEDS)){
     boolean cultivating=w.group.commitments.current(w.actor.getUUID()).filter(m->m.goal().purpose()==Purpose.CULTIVATE).isPresent();
     boolean sharedStore=w.group.warehouses.values().stream().anyMatch(wh->wh.category().equals("general"));
     return CultivationSupplyAdvisor.retention(w.group.desiredPlots,w.group.farm.planted(),cultivating,hoeSlot(w)>=0,sharedStore);
   }
   if(s.is(Items.WHEAT)){
     int need=(w.group.foodNeed+Math.max(1,w.group.memberCount)-1)/Math.max(1,w.group.memberCount);
     return w.group.foodIndex==null?Math.min(16,count(read.stock(),item(s))):Math.min(64,w.group.foodIndex.inputForEffect(item(s),w.group.foodEffects,need).orElse(0));
   }
   if(role.equals("food")){
     var f=FoodExecution.inspect(w.actor,0,s).orElseThrow();int other=0;
     for(int i=0;i<inv.getContainerSize();i++){var t=inv.getItem(i);if(!item(t).equals(item(s)))other+=FoodExecution.inspect(w.actor,i,t).map(x->x.nutrition()*t.getCount()).orElse(0);}
     return foodUnits(f.nutrition(),other,nutritionNeed(w.actor.hunger,8));
   }
   if(role.equals("materials")||role.equals("minerals")){
     // Concrete captured recipe inputs plus a single replacement-material buffer, never a universal stack floor.
      int keep=plannedKeep(w,s,read,safetyUse);
     if(role.equals("materials")&&(!hasPick(w)||!weapon(w)))keep=Math.max(keep,1);
     if(s.is(Items.COBBLESTONE)&&!ironOreTool(w))keep=Math.max(keep,1);
     {
       var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
       var project=mission==null?null:engineeringProject(w,mission.goal());
       if(project!=null)keep=Math.max(keep,Math.min(4,project.materials().getOrDefault(item(s),0)));
     }
     return keep;
   }
    return plannedKeep(w,s,read,safetyUse);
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
     if(role!=null&&!roles.contains(role)&&excess(count(stock,item(st)),reserve(w,st,inv,stock),1)>0)roles.add(role);}
   return roles;
 }
 /** L1 goal publication: bounded shared-stock view. L2 does not invent new strategic goals. */
 /** Diagnostic publication only: preserve existing selection behavior. */
 private void publishPortfolio(Worker w,List<Goal> next,String source){
   var g=w.group;
   if(!next.equals(g.goals)){
     var before=g.goals.stream().map(Goal::key).collect(java.util.stream.Collectors.toCollection(TreeSet::new));
     var after=next.stream().map(Goal::key).collect(java.util.stream.Collectors.toCollection(TreeSet::new));
     var removed=new TreeSet<>(before);removed.removeAll(after);
     var added=new TreeSet<>(after);added.removeAll(before);
     long previous=g.portfolioRevision++;
     report(w,"PORTFOLIO_PUBLISHED","group="+g.id+" previous="+previous+" revision="+g.portfolioRevision
       +" source="+source+" added="+(added.isEmpty()?"none":String.join(",",added))
       +" removed="+(removed.isEmpty()?"none":String.join(",",removed))
       +" membership_changed="+(!removed.isEmpty()||!added.isEmpty())+" active="+g.commitments.active().size());
   }
   g.goals=next;
   // First runtime integration: ordinary FULL groups, not specialist or legacy fixtures.
   if(g.profile==DelegationProfile.FULL&&!g.cx0&&g.commitments.workPool().publish(next,w.level.getGameTime()))
     report(w,"L2_WORK_POOL_PUBLISHED","group="+g.id+" revision="+g.portfolioRevision+" orders="+g.commitments.workPool().orders().stream().map(o->o.goal().key()+":"+o.id()+":"+o.goal().concurrency()+":"+o.goal().ceiling()).toList());
 }
 private void updateBottlenecks(Worker w,List<Goal> goals){
   var g=w.group;var index=g.foodIndex;
   if(g.cx0||index==null){g.bottlenecks=Map.of();return;}
   boolean table=g.board.site("table").isPresent(),furnace=g.board.site("furnace").isPresent();
   var dependencies=new ArrayList<BottleneckAdvisor.Dependency>();
   for(var goal:goals){
     String item=facilityInput(goal);
     if(item!=null&&g.preparations.binding(goal.subject()).isPresent())continue;
     var outputs=item!=null?List.of(item):goal.key().equals("EQUIP:basic_pick")?pickTargets(w,index,Blocks.STONE.defaultBlockState()):List.<String>of();
     for(var station:BottleneckAdvisor.unavoidableStations(index,outputs,table,furnace))
       dependencies.add(new BottleneckAdvisor.Dependency(goal.key(),station,(int)Math.min(goal.ceiling(),(long)goal.quantity()*goal.concurrency())));
   }
   var next=new TreeMap<String,BottleneckAdvisor.Bottleneck>();
   for(var b:BottleneckAdvisor.advise(goals,dependencies))next.put(b.prerequisite(),b);
   if(!next.equals(g.bottlenecks)){
     for(var b:next.values())report(w,"L1_BOTTLENECK","prerequisite="+b.prerequisite()+" blocked="+String.join(",",b.blocked())+" demand="+b.demand()+" urgency="+b.urgency()+" source=native_station_compatibility");
     for(var key:g.bottlenecks.keySet())if(!next.containsKey(key))report(w,"L1_BOTTLENECK_CLEARED","prerequisite="+key+" reason=portfolio_or_station_changed");
   }
   g.bottlenecks=Map.copyOf(next);
 }
 private static UUID engineeringIdentity(Group g,String role,BlockPos p){
   return UUID.nameUUIDFromBytes((g.id+":"+role+":"+p.asLong()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
 }
 private void rememberProject(Worker w,EngineeringProject project,EngineeringAssets.Kind kind){
   if(project==null)return;
   var entries=project.entries();
   var cells=entries.stream().filter(e->e.state()==EngineeringProject.State.PLACED)
       .map(e->new EngineeringAssets.CellSpec(e.work().cell(),EngineeringAssets.Requirement.BLOCK,e.work().result())).toList();
   if(!cells.isEmpty())w.group.engineering.record(new EngineeringAssets.Asset(project.id(),kind,entries.get(0).work().cell(),w.level.getGameTime(),project.accepted(),cells));
 }
 private void rememberEngineering(Worker w){
   var g=w.group;long now=w.level.getGameTime();
   rememberProject(w,g.accessProject,EngineeringAssets.Kind.ROAD);
   rememberProject(w,g.shelterProject,EngineeringAssets.Kind.SHELTER);
   rememberProject(w,g.lightProject,EngineeringAssets.Kind.LIGHT);
   if(g.baseSite!=null&&walkStand(w,g.baseSite)&&walkSight(w,g.baseSite)&&land(w,g.baseSite)
       &&w.level.getBlockState(g.baseSite).isAir()&&w.level.getBlockState(g.baseSite.above()).isAir()){
     var c=resourceCell(g.baseSite);
     g.engineering.record(new EngineeringAssets.Asset(engineeringIdentity(g,"base",g.baseSite),EngineeringAssets.Kind.BASE,c,now,false,
       List.of(new EngineeringAssets.CellSpec(c,EngineeringAssets.Requirement.AIR,""),new EngineeringAssets.CellSpec(c.offset(0,1,0),EngineeringAssets.Requirement.AIR,""),new EngineeringAssets.CellSpec(c.offset(0,-1,0),EngineeringAssets.Requirement.STABLE_FLOOR,""))));
   }
   for(var e:g.board.snapshot().entrySet()){
     var q=e.getValue();if(!known(w,q)||q.distSqr(w.actor.blockPosition())>100||!sight(w,q,false)||!land(w,q))continue;
     var state=w.level.getBlockState(q);boolean store=WarehouseNetwork.storageRole(e.getKey());
     if(store){var wh=g.warehouses.get(e.getKey());if(wh==null||!warehouseLive(w,wh)||!state.is(Blocks.CHEST))continue;}
     else if(!(e.getKey().equals("table")&&state.is(Blocks.CRAFTING_TABLE)||e.getKey().equals("furnace")&&state.is(Blocks.FURNACE)))continue;
     var c=resourceCell(q);g.engineering.record(new EngineeringAssets.Asset(engineeringIdentity(g,e.getKey(),q),
       store?EngineeringAssets.Kind.STORAGE:EngineeringAssets.Kind.WORKSHOP,c,now,true,List.of(new EngineeringAssets.CellSpec(c,EngineeringAssets.Requirement.BLOCK,id(state)))));
   }
   var mine=g.mineSite;
   if(mine!=null){
     var stands=mine.completedStands().stream().takeWhile(c->g.mineSupports.contains(c.offset(0,-1,0))
       &&g.excavatedMineCells.contains(c)&&g.excavatedMineCells.contains(c.offset(0,1,0))).toList();
     if(!stands.isEmpty()){
       var cells=new LinkedHashMap<VoxelTerrain.Cell,EngineeringAssets.CellSpec>();
       for(var c:EngineeringKnowledge.returnClearance(stands))if(g.excavatedMineCells.contains(c))cells.put(c,new EngineeringAssets.CellSpec(c,EngineeringAssets.Requirement.AIR,""));
       for(var c:stands){var floor=c.offset(0,-1,0);cells.put(floor,new EngineeringAssets.CellSpec(floor,EngineeringAssets.Requirement.STABLE_FLOOR,""));}
       if(!cells.isEmpty())g.engineering.record(new EngineeringAssets.Asset(mine.id(),EngineeringAssets.Kind.MINE,mine.entrance(),now,mine.completed()&&stands.size()==mine.completedStands().size(),List.copyOf(cells.values())));
     }
   }
 }
 /** Only local, currently visible evidence may update an archived asset.
  * No adoption, automatic task replay or repair of another player's work. */
 private void auditEngineering(Worker w,long now){
   var g=w.group;if(now-g.assetAuditAt<20)return;g.assetAuditAt=now;
   var assets=g.engineering.snapshot();if(assets.isEmpty())return;
   var near=new ArrayList<Map.Entry<EngineeringAssets.Asset,EngineeringAssets.CellSpec>>();
   for(var asset:assets)for(var spec:asset.cells())if(pos(spec.cell()).distSqr(w.actor.blockPosition())<=100)near.add(Map.entry(asset,spec));
   if(near.isEmpty())return;
   for(int i=0;i<Math.min(4,near.size());i++){
     var e=near.get(Math.floorMod(g.assetAuditCursor++,near.size()));var a=e.getKey();var spec=e.getValue();var q=pos(spec.cell());
     if(!known(w,q)||!inside(w,q)||!land(w,q))continue;
     var st=w.level.getBlockState(q);if(!sight(w,q,st.isAir()))continue;
     boolean matches=switch(spec.requirement()){
       case AIR -> st.isAir();
       case BLOCK -> id(st).equals(spec.expected());
       case STABLE_FLOOR -> st.isFaceSturdy(w.level,q,Direction.UP)&&st.getFluidState().isEmpty()&&!(st.getBlock() instanceof FallingBlock)&&!st.is(Blocks.MAGMA_BLOCK);
     };
     var prior=g.engineering.state(a.id(),spec.cell(),now);
     if(!g.engineering.observe(a.id(),spec,matches,now))continue;
     if(matches&&a.kind()==EngineeringAssets.Kind.MINE){
       if(spec.requirement()==EngineeringAssets.Requirement.STABLE_FLOOR)g.mineSupports.add(spec.cell());
       if(spec.requirement()==EngineeringAssets.Requirement.AIR)g.excavatedMineCells.add(spec.cell());
     }
     if(matches&&a.kind()==EngineeringAssets.Kind.ROAD)g.roadHistory.add(spec.cell());
     if(prior!=g.engineering.state(a.id(),spec.cell(),now)){
       report(w,matches?"ENGINEERING_ASSET_REVALIDATED":"ENGINEERING_MAINTENANCE_NEEDED","asset="+a.id()+" kind="+a.kind()+" site="+q.toShortString()+" requirement="+spec.requirement()+" historical_only=false repair_authorized=false");
     }
   }
 }
 private void planGroup(Worker w){
   var g=w.group;long now=w.level.getGameTime();
   if(g.planned>=0&&(now-g.planned<5||now-g.planned<20&&!g.planDirty))return;
   if(g.cx0){
     g.retainedMissions=Map.of();
     // Explicit fixture policy, not a behavior script. All actual actions use ordinary L3/L4 selection.
     updateLayout(w,false);
     publishPortfolio(w,g.board.site("table").isPresent()?List.of():g.cx4?
       List.of(new Goal(Purpose.FACILITY,"table",1,105,false,1,1),new Goal(Purpose.DELIVER,"materials",4,95,true,1,4)):
       List.of(new Goal(Purpose.FACILITY,"table",1,105,false,1,1)),"fixture");
     ensureTableTask(w);g.planned=now;g.planDirty=false;return;
   }
   if(now-g.assetCaptureAt>=40){rememberEngineering(w);g.assetCaptureAt=now;}auditEngineering(w,now);chooseBase(w);updateLayout(w,false);planAccessProject(w);planMineSite(w);
   if(g.shelterProject!=null&&!g.shelterProject.terminal()&&now-g.shelterProgressAt>=4800
      &&workers.values().stream().noneMatch(x->x.group==g&&x.task!=null&&x.selected!=null&&x.selected.offer().target().startsWith("engineering:"+g.shelterProject.id()+":"))){
     if(WorkshopShelter.retainIncomplete(g.shelterProject)){
       if(now-g.shelterStallReportAt>=1200){
         g.shelterStallReportAt=now;
         report(w,"SHELTER_WORK_RETAINED","project="+g.shelterProject.id()+" placed="+g.shelterProject.count(EngineeringProject.State.PLACED)+" pending="+g.shelterProject.pending().size()+" reason=no_verified_build_progress");
       }
     }else{
       for(var cell:g.shelterProject.pending())g.shelterProject.block(g.shelterProject.id(),cell.cell(),EngineeringProject.State.INVALIDATED);
       report(w,"SHELTER_OPPORTUNITY_EXPIRED","project="+g.shelterProject.id()+" placed="+g.shelterProject.count(EngineeringProject.State.PLACED)+" reason=no_verified_build_progress");
     }
   }
   planShelter(w);planLighting(w);
   var shared=new HashMap<String,Integer>();var inbound=new HashMap<String,Integer>();var cargo=new HashSet<String>();var pendingCargo=new HashMap<String,Map<String,Integer>>();var stale=new HashSet<String>();var members=new ArrayList<FoodSecurityAdvisor.Member>();int n=0,heldSeeds=0,sharedSeeds=0,basicReady=0,ironReady=0,armed=0,shieldReady=0,chestReady=0,rangedReady=0,ingots=0,threatened=0,deepReady=0,buckets=0;boolean ironEvidence=false,bowEvidence=false,ammoEvidence=false,stoneStock=false;
   for(var x:workers.values())if(x.group==g&&live(x)){n++;var inv=x.actor.inventory().stage();var actual=CraftBackend.plainStock(inv);var transferableStock=new HashMap<String,Integer>();var cargoItems=new HashSet<String>();heldSeeds+=count(actual,"minecraft:wheat_seeds");ingots+=count(actual,"minecraft:iron_ingot");buckets+=count(actual,"minecraft:bucket")+count(actual,"minecraft:water_bucket");
     if(x.actor.getMainHandItem().is(Items.BUCKET)||x.actor.getMainHandItem().is(Items.WATER_BUCKET))buckets++;
     for(int i=0;i<inv.getContainerSize();i++){
       var stack=inv.getItem(i);if(stack.isEmpty()||!stack.getComponentsPatch().isEmpty()||!cargoItems.add(item(stack)))continue;
       String cat=category(x,stack);if(cat==null)continue;
       int transferable=excess(count(actual,item(stack)),reserve(x,stack,inv),Integer.MAX_VALUE);
       if(transferable<=0)continue;
       transferableStock.put(item(stack),transferable);
       inbound.merge(cat,transferable*(cat.equals("food")?nutrition(x,item(stack)):1),Integer::sum);
       cargo.add(cat);pendingCargo.computeIfAbsent(cat,k->new TreeMap<>()).put(item(stack),stack.getMaxStackSize());
     }var asset=observeAssets(x);
     if(asset!=null)g.knowledge.publish(new OrganizationKnowledge.Member(x.actor.getUUID(),x.interactionGeneration,asset.at(),transferableStock));
     ironEvidence|=count(actual,"minecraft:raw_iron")+count(actual,"minecraft:iron_ingot")>0;
      stoneStock|=count(actual,"minecraft:cobblestone")+count(actual,"minecraft:cobbled_deepslate")>0;
     boolean basic=asset!=null?asset.capabilities().contains("basic_pick"):supports(x,Blocks.STONE.defaultBlockState()),
       iron=asset!=null?asset.capabilities().contains("iron_pick"):ironOreTool(x),
       weapon=asset!=null?asset.capabilities().contains("weapon"):weapon(x);
     if(asset!=null?asset.capabilities().contains("ranged"):x.actor.inventory().bowReady(x.actor))rangedReady++;
     bowEvidence|=x.actor.inventory().hasPlainBow(x.actor)||count(actual,"minecraft:string")>=3;
     ammoEvidence|=count(actual,"minecraft:arrow")>0||count(actual,"minecraft:flint")>0&&count(actual,"minecraft:feather")>0;
     if(basic)basicReady++;if(iron)ironReady++;if(weapon)armed++;
     if(asset!=null?asset.capabilities().contains("shield"):equipmentReady(x,"shield"))shieldReady++;
     if(asset!=null?asset.capabilities().contains("chest_armor"):equipmentReady(x,"chest_armor"))chestReady++;
     if(asset!=null?asset.capabilities().contains("deep_pick"):deepTool(x))deepReady++;
     if(x.cachedThreat!=null&&x.cachedThreat.isAlive())threatened++;
     members.add(new FoodSecurityAdvisor.Member(x.actor.hunger,heldNutrition(x,inv),basic,weapon));}
   for(var wh:g.warehouses.values()){
     if(!g.stock.fresh(wh.store(),now,STOCK_AGE)){stale.add(wh.category());continue;}
     sharedSeeds+=g.stock.available(wh.store(),"minecraft:wheat_seeds",now,STOCK_AGE);
     ingots+=g.stock.available(wh.store(),"minecraft:iron_ingot",now,STOCK_AGE);
     ironEvidence|=g.stock.available(wh.store(),"minecraft:raw_iron",now,STOCK_AGE)+g.stock.available(wh.store(),"minecraft:iron_ingot",now,STOCK_AGE)>0;
     stoneStock|=g.stock.available(wh.store(),"minecraft:cobblestone",now,STOCK_AGE)+g.stock.available(wh.store(),"minecraft:cobbled_deepslate",now,STOCK_AGE)>0;
     int free=0;for(var item:wh.observed().keySet())free+=g.stock.available(wh.store(),item,now,STOCK_AGE)*(wh.category().equals("food")?nutrition(w,item):1);shared.merge(wh.category(),free,Integer::sum);
   }
   if(n==0)return;
   var needs=FoodSecurityAdvisor.evaluate(members,shared.getOrDefault("food",0),g.farm.planted(),2400,600);
   // Only ordinary FULL settlements get phased development admission. The
   // registered table is organizational evidence, not a native action permit.
   var development=g.profile==DelegationProfile.FULL&&!g.cx0?DevelopmentBudget.assess(n,
      g.board.site("table").isPresent(),basicReady,ironReady,
      (int)members.stream().filter(m->m.hunger()<=12&&m.heldNutrition()==0).count()):null;
   if(g.commitments.developmentBudget(development)&&development!=null)
     report(w,"L1_DEVELOPMENT_BUDGET","group="+g.id+" stage="+development.stage()+" food_pressure="+development.foodPressure()+" limits="+new TreeMap<>(development.limits())+" basic="+basicReady+" ore_tools="+ironReady);

   int mineralSites=(int)g.resources.values().stream().filter(r->MiningResources.mineral(r.state())!=null).count();
   int ironSites=(int)g.resources.values().stream().filter(r->r.output().equals("minecraft:raw_iron")).count();
   var coverage=CollectiveWorkAdvisor.coverage(n,mineralSites,Math.max(ironSites,ironEvidence?1:0),threatened,!g.water.isEmpty(),g.observedMap.size());
   g.coverage=coverage;g.confirmedShared=Map.copyOf(shared);g.inbound=Map.copyOf(inbound);
   var committedInbound=new HashMap<String,Integer>();
   for(var owner:workers.values())if(owner.group==g&&live(owner)){
     var c=owner.selected;
     if(c==null||c.item()==null)continue;
     int qty=committedDelivery(owner,now);
     if(qty>0){
       var role=describe(owner,c).role();
       if(role!=null)committedInbound.merge(role,qty*(role.equals("food")?nutrition(owner,c.item()):1),Integer::sum);
     }
   }
   var projected=CollectiveWorkAdvisor.projected(shared,committedInbound);
   int basicGap=Math.max(0,coverage.basic()-basicReady);
   int sharedPicks=0,heldSurplus=0;
   for(var wh:g.warehouses.values())if(wh.category().equals("general")&&g.stock.fresh(wh.store(),now,STOCK_AGE))
     for(String key:List.of("minecraft:wooden_pickaxe","minecraft:stone_pickaxe"))sharedPicks+=g.stock.available(wh.store(),key,now,STOCK_AGE);
   for(var peer:workers.values())if(peer.group==g&&live(peer)){
     var inv=peer.actor.inventory().stage();var actual=CraftBackend.plainStock(inv);
     for(String key:List.of("minecraft:wooden_pickaxe","minecraft:stone_pickaxe")){
       var st=new ItemStack(key.equals("minecraft:wooden_pickaxe")?Items.WOODEN_PICKAXE:Items.STONE_PICKAXE);
       heldSurplus+=Math.max(0,count(actual,key)-reserve(peer,st,inv));
     }
   }
   g.toolGap=CollectiveServiceAdvisor.toolDeficit(coverage.basic(),basicReady,sharedPicks);g.toolInbound=heldSurplus;
   boolean stoneOpportunity=stoneStock||g.resources.values().stream().anyMatch(r->now>=r.at()&&now-r.at()<=400&&mineStone(r.state()));
   var tableSite=g.board.site("table").orElse(null);
   boolean tableReady=tableSite!=null&&known(w,tableSite)&&land(w,tableSite)&&w.level.getBlockState(tableSite).is(Blocks.CRAFTING_TABLE);
   int upgradeTarget=CollectiveWorkAdvisor.upgradeCoverage(coverage,basicReady>0,stoneOpportunity,tableReady);
   int ironGap=Math.max(0,upgradeTarget-ironReady),weaponGap=Math.max(0,coverage.armed()-armed);
   int materialTarget=basicGap+weaponGap+Math.max(1,n/2),mineralTarget=basicGap+ironGap+Math.max(1,n/2);
   // Projected cargo moderates new acquisition only. All withdrawal/aid/reservation paths still use actual warehouse stock.
   g.aidFloor=Map.of("food",needs.sharedNutrition(),"materials",needs.materialUnits(),"minerals",needs.mineralUnits(),"general",Math.max(1,n));
   var demandTargets=Map.of("food",needs.sharedNutrition(),"materials",materialTarget,"minerals",mineralTarget);
   var demandAdvice=new TreeMap<String,StrategicStockAdvisor.Assessment>();
   for(var target:demandTargets.entrySet()){
     String role=target.getKey();
     demandAdvice.put(role,MinecraftKnowledge.stockDemand(new StrategicStockAdvisor.Input(target.getValue(),
       shared.getOrDefault(role,0),committedInbound.getOrDefault(role,0),!stale.contains(role),!role.equals("food"))));
   }
   if(!demandAdvice.equals(g.strategicStock)){
     for(var entry:demandAdvice.entrySet()){
       var before=g.strategicStock.get(entry.getKey());var demand=entry.getValue();
       if(before==null||before.state()!=demand.state())report(w,"L1_STOCK_STATE","category="+entry.getKey()+" state="+demand.state()+" actual_deficit="+demand.actualDeficit()+" acquisition_deficit="+demand.acquisitionDeficit()+" confirmed_free="+demand.confirmedFree()+" inbound="+demand.transferableInbound()+" observation_complete="+demand.completeObservation());
     }
   }
   g.strategicStock=Map.copyOf(demandAdvice);
   g.committedInbound=Map.copyOf(committedInbound);
   g.foodNeed=demandAdvice.get("food").actualDeficit();
   g.materialNeed=demandAdvice.get("materials").acquisitionDeficit();
   g.mineralNeed=demandAdvice.get("minerals").acquisitionDeficit();
   boolean bucketReady=buckets>0;
   if(g.bucketReady!=bucketReady)report(w,"FARM_BUCKET_GATE","ready="+bucketReady+" held_buckets="+buckets+" existing_plots="+g.farm.snapshot().size());
   g.bucketReady=bucketReady;
   boolean naturalWater=g.water.entrySet().stream().anyMatch(e->now>=e.getValue()&&now-e.getValue()<=1200);
   int previousPlots=g.desiredPlots;
   int existingPlots=g.farm.snapshot().size();
   // Preserve legacy profile behavior; ordinary FULL distinguishes an actual
   // water observation from an existing dry pilot below.
   g.desiredPlots=SurvivalDevelopment.plotTarget(bucketReady,naturalWater||existingPlots>0,needs.desiredPlots(),existingPlots);g.memberCount=n;
   if(development!=null){
     // Existing dry wheat is not evidence of a water source. A single pilot
     // may start with real seeds and a registered table; no dry expansion.
     g.desiredPlots=SurvivalDevelopment.earlyPlotTarget(bucketReady,naturalWater,needs.desiredPlots(),existingPlots,previousPlots,
       heldSeeds>0&&g.board.site("table").isPresent());
     g.desiredPlots=development.plotTarget(g.desiredPlots,existingPlots);
   }
   if(previousPlots!=g.desiredPlots)report(w,"FARM_DEVELOPMENT","target="+g.desiredPlots+" bucket="+bucketReady+" observed_water="+naturalWater+" existing="+existingPlots);
   if(g.heldSeeds!=heldSeeds||g.sharedSeeds!=sharedSeeds)report(w,"FARM_SEED_SUPPLY","held="+heldSeeds+" shared_available="+sharedSeeds+" target="+CultivationSupplyAdvisor.target(g.desiredPlots,g.farm.planted()));
   g.heldSeeds=heldSeeds;g.sharedSeeds=sharedSeeds;
   var planningStock=new HashMap<>(projected);
   planningStock.put("food",shared.getOrDefault("food",0)); // food security requires accessible stock, not projected delivery
   var goals=new ArrayList<>(portfolio(n,WarehouseNetwork.categories(g.board.snapshot().keySet()),planningStock,cargo,stale,Map.of("food",needs.sharedNutrition(),"materials",materialTarget,"minerals",mineralTarget)));
   goals.removeIf(goal->goal.purpose()==Purpose.EQUIP||goal.purpose()==Purpose.SURVEY||goal.purpose()==Purpose.INFRASTRUCTURE);
   goals.removeIf(goal->goal.purpose()==Purpose.SUPPLY&&demandAdvice.containsKey(goal.subject())&&
      demandAdvice.get(goal.subject()).state()!=StrategicStockAdvisor.State.ACQUIRE);
   if(g.foodNeed>0&&goals.stream().noneMatch(goal->goal.key().equals("SUPPLY:food")))
     goals.add(new Goal(Purpose.SUPPLY,"food",Math.min(4,g.foodNeed),76,false,Math.max(1,(n+2)/3),g.foodNeed));
   var retentions=new HashMap<UUID,StrategicContinuity.Retention>();

   if(workers.values().stream().anyMatch(x->x.group==g&&live(x)&&(needsEscape(x)||x.returnJourney!=null&&escapeTrip(x.selected))))goals.add(new Goal(Purpose.INFRASTRUCTURE,"escape",1,120,false,Math.min(2,n)));
   if(g.accessProject!=null&&!g.accessProject.terminal())goals.add(new Goal(Purpose.INFRASTRUCTURE,"access",g.accessProject.batchQuantity(4),g.accessProject.pending().stream().anyMatch(x->x.expected().equals("minecraft:air"))?92:58,false,Math.min(2,g.accessProject.pending().size()),g.accessProject.pending().size()));
   if(g.shelterProject!=null&&!g.shelterProject.terminal())goals.add(new Goal(Purpose.INFRASTRUCTURE,"shelter",g.shelterProject.batchQuantity(4),SurvivalEngineering.shelterPriority(w.level.getDayTime()),false,1,g.shelterProject.pending().size()));
   if(g.lightProject!=null&&!g.lightProject.terminal())goals.add(new Goal(Purpose.INFRASTRUCTURE,"lighting",g.lightProject.batchQuantity(2),SurvivalEngineering.lightPriority(w.level.getDayTime()),false,1,g.lightProject.pending().size()));
   if(basicGap>0)goals.add(new Goal(Purpose.EQUIP,"basic_pick",1,88,false,basicGap,basicGap));
   if(g.toolGap>0&&g.board.site("table").isPresent()&&g.board.snapshot().keySet().stream().anyMatch(k->WarehouseNetwork.category(k).equals("general")))
     goals.add(new Goal(Purpose.SUPPLY,"tools",Math.min(2,g.toolGap),89,true,1,g.toolGap));
   if(ironGap>0&&basicReady>ironReady)goals.add(new Goal(Purpose.EQUIP,"pick",1,87,false,ironGap,ironGap));
   if(!g.bucketReady&&ironReady>0&&g.board.site("furnace").isPresent())goals.add(new Goal(Purpose.EQUIP,"bucket",1,86,false,1,1));
   if(weaponGap>0)goals.add(new Goal(Purpose.EQUIP,"weapon",1,threatened>0?85:63,false,weaponGap,weaponGap));
   if(rangedReady==0&&bowEvidence&&ammoEvidence)goals.add(new Goal(Purpose.EQUIP,"ranged",1,threatened>0?72:54,false,1,1));
   var protection=EquipmentAdvisor.coverage(n,threatened,ingots>0);
   int shieldGap=Math.max(0,Math.min(ingots,protection.shields()-shieldReady));
   // Shield material takes priority. Armor production only when current refined supply supports it.
   int chestGap=Math.max(0,Math.min(Math.max(0,ingots-shieldGap-2)/8,protection.chestArmor()-chestReady));
   if(shieldGap>0)goals.add(new Goal(Purpose.EQUIP,"shield",1,threatened>0?82:61,false,1,shieldGap));
   if(chestGap>0)goals.add(new Goal(Purpose.EQUIP,"chest_armor",1,threatened>0?78:57,false,1,chestGap));
   boolean missingWood=g.materialNeed>0&&g.resources.values().stream().noneMatch(x->x.state().is(BlockTags.LOGS)&&now>=x.at()&&now-x.at()<=400);
   boolean missingSeed=g.farm.planted()<g.desiredPlots&&heldSeeds+sharedSeeds==0&&g.seeds.values().stream().noneMatch(at->now>=at&&now-at<=400);
   boolean missingMineral=g.mineralNeed>0&&g.resources.values().stream().noneMatch(x->MiningResources.mineral(x.state())!=null&&now>=x.at()&&now-x.at()<=400);
   int stalled=(int)workers.values().stream().filter(x->x.group==g&&live(x)&&x.task==null&&x.idleSince>=0&&now-x.idleSince>=40
       &&Set.of(IdleWorkAdvisor.Reason.NO_ELIGIBLE_GOAL,IdleWorkAdvisor.Reason.NO_LOCAL_OFFER,IdleWorkAdvisor.Reason.GOAL_CAPACITY,IdleWorkAdvisor.Reason.SCOPE_MISMATCH,IdleWorkAdvisor.Reason.CANDIDATE_COOLDOWN).contains(x.idleReason)).count();
   boolean foodSearch=g.foodNeed>0&&g.resources.values().stream().noneMatch(x->now>=x.at()&&now-x.at()<=400&&
       x.state().is(Blocks.SWEET_BERRY_BUSH));
   // Resource observation is not proof of accessible supply. When members
   // actually stall with outstanding needs, keep a bounded search option.
   boolean stalledNeed=stalled>0&&(g.materialNeed>0||g.mineralNeed>0||g.foodNeed>0);
   g.explorationPressure=missingWood||stalled>0&&(missingSeed||missingMineral||foodSearch)||stalledNeed;
   boolean informationGap=missingWood||missingSeed||missingMineral||foodSearch||stalledNeed||bucketReady&&g.water.isEmpty()&&g.farm.planted()<g.desiredPlots;
   int surveyLimit=CommissioningAdvisor.surveyLimit(CollectiveServiceAdvisor.surveyLimit(n,informationGap,g.profile==DelegationProfile.EXPLORATION,g.observedMap.size()),n,g.profile==DelegationProfile.EXPLORATION,g.board.site("table").isPresent());
   g.surveyLimit=surveyLimit;
   if(surveyLimit>0)goals.add(new Goal(Purpose.SURVEY,"frontier",1,g.explorationPressure?Math.max(coverage.surveyPriority(),86):coverage.surveyPriority(),false,surveyLimit));
   if(workers.values().stream().anyMatch(x->x.group==g&&live(x)&&terrainDeficit(x)>0))
     goals.add(new Goal(Purpose.SUPPLY,"terrain",4,68,false,Math.max(1,(n+7)/8)));
   final boolean heatEvidence=basicReady>0||ironEvidence||g.resources.values().stream().anyMatch(x->x.output().equals("minecraft:raw_iron"));
   goals.removeIf(goal->goal.purpose()==Purpose.FACILITY&&(
     (goal.subject().equals("food")||goal.subject().equals("minerals")||goal.subject().equals("general"))&&!cargo.contains(goal.subject())
     ||goal.subject().equals("furnace")&&!heatEvidence));

   if(g.toolGap>0&&basicReady>0&&g.board.site("table").isPresent()&&g.board.snapshot().keySet().stream().noneMatch(k->WarehouseNetwork.category(k).equals("general"))
       &&goals.stream().noneMatch(goal->goal.key().equals("FACILITY:general")))
     goals.add(new Goal(Purpose.FACILITY,"general",1,70,false,1,1));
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
    boolean pairPending=workers.values().stream().anyMatch(x->x.group==g&&live(x)&&x.breedingPlan!=null
     &&g.commitments.current(x.actor.getUUID()).filter(m->x.breedingPlan.live(m.id(),now)).isPresent());
   if(pairPending||g.livestockSeen>=0&&now-g.livestockSeen<=200)goals.add(new Goal(Purpose.HUSBANDRY,"local_breeding",1,pairPending?83:64,false,1));
   var stumps=g.forest.opportunities(now);
   if(!stumps.isEmpty())goals.add(new Goal(Purpose.REFOREST,"renewal",1,69,false,Math.min(2,stumps.size()),stumps.size()));
   int mature=(int)g.farm.snapshot().stream().filter(plot->plot.stage()==FarmLedger.Stage.MATURE&&now-plot.observedAt()<=400).count();
   var cultivation=cultivate(n,g.desiredPlots,g.farm.planted());
   if(mature>0){
     int missing=Math.max(0,g.desiredPlots-g.farm.planted()),need=missing+mature;
     goals.add(new Goal(Purpose.CULTIVATE,"food",Math.min(2,need),87,false,Math.min(need,Math.max(1,(n+3)/4)),need));
   }else if(cultivation.isPresent()){
      var goal=cultivation.orElseThrow();
      // A real population food deficit makes its renewable production
      // prerequisites useful. Existing capacity and exact soil admission remain.
      int priority=FoodSecurityAdvisor.cultivationPriority(goal.priority(),needs.personalDeficit(),n);
      if(development!=null)priority=development.cultivationPriority(priority,false);
      goals.add(new Goal(goal.purpose(),goal.subject(),goal.quantity(),priority,goal.delivery(),goal.concurrency(),goal.ceiling()));
    }
   // L1 values a tool unlock once local evidence shows the opportunity or an established iron-processing facility.
   if(deepReady==0&&g.board.site("furnace").isPresent()&&(ironEvidence||g.resources.values().stream().anyMatch(x->x.output().equals("minecraft:raw_iron")||x.state().is(Blocks.DIAMOND_ORE)||x.state().is(Blocks.DEEPSLATE_DIAMOND_ORE)||x.state().is(Blocks.GOLD_ORE)||x.state().is(Blocks.DEEPSLATE_GOLD_ORE))))goals.add(new Goal(Purpose.EQUIP,"deep_pick",1,77,false,1,1));
   g.relayAdvice=RelayAdvisor.advise(g.warehouses.values().stream().map(wh->{
      boolean fresh=g.stock.fresh(wh.store(),now,STOCK_AGE)&&!g.relayLocks.locked(wh.store(),now);
      var free=new HashMap<String,Integer>();if(fresh)for(String item:wh.observed().keySet())free.put(item,g.stock.available(wh.store(),item,now,STOCK_AGE));
      return new RelayAdvisor.Store(wh.store(),wh.role(),fresh,g.emptySlots.getOrDefault(wh.store(),0),free);
    }).toList()).stream().filter(proposal->pendingCargo.containsKey(proposal.category())).toList();
    var activeRelays=g.relayLocks.active(now);
    var occupiedEndpoints=new HashSet<UUID>();
    for(var lease:activeRelays){occupiedEndpoints.add(lease.source());occupiedEndpoints.add(lease.destination());}
    var policyRelays=g.relayAdvice.stream().filter(proposal->g.profile.permits(new Goal(Purpose.REBALANCE,proposal.category(),1,66,true,1))).toList();
    int relayOpportunities=MinecraftKnowledge.relayOpportunities(new MinecraftKnowledge.RelayOpportunities(policyRelays,occupiedEndpoints,g.relayLocks.capacity()));
    int relayLimit=g.relayPolicy.admissionLimit(n,activeRelays.size(),relayOpportunities);
    if(relayLimit!=g.relayLocks.admissionLimit()){
      g.relayLocks.setAdmissionLimit(relayLimit);
      report(w,"L1_RELAY_POLICY","members="+n+" active="+activeRelays.size()+" disjoint_candidates="+relayOpportunities+" admission_limit="+relayLimit);
    }
    if(activeRelays.size()<relayLimit)for(String category:policyRelays.stream().map(RelayAdvisor.Proposal::category).distinct().toList())
      goals.add(new Goal(Purpose.REBALANCE,category,1,66,true,1));
    // A reserved or paid haul remains an existing obligation, not a fresh offer.
    for(var owner:workers.values())if(owner.group==g&&live(owner)&&owner.relay!=null){
      var r=owner.relay;var m=g.commitments.current(owner.actor.getUUID()).orElse(null);
      if(m!=null&&m.id().equals(r.mission())&&g.relayLocks.retains(r.lease(),r.ticket(),now)&&
        warehouseLive(owner,r.from())&&warehouseLive(owner,r.to())&&!playerUsing(owner,r.from())&&!playerUsing(owner,r.to()))
        StrategicContinuity.retainNative(m,StrategicContinuity.Reason.RESERVED_OR_PAID_HAUL,true,g.profile.permits(m.goal()))
          .ifPresent(retention->retentions.put(m.id(),retention));
    }
    if(g.aidRequest!=null){
      if(g.aidRequest.open(now))goals.add(PlayerAidAdvisor.goal(g.aidRequest));
      else if(g.aidRequest.state()==PlayerAidRequest.State.EXPIRED&&!g.aidRequest.id().equals(g.aidExpiryReported)){
        g.aidExpiryReported=g.aidRequest.id();
        report(w,"PLAYER_AID_EXPIRED","request="+g.aidRequest.id()+" player="+g.aidRequest.player()+" remaining="+g.aidRequest.remaining());
      }
    }
    // Native heat already loaded under a valid mission remains payable work,
    // but does not reopen the same objective to unrelated new members.
    var pending=g.heat;
    if(pending!=null){
      var owner=workers.get(pending.work().actor());
      var active=g.commitments.current(pending.work().actor()).orElse(null);
      if(owner!=null&&owner.group==g)
        paidHeatRetention(owner,active).ifPresent(retention->retentions.put(retention.mission(),retention));
    }
    // Forecast may suppress new acquisition. A currently admitted local slice
    // may settle without opening another acquisition task. Subsequent work
    // returns to normal admission, including delivery of physically held cargo.
    for(var owner:workers.values())if(owner.group==g&&live(owner)&&owner.task!=null){
      var m=g.commitments.current(owner.actor.getUUID()).orElse(null);
      if(m==null||retentions.containsKey(m.id())||!Objects.equals(m.id(),owner.taskMission))continue;
      boolean lease=ledger.current(owner.actor.getUUID()).filter(owner.task::equals).isPresent()&&owner.intent!=null&&
         owner.intent.mission().equals(m.id())&&owner.intent.owns(owner.task.id());
      StrategicContinuity.finishLocalSlice(m,owner.task.id(),demandAdvice.get(m.goal().subject()),lease,g.profile.permits(m.goal()))
        .ifPresent(retention->retentions.put(m.id(),retention));
    }
    for(var entry:retentions.entrySet())if(!entry.getValue().equals(g.retainedMissions.get(entry.getKey()))){
      var r=entry.getValue();report(w,"L1_MISSION_RETAINED","mission_ref="+r.mission()+" actor="+r.actor()+" goal="+r.goal()+" reason="+r.reason()+" task="+r.task().map(UUID::toString).orElse("mission"));
      if(r.reason()==StrategicContinuity.Reason.PAID_HEAT)report(w,"HEAT_GOAL_RETAINED","mission_ref="+r.mission()+" goal="+r.goal()+" owner_only=true");
      if(r.reason()==StrategicContinuity.Reason.RESERVED_OR_PAID_HAUL)report(w,"RELAY_GOAL_RETAINED","mission_ref="+r.mission()+" goal="+r.goal()+" owner_only=true");
    }
    g.retainedMissions=Map.copyOf(retentions);
    if(technology(w)){
     var stage=technologyStage(w);
     var held=CraftBackend.plainStock(w.actor.inventory().stage());
     g.mineralNeed=TechnologyProgress.mineralDeficit(stage,held);
     g.desiredPlots=0; // Explicit delegation, not a change to survival or cultivation rules.
     var primary=TechnologyProgress.goal(stage);
     goals.removeIf(goal->!(goal.key().equals("INFRASTRUCTURE:escape")
       ||stage!=TechnologyProgress.Stage.COMPLETE&&(goal.purpose()==Purpose.INFRASTRUCTURE||goal.key().equals("SUPPLY:terrain"))
       ||goal.key().equals("SUPPLY:food")&&heldNutrition(w,w.actor.inventory().stage())<nutritionNeed(w.actor.hunger,8)));
     primary.ifPresent(goals::add);
     if(stage!=TechnologyProgress.Stage.COMPLETE){
       g.surveyLimit=Math.max(1,g.surveyLimit);
       g.explorationPressure=true;
       goals.add(new Goal(Purpose.SURVEY,"frontier",1,68,false,1));
     }
   }
   if(development!=null)goals.replaceAll(development::focus);
   var nextGoals=g.profile.filter(goals);
    if(!nextGoals.equals(g.goals))report(w,"L1_GOALS","group="+g.id+" goals="+nextGoals.stream().map(Goal::key).sorted().collect(java.util.stream.Collectors.joining(",")));
    publishPortfolio(w,nextGoals,"demand_analysis");
   planFacilitySlots(w);ensureTableTask(w);g.preparationsDirty=true;
   if(now-g.lastWorkload>=100){
     g.lastWorkload=now;
     var assignments=g.commitments.active().stream().map(SettlementCommitments.Mission::goal).toList();
     report(w,"L2_WORKLOAD","group="+g.id+" members="+n+" assigned="+assignments.size()+" lanes="+CollectiveWorkAdvisor.workload(assignments)
       +" basic="+basicReady+"/"+coverage.basic()+" iron="+ironReady+"/"+upgradeTarget+" armed="+armed+"/"+coverage.armed()
       +" shields="+shieldReady+"/"+protection.shields()+" chest_armor="+chestReady+"/"+protection.chestArmor()+" refined_iron="+ingots+" stalled="+stalled+" exploration_pressure="+g.explorationPressure+" survey_limit="+surveyLimit+" map_live="+g.observedMap.size()+" map_history="+g.observedMap.historicalSize()+" peer_reobservations="+g.observedMap.peerReobservations()+" tool_gap="+g.toolGap+" tool_inbound="+g.toolInbound+" shared="+g.confirmedShared+" inbound="+g.inbound+" committed_inbound="+g.committedInbound);
   }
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
       if(stack.is(Items.BOW)||stack.is(Items.ARROW))product="ranged";
       if(stack.getItem() instanceof net.minecraft.world.item.ShieldItem)product="shield";
       if(stack.getItem() instanceof net.minecraft.world.item.ArmorItem&&w.actor.getEquipmentSlotForItem(stack)==EquipmentSlot.CHEST)product="chest_armor";
       if(stack.is(Items.TORCH))product="torch";
       if(stack.getItem() instanceof net.minecraft.world.item.HoeItem)product="hoe";
       if(stack.is(Items.WHEAT_SEEDS))product="seed";
       if(stack.is(Items.BUCKET)||stack.is(Items.WATER_BUCKET))product="bucket";
       if(stack.is(net.minecraft.tags.ItemTags.SAPLINGS))product="sapling";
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
 private static boolean miningMission(Goal g){return g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")||g.purpose()==Purpose.EQUIP&&(g.subject().equals("basic_pick")||g.subject().equals("pick")||g.subject().equals("deep_pick")||g.subject().equals("iron_pickaxe"));}
 private static boolean districtTrip(Candidate c){return c.offer().kind()==WorkDirector.Kind.SCOUT&&c.offer().target().startsWith("district-trip:");}
 private static boolean mineDistrictTrip(Candidate c){
   return c!=null&&districtTrip(c)&&c.offer().target().contains(":mine-service:");
 }
 private static UUID mineDistrictProject(Candidate c){
   if(!mineDistrictTrip(c))return null;
   try{var fields=c.offer().target().split(":");return UUID.fromString(fields[fields.length-3]);}
   catch(RuntimeException bad){return null;}
 }
 private static String leadIdentity(Candidate c){
   if(!directedTrip(c))return null;
   String target=c.offer().target();int last=target.lastIndexOf(':');
   return last<0?target:target.substring(0,last);
 }
 private static boolean directedTrip(Candidate c){return expedition(c)||districtTrip(c);}
 private static BlockPos districtDestination(Candidate c){
   try{var fields=c.offer().target().split(":");return BlockPos.of(Long.parseLong(fields[fields.length-2]));}
   catch(RuntimeException bad){return null;}
 }
 private BlockPos nextDistrictLeg(Worker w,BlockPos dest){return nextDistrictLeg(w,dest,false);}
 private BlockPos nextDistrictLeg(Worker w,BlockPos dest,boolean exact){
   var origin=w.actor.blockPosition();long now=w.level.getGameTime();
   var path=w.group.travel.route(origin,q->exact?q.equals(dest):q.distSqr(dest)<=16,q->inside(w,q),now,512);
   BlockPos next=null;
   for(var q:path){
     if(q.distSqr(origin)>64)break;
     if(!expeditionStand(w,q))break;
     if(ExpeditionHints.approachCost(resourceCell(q),resourceCell(dest))+0.5<ExpeditionHints.approachCost(resourceCell(origin),resourceCell(dest)))next=q;
   }
   if(next!=null)return next;
   return w.group.observedMap.stands(now,c->inside(w,pos(c))).stream().map(SettlementSession::pos)
     .filter(q->q.distSqr(origin)>=4&&q.distSqr(origin)<=64&&ExpeditionHints.approachCost(resourceCell(q),resourceCell(dest))+0.5<ExpeditionHints.approachCost(resourceCell(origin),resourceCell(dest)))
     .sorted(Comparator.comparingDouble((BlockPos q)->q.distSqr(dest)).thenComparingLong(BlockPos::asLong))
     .limit(12).filter(q->expeditionStand(w,q)).findFirst().orElse(null);
 }
 /** L0 proposes service stances; L4 admits only observed, currently
  * usable waypoints. The saved destination remains the effect cell. */
 private Set<VoxelTerrain.Cell> facilityEffects(Worker w){
   return Set.copyOf(intendedFacilityCells(w.group).values());
 }
 private List<VoxelTerrain.Cell> facilityPoses(Worker w,BlockPos effect){
   var cell=resourceCell(effect);
   return MinecraftKnowledge.reach(ReachAdvisor.PLACEMENT,new ReachAdvisor.Query(cell,cell,w.actor.getEyePosition().y-w.actor.getY(),3.0,Set.of(),List.copyOf(facilityEffects(w))))
     .orElseThrow().stream().map(ReachAdvisor.Candidate::station).toList();
 }
 private boolean facilityWaypoint(Worker w,BlockPos q){
   return InteractionPoseAdvisor.clearOfEffects(resourceCell(q),facilityEffects(w))&&land(w,q)&&expeditionStand(w,q);
 }
 private boolean leadAllowed(Worker w,String lead,BlockPos next,boolean resource){
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   // Directed offers for a different organization goal are prospective,
   // not a continuation of this mission's retired/visited lead history.
   // The actual current goal is still checked by allowed() and processLive().
   if(mission==null)return true;
   String prefix=(resource?"resource-trip:":"district-trip:")+mission.goal().key()+":";
   return !lead.startsWith(prefix)||w.leadContinuity.allowed(mission.id(),lead,next.toShortString(),resource);
 }
 private BlockPos nextFacilityLeg(Worker w,BlockPos effect,String lead){
   var origin=w.actor.blockPosition();var from=resourceCell(origin);var poses=facilityPoses(w,effect);
   if(poses.isEmpty())return null;
   var candidates=new HashSet<>(poses);
   // Correct even when already standing on the intended effect, or when a
   // nearby pose has a blocked sight line. Do not require distance to the
   // effect itself to decrease.
   var direct=poses.stream().map(SettlementSession::pos)
      .filter(q->!q.equals(origin)&&q.distSqr(origin)<=64&&leadAllowed(w,lead,q,false)&&ledger.free(claim(w,q)))
      .filter(q->!w.cooldown.containsKey("SCOUT:"+lead+":"+q.asLong()))
      .sorted(Comparator.comparingDouble((BlockPos q)->q.distSqr(origin)+2*Math.abs(q.getY()-effect.getY()))
        .thenComparingDouble(q->q.distSqr(effect)).thenComparingLong(BlockPos::asLong))
      .filter(q->facilityWaypoint(w,q)).findFirst().orElse(null);
   if(direct!=null)return direct;
   var reserved=facilityEffects(w);
   var path=w.group.travel.route(origin,q->candidates.contains(resourceCell(q)),
      q->inside(w,q)&&InteractionPoseAdvisor.clearOfEffects(resourceCell(q),reserved),w.level.getGameTime(),512);
   BlockPos next=null;
   for(var q:path){
     if(q.distSqr(origin)>64||!facilityWaypoint(w,q))break;
     if(!q.equals(origin)&&leadAllowed(w,lead,q,false)&&ledger.free(claim(w,q)))next=q;
   }
   if(next!=null)return next;
   double before=InteractionPoseAdvisor.remaining(from,poses);
   return w.group.observedMap.stands(w.level.getGameTime(),c->inside(w,pos(c))).stream().map(SettlementSession::pos)
     .filter(q->!q.equals(origin)&&q.distSqr(origin)<=64&&leadAllowed(w,lead,q,false)&&ledger.free(claim(w,q))
       &&InteractionPoseAdvisor.remaining(resourceCell(q),poses)+.5<before)
     .sorted(Comparator.comparingDouble((BlockPos q)->InteractionPoseAdvisor.remaining(resourceCell(q),poses)).thenComparingLong(BlockPos::asLong))
     .limit(16).filter(q->facilityWaypoint(w,q)).findFirst().orElse(null);
 }
 private static boolean deliveryGoal(Goal goal){return goal.purpose()==Purpose.DELIVER||goal.purpose()==Purpose.SUPPLY&&goal.delivery();}
 /** A travel hint must be useful for at least one actual carried item.
  * If capacity is stale, travel may establish fresh evidence; a freshly
  * observed full store is not a useful deposit destination. */
 private boolean depositOpportunity(Worker w,Warehouse storage){
   var store=capacityStore(w,storage,w.level.getGameTime());
   var inv=w.actor.inventory().stage();var stock=CraftBackend.plainStock(inv);
   for(int i=0;i<inv.getContainerSize();i++){
     var st=inv.getItem(i);
     if(!st.isEmpty()&&st.getComponentsPatch().isEmpty()&&storage.category().equals(category(w,st))
         &&WarehouseCapacityAdvisor.mayApproachForDeposit(store,storage.category(),item(st),
            excess(count(stock,item(st)),reserve(w,st,inv,stock),16),st.getMaxStackSize()))return true;
   }
   return false;
 }
 /** Actual ongoing ordinary deposit only. No forecast for an idle carrier,
  * another role, requested input, remote unknown stock or saturated store.
  * The task claim already excludes simultaneous ordinary actions on the chest. */
 private int committedDelivery(Worker w,long now){
   var c=w.selected;
   if(c==null||c.offer().kind()!=WorkDirector.Kind.HAUL||c.item()==null||c.pos()==null||
      c.offer().target().startsWith("take:")||isAid(c)||isRelay(c)||w.task==null)return 0;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission==null||!deliveryGoal(mission.goal())||!processLive(w)||!w.group.profile.permits(mission.goal()))return 0;
   var storage=w.warehouses.get(c.offer().target().split(":",2)[0]);
   if(storage==null||!storage.pos().equals(c.pos())||!storage.category().equals(mission.goal().subject())||
      !warehouseLive(w,storage)||hasDepositDemand(w,c,storage.category()))return 0;
   var cap=capacityStore(w,storage,now);
   var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
   if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return 0;
   var inv=w.actor.inventory().stage();var st=new ItemStack(BuiltInRegistries.ITEM.get(id));
   if(!Objects.equals(category(w,st),storage.category()))return 0;
   int stackUnits=0;
   for(int i=0;i<inv.getContainerSize();i++){
     var actual=inv.getItem(i);
     if(!actual.isEmpty()&&actual.getComponentsPatch().isEmpty()&&c.item().equals(item(actual))){
       stackUnits=actual.getCount();break;
     }
   }
   var stock=CraftBackend.plainStock(inv);
   return StrategicStockAdvisor.committedDelivery(count(stock,c.item()),reserve(w,st,inv,stock),
      Math.min(c.quantity(),stackUnits),cap.capacity().room(c.item(),st.getMaxStackSize()),true,cap.fresh()&&cap.available());
 }
 private boolean surplusFor(Worker w,String category){
   var inv=w.actor.inventory().stage();var stock=CraftBackend.plainStock(inv);
   for(int i=0;i<inv.getContainerSize();i++){
     var st=inv.getItem(i);
     if(!st.isEmpty()&&st.getComponentsPatch().isEmpty()&&category.equals(category(w,st))&&count(stock,item(st))>reserve(w,st,inv,stock))return true;
   }
   return false;
 }
 private static boolean farmContinuationBusy(Group g,long now){
   if(g.farmContinuationActor!=null&&now>=g.farmContinuationUntil){g.farmContinuationActor=null;g.farmContinuationUntil=-1;}
   return g.farmContinuationActor!=null;
 }
 private static void releaseFarmContinuation(Worker w){
   if(w.group.farmContinuationActor!=null&&w.group.farmContinuationActor.equals(w.actor.getUUID())){w.group.farmContinuationActor=null;w.group.farmContinuationUntil=-1;}
 }
 private boolean farmContinuationEligible(Worker w,Goal goal,BlockPos anchor){
   if(goal.purpose()!=Purpose.CULTIVATE||anchor==null||!w.group.profile.permits(goal)||!currentObjective(w,goal))return false;
   long now=w.level.getGameTime();
   if(w.group.farm.planted()<1||w.group.farm.planted()>=2||w.group.farm.snapshot().size()>=2)return false;
   if(hoeSlot(w)<0||count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:wheat_seeds")<=0)return false;
   var plot=w.group.farm.get(anchor).orElse(null);
   if(plot==null||plot.stage()!=FarmLedger.Stage.PLANTED||!w.group.farm.owns(anchor))return false;
   if(now<plot.observedAt()||now-plot.observedAt()>1200)return false;
   if(!inside(w,w.actor.blockPosition())||!inside(w,anchor)||!known(w,anchor)||!land(w,anchor)||!land(w,anchor.below()))return false;
   if(HumanProtection.protectedNear(w.level,anchor)||HumanProtection.protectedNear(w.level,anchor.below()))return false;
   return true;
 }
 private boolean mineServicePending(Worker w){
   var p=w.group.mineSite;
   return p!=null&&w.group.mineralNeed>0&&(!p.terminal()||p.continuationPending(w.level.getGameTime(),w.group.mineProgressAt));
 }
 private boolean mineDistrictDestinationLive(Worker w,Goal goal,BlockPos dest,UUID projectId){
   var p=w.group.mineSite;long now=w.level.getGameTime();
   return dest!=null&&mineGoal(w,goal)&&currentObjective(w,goal)&&w.group.profile.permits(goal)&&mineServicePending(w)
       &&p.serviceMatches(projectId,resourceCell(dest),now,w.group.mineProgressAt)
       &&supports(w,Blocks.STONE.defaultBlockState())&&land(w,dest)&&walkStand(w,dest)&&mineRouteUsable(w,p)&&mineServiceAvailable(w)
       &&now>=w.group.mineServiceRetryAt
       &&(w.level.getBrightness(LightLayer.BLOCK,dest)>=8||w.level.getBrightness(LightLayer.SKY,dest)>=8);
 }
 private static boolean shelterDistrictTrip(Candidate c){
   return c!=null&&districtTrip(c)&&c.offer().target().contains(":shelter-service:");
 }
 private boolean shelterServiceLive(Worker w,Goal goal,BlockPos dest,UUID projectId){
   var project=w.group.shelterProject;
   if(project==null||dest==null)return false;
   var stock=CraftBackend.plainStock(w.actor.inventory().stage());
   return dest!=null&&project!=null&&project.id().equals(projectId)&&goal.key().equals("INFRASTRUCTURE:shelter")
       &&currentObjective(w,goal)&&w.group.profile.permits(goal)&&inside(w,dest)&&land(w,dest)&&walkStand(w,dest)
       &&WorkshopShelter.serviceFaces(w.group.shelterPlan,project,w.group.standaloneShelter,w.actor.getEyePosition().y-w.actor.getY()).contains(resourceCell(dest))
       &&project.pending().stream().anyMatch(work->count(stock,work.material())>0);
 }
 private boolean districtDestinationLive(Worker w,Goal goal,Candidate c){
   var dest=districtDestination(c);
   if(shelterDistrictTrip(c)){
     try{var fields=c.offer().target().split(":");return shelterServiceLive(w,goal,dest,UUID.fromString(fields[fields.length-3]));}
     catch(IllegalArgumentException|IndexOutOfBoundsException bad){return false;}
   }
   return mineDistrictTrip(c)?mineDistrictDestinationLive(w,goal,dest,mineDistrictProject(c)):districtDestinationLive(w,goal,dest);
 }
 private boolean districtDestinationLive(Worker w,Goal goal,BlockPos dest){
   if(dest==null||!inside(w,dest)||!currentObjective(w,goal)||!w.group.profile.permits(goal))return false;
   if(goal.purpose()==Purpose.FACILITY){
     String item=goal.subject().equals("table")?"minecraft:crafting_table":goal.subject().equals("furnace")?"minecraft:furnace":"minecraft:chest";
     return w.group.facilityPlan.site(goal.subject()).filter(dest::equals).isPresent()&&canBuild(w,goal.subject())&&count(CraftBackend.plainStock(w.actor.inventory().stage()),item)>0;
   }
   if(goal.purpose()==Purpose.INFRASTRUCTURE){
     var project=engineeringProject(w,goal);
     if(project==null||project.terminal()||!land(w,dest)||!project.pending(resourceCell(dest)).isPresent())return false;
     var work=project.pending(resourceCell(dest)).orElseThrow();
     return count(CraftBackend.plainStock(w.actor.inventory().stage()),work.material())>0;
   }
   if(goal.purpose()==Purpose.CULTIVATE){
     var plot=w.group.farm.get(dest).orElse(null);long now=w.level.getGameTime();
     if(plot==null||now<plot.observedAt()||!land(w,dest)||!land(w,dest.below()))return false;
     if(now-plot.observedAt()<=400&&(plot.stage()==FarmLedger.Stage.MATURE||plot.stage()==FarmLedger.Stage.TILLED&&count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:wheat_seeds")>0))return true;
     return plot.stage()==FarmLedger.Stage.PLANTED&&farmContinuationEligible(w,goal,dest);
   }
   if(goal.key().equals("SUPPLY:tools")){
     var inv=w.actor.inventory().stage();var actual=CraftBackend.plainStock(inv);
     boolean spare=false;
     for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);if(shareablePick(st)&&count(actual,item(st))>reserve(w,st,inv,actual)){spare=true;break;}}
     return spare&&w.warehouses.values().stream().anyMatch(wh->wh.category().equals("general")&&wh.pos().equals(dest)&&warehouseLive(w,wh)&&!playerUsing(w,wh)&&!w.group.relayLocks.locked(wh.store(),w.level.getGameTime()));
   }
   if(deliveryGoal(goal)||goal.purpose()==Purpose.INSPECT){
     if(deliveryGoal(goal)&&!surplusFor(w,goal.subject()))return false;
     return w.warehouses.values().stream().anyMatch(wh->wh.category().equals(goal.subject())&&wh.pos().equals(dest)&&warehouseLive(w,wh)&&!playerUsing(w,wh)&&!w.group.relayLocks.locked(wh.store(),w.level.getGameTime())
       &&(!deliveryGoal(goal)||depositOpportunity(w,wh)));
   }
   return false;
 }
 /** A close but occluded shell needs a work-face change, not a new building. */
 private boolean shelterServiceOffer(Worker w,Goal goal,List<Candidate> out){
   var project=w.group.shelterProject;if(project==null||project.terminal())return false;
   var origin=w.actor.blockPosition();
   for(var dest:WorkshopShelter.serviceFaces(w.group.shelterPlan,project,w.group.standaloneShelter,w.actor.getEyePosition().y-w.actor.getY()).stream()
       .map(SettlementSession::pos).filter(q->!q.equals(origin)).sorted(Comparator.comparingDouble(q->q.distSqr(origin))).toList()){
     if(!shelterServiceLive(w,goal,dest,project.id()))continue;
     String lead="district-trip:"+goal.key()+":shelter-service:"+project.id()+":"+dest.asLong();
     if(!w.directedWork.allowed(lead,w.level.getGameTime()))continue;
     var next=dest.distSqr(origin)<=64&&expeditionStand(w,dest)?dest:nextDistrictLeg(w,dest,true);
     if(next==null||!leadAllowed(w,lead,next,false)||!ledger.free(claim(w,next))||w.cooldown.containsKey("SCOUT:"+lead+":"+next.asLong()))continue;
     int before=out.size();
     offer(out,w,WorkDirector.Kind.SCOUT,lead+":"+next.asLong(),next,null,0,85,Math.sqrt(next.distSqr(origin))/8,null,null,true);
     if(out.size()>before){
       w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),x->new HashMap<>()).put(goal.key(),1);
       return true;
     }
   }
   return false;
 }
 private void districtTripOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var origin=w.actor.blockPosition();
   var goals=localOfferGoals(w);
   int offered=0;
   for(var goal:goals){
     if(!deliveryGoal(goal)&&goal.purpose()!=Purpose.INSPECT&&goal.purpose()!=Purpose.FACILITY&&goal.purpose()!=Purpose.CULTIVATE&&goal.purpose()!=Purpose.INFRASTRUCTURE&&!mineGoal(w,goal))continue;
     // Actual nearby placement, inspection or deposit remains preferable to travel.
     if(out.stream().anyMatch(c->!w.cooldown.containsKey(c.offer().identity())&&allowed(w,goal,c,describe(w,c))&&
       (goal.purpose()==Purpose.FACILITY?c.offer().kind()==WorkDirector.Kind.FACILITY:goal.purpose()==Purpose.INSPECT?c.offer().kind()==WorkDirector.Kind.INSPECT:goal.purpose()==Purpose.CULTIVATE?Set.of(WorkDirector.Kind.TILL,WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST).contains(c.offer().kind()):goal.purpose()==Purpose.INFRASTRUCTURE?(c.offer().kind()==WorkDirector.Kind.ROAD||projectLight(w,c)):mineGoal(w,goal)?mineTask(c)||c.offer().kind()==WorkDirector.Kind.ACQUIRE&&"minerals".equals(describe(w,c).role()):(c.offer().kind()==WorkDirector.Kind.HAUL&&!describe(w,c).taking()||deliveryGoal(goal)&&c.offer().kind()==WorkDirector.Kind.INSPECT&&scoped(w,goal,c)))))continue;
     if(goal.key().equals("INFRASTRUCTURE:shelter")&&shelterServiceOffer(w,goal,out)){
       if(++offered>=3)break;
       continue;
     }
     var destinations=new ArrayList<BlockPos>();
     if(technology(w)&&goal.key().equals("FACILITY:furnace")&&count(stock,"minecraft:furnace")>0)
       w.group.facilityPlan.site(goal.subject()).ifPresent(destinations::add);
     else if(mineGoal(w,goal)&&mineServicePending(w))destinations.add(pos(w.group.mineSite.service()));
     else if(goal.purpose()==Purpose.FACILITY)w.group.facilityPlan.site(goal.subject()).ifPresent(destinations::add);
     else if(goal.purpose()==Purpose.INFRASTRUCTURE){
       var project=engineeringProject(w,goal);if(project!=null)project.pending().stream().map(x->pos(x.cell())).forEach(destinations::add);
     }
     else if(goal.purpose()==Purpose.CULTIVATE){
       w.group.farm.snapshot().stream().filter(plot->plot.stage()!=FarmLedger.Stage.PLANTED).map(FarmLedger.Plot::cell).forEach(destinations::add);
       if(!farmContinuationBusy(w.group,w.level.getGameTime()))for(var plot:w.group.farm.snapshot())if(plot.stage()==FarmLedger.Stage.PLANTED&&farmContinuationEligible(w,goal,plot.cell()))destinations.add(plot.cell());
     }
     else w.warehouses.values().stream().filter(wh->wh.category().equals(goal.key().equals("SUPPLY:tools")?"general":goal.subject())).map(Warehouse::pos).forEach(destinations::add);
     for(var dest:destinations.stream().sorted(Comparator.comparingDouble(q->q.distSqr(origin))).limit(3).toList()){
       boolean mineService=mineGoal(w,goal)&&mineServicePending(w)&&dest.equals(pos(w.group.mineSite.service()))
           &&!(technology(w)&&goal.key().equals("FACILITY:furnace")&&count(stock,"minecraft:furnace")>0);
       boolean facility=goal.purpose()==Purpose.FACILITY&&!mineService;
       if((!facility&&dest.distSqr(origin)<=(mineService?0:goal.purpose()==Purpose.INFRASTRUCTURE?36:4))
           ||!(mineService?mineDistrictDestinationLive(w,goal,dest,w.group.mineSite.id()):districtDestinationLive(w,goal,dest)))continue;
       boolean continuation=goal.purpose()==Purpose.CULTIVATE&&w.group.farm.get(dest).map(pl->pl.stage()==FarmLedger.Stage.PLANTED).orElse(false);
       String lead="district-trip:"+goal.key()+":"+(mineService?"mine-service:"+w.group.mineSite.id()+":":"")+dest.asLong();
       var next=facility?nextFacilityLeg(w,dest,lead):mineService&&dest.distSqr(origin)<=64&&expeditionStand(w,dest)?dest:nextDistrictLeg(w,dest,mineService);
       // Once on the completed mine corridor, use its ordered next stand rather
       // than jumping across turns by straight-line distance.
       if(mineService){
         var ordered=w.group.mineSite.nextServiceStand(resourceCell(origin));
         if(ordered.isPresent()){var q=pos(ordered.get());next=expeditionStand(w,q)?q:null;}
       }
       if(next==null||!leadAllowed(w,lead,next,false))continue;
       if(continuation&&(next.equals(dest)||w.group.farm.owns(next)))continue;
       int before=out.size();String target=lead+":"+next.asLong();
       if(!w.directedWork.allowed(lead,w.level.getGameTime()))continue;
       offer(out,w,WorkDirector.Kind.SCOUT,target,next,null,0,85,Math.sqrt(next.distSqr(origin))/8,null,null,true);
       if(out.size()>before){
         w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),x->new HashMap<>()).put(goal.key(),1);
         if(continuation){
           report(w,"FARM_C3_CONTINUATION_OFFER","group="+w.group.id+" anchor="+dest.toShortString()+" pos="+w.actor.blockPosition().toShortString()+" waypoint="+next.toShortString()+" offer_tick="+w.level.getGameTime()+" mission="+(w.group.commitments.current(w.actor.getUUID()).map(m->m.id().toString()).orElse("none")));
           w.group.farmContinuationActor=w.actor.getUUID();w.group.farmContinuationUntil=w.level.getGameTime()+1200;
         }
         offered++;break;
       }
     }
     if(offered>=3)break;
   }
 }
 private static boolean expedition(Candidate c){return c.offer().kind()==WorkDirector.Kind.SCOUT&&c.offer().target().startsWith("resource-trip:");}
 private static String tripKind(Goal g){
   if(g.purpose()==Purpose.CULTIVATE)return "seed";
   if(g.purpose()==Purpose.SUPPLY&&Set.of("materials","minerals","food").contains(g.subject()))return g.subject();
   if(g.purpose()==Purpose.FACILITY)return g.subject().equals("furnace")?"minerals":"materials";
   if(g.purpose()==Purpose.EQUIP&&g.subject().equals("basic_pick"))return "materials";
   if(g.purpose()==Purpose.EQUIP&&g.subject().equals("bucket"))return "iron";
   if(g.key().equals("EQUIP:iron_pickaxe"))return "iron";
   if(g.purpose()==Purpose.EQUIP&&(g.subject().equals("pick")||g.subject().equals("deep_pick")))return "minerals";
   return null;
 }
 private static BlockPos pos(VoxelTerrain.Cell c){return new BlockPos(c.x(),c.y(),c.z());}
 private void expeditionOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var now=w.level.getGameTime();var origin=w.actor.blockPosition();var from=resourceCell(origin);
   var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   var goals=localOfferGoals(w);
   int offered=0;
   for(var goal:goals){
     String kind=tripKind(goal);if(basicCraftBlocked(w,goal)||nativeStationBlocked(w,goal)||facilityInput(goal)!=null&&count(stock,facilityInput(goal))>0)continue;if(kind==null||!w.group.profile.permits(goal)||kind.equals("seed")&&count(stock,"minecraft:wheat_seeds")>0||kind.equals("minerals")&&!supports(w,Blocks.STONE.defaultBlockState())||kind.equals("iron")&&!ironOreTool(w))continue;
     if(out.stream().anyMatch(c->c.offer().kind()!=WorkDirector.Kind.SCOUT&&assignmentCandidate(w,goal,c,describe(w,c))
       &&(active!=null&&active.goal().key().equals(goal.key())&&active.steps()>0||initial(w,goal,c,describe(w,c)))))continue;
     var hints=new ArrayList<>(w.group.expeditionHints.approachable(from,kind,now,c->inside(w,pos(c))));
     if(active!=null&&active.id().equals(w.attentionMission)&&w.attentionLead!=null){
       String prefix="resource-trip:"+goal.key()+":";
       if(w.attentionLead.startsWith(prefix)){
         try{
           var remembered=w.group.expeditionHints.at(resourceCell(BlockPos.of(Long.parseLong(w.attentionLead.substring(prefix.length())))),now).orElse(null);
           if(remembered!=null&&inside(w,pos(remembered.target()))&&inside(w,pos(remembered.observer()))&&
               (remembered.kind().equals(kind)||kind.equals("minerals")&&remembered.kind().equals("iron"))&&ExpeditionHints.needsApproach(from,remembered)&&!hints.contains(remembered))hints.add(remembered);
         }catch(NumberFormatException ignored){}
       }
       hints.sort(Comparator.comparing(hint->!w.attentionLead.equals(prefix+pos(hint.target()).asLong())));
     }
     for(var hint:hints){
       var target=pos(hint.target());var observed=pos(hint.observer());
       String lead="resource-trip:"+goal.key()+":"+target.asLong();
       if(!targets(w).retryResource(hint.target(),now)||!w.directedWork.allowed(lead,now))continue;
       // Prefer known stand hints that advance toward the actual observer's station.
       var path=w.group.travel.route(origin,q->q.distSqr(observed)<=4,q->inside(w,q),now,512);
       BlockPos next=null;
       if(!path.isEmpty()){
         // Only the next visible, actual stand on this recorded route, not a teleport.
         for(var q:path){if(q.distSqr(origin)>64)break;if(!expeditionStand(w,q))break;
           if(leadAllowed(w,lead,q,true)&&ExpeditionHints.observerProgress(from,resourceCell(q),hint))next=q;}
       }
       if(next==null&&ExpeditionHints.distance2(from,hint.target())>36){
         next=w.group.observedMap.stands(now,c->inside(w,pos(c))).stream().map(SettlementSession::pos)
           .filter(q->q.distSqr(origin)>=4&&q.distSqr(origin)<=64&&leadAllowed(w,lead,q,true)&&ExpeditionHints.approachCost(resourceCell(q),hint.target())+0.5<ExpeditionHints.approachCost(from,hint.target())
               &&(origin.distSqr(observed)<4||q.distSqr(observed)+4<origin.distSqr(observed)))
            .sorted(Comparator.comparingDouble(q->ExpeditionHints.approachCost(resourceCell(q),hint.target())+0.5*ExpeditionHints.approachCost(resourceCell(q),hint.observer()))).limit(12).filter(q->expeditionStand(w,q)).findFirst().orElse(null);
       }
       if(next==null){
         next=w.group.observedMap.stands(now,c->inside(w,pos(c))).stream().map(SettlementSession::pos)
           .filter(q->q.distSqr(origin)>=4&&q.distSqr(origin)<=64&&leadAllowed(w,lead,q,true)
               &&ExpeditionHints.observerProgress(from,resourceCell(q),hint))
           .sorted(Comparator.comparingDouble(q->ExpeditionHints.approachCost(resourceCell(q),hint.observer())))
           .limit(12).filter(q->expeditionStand(w,q)).findFirst().orElse(null);
       }
       if(next==null||!leadAllowed(w,lead,next,true))continue;
       String name="resource-trip:"+goal.key()+":"+target.asLong()+":"+next.asLong();
       if(!w.directedWork.allowed("resource-trip:"+goal.key()+":"+target.asLong(),now))continue;
       int before=out.size();offer(out,w,WorkDirector.Kind.SCOUT,name,next,null,0,65,Math.sqrt(next.distSqr(origin))/8,null,null,true);
       if(out.size()>before){w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),x->new HashMap<>()).put(goal.key(),1);offered++;break;}
     }
     if(offered>=3)break;
   }
 }
 private boolean recheckExpedition(Worker w,Candidate c){
   String[] parts=c.offer().target().split(":");
   BlockPos p;
   try{p=BlockPos.of(Long.parseLong(parts[parts.length-2]));}catch(RuntimeException bad){return false;}
   var now=w.level.getGameTime();var hint=w.group.expeditionHints.at(resourceCell(p),now).orElse(null);
   if(hint==null||!land(w,p)||p.distSqr(w.actor.blockPosition())>100)return false;
   var state=w.level.getBlockState(p);
   if(!sight(w,p,state.isAir()))return false;
   if(state.is(Blocks.SHORT_GRASS)&&hint.kind().equals("seed")){
     if(w.group.seeds.size()>=128&&!w.group.seeds.containsKey(p))w.group.seeds.remove(w.group.seeds.keySet().iterator().next());
     w.group.seeds.put(p.immutable(),now);
     report(w,"EXPEDITION_RESOURCE_RECHECK","kind=seed site="+p.toShortString()+" result=observed");return true;
   }
   String output=resource(w,p,state);
   if(output==null||hint.kind().equals("seed")
       ||!hint.kind().equals(state.is(BlockTags.LOGS)?"materials":state.is(Blocks.SWEET_BERRY_BUSH)?"food":"minecraft:raw_iron".equals(MiningResources.mineral(state))?"iron":"minerals")){
     w.group.expeditionHints.invalidate(resourceCell(p));
     report(w,"EXPEDITION_RESOURCE_RECHECK","kind="+hint.kind()+" site="+p.toShortString()+" result=changed");return false;
   }
   var seen=new Seen(p.immutable(),state,output,now,w.actor.getUUID(),w.interactionGeneration);
   publishResource(w,seen);
   report(w,"EXPEDITION_RESOURCE_RECHECK","kind="+hint.kind()+" site="+p.toShortString()+" result=observed item="+output);
   return true;
 }
 private boolean expeditionStand(Worker w,BlockPos q){
   return known(w,q)&&walkStand(w,q)&&walkSight(w,q)&&!HumanProtection.protectedNear(w.level,q)&&!w.group.context.guarded(contextPos(q))
      &&MoveSession.supported(w.actor.blockPosition(),q)&&move.destinationAvailable(w.actor,q);
 }
 private int activeOrdinarySurveys(Worker w){
   int active=0;
   for(var x:workers.values())if(x!=w&&x.group==w.group&&live(x)&&
       x.task!=null&&x.selected!=null&&ordinarySurvey(x.selected))active++;
   return active;
 }
 private boolean surveyCapacity(Worker w){
   return CollectiveServiceAdvisor.maySurvey(activeOrdinarySurveys(w),w.group.surveyLimit);
 }
 private boolean surveyEvidenceEligible(Worker w,VoxelTerrain.Cell c,long now){
   return w.group.surveyRetry.allowed(c,now)&&!w.group.observedMap.recentlySurveyed(c,now,2400)&&w.group.frontier.retry(pos(c),now);
 }
 private boolean surveyCandidate(Worker w,BlockPos p,long now){
   return surveyCapacity(w)&&surveyEvidenceEligible(w,resourceCell(p),now);
 }
 private static boolean escapeTrip(Candidate c){return c!=null&&c.offer().kind()==WorkDirector.Kind.SCOUT&&c.offer().target().startsWith("escape-return:");}
 private static boolean ordinarySurvey(Candidate c){return c.offer().kind()==WorkDirector.Kind.SCOUT&&!c.offer().target().startsWith("base-return:")&&!escapeTrip(c)&&!directedTrip(c);}
 private static boolean localRoof(Worker w){
   var q=w.actor.blockPosition().above(2);
   return known(w,q)&&!w.level.getBlockState(q).isAir()&&sight(w,q,false);
 }
 private boolean needsEscape(Worker w){
   return !w.group.cx0&&productionTerrain(w)
     &&ReturnJourney.needed(resourceCell(w.home),resourceCell(w.actor.blockPosition()))
     &&(w.group.distress.current(w.level.getGameTime()).stream().anyMatch(n->n.actor().equals(w.actor.getUUID()))
       ||!supports(w,Blocks.STONE.defaultBlockState())&&localRoof(w));
 }
 private boolean protectedWithdrawal(Worker w,Candidate c){
   if(c.item()==null||c.offer().kind()!=WorkDirector.Kind.HAUL||!c.offer().target().startsWith("take:"))return false;
   var storage=w.warehouses.get(c.offer().target().split(":",3)[1]);
   if(storage==null)return false;
   long now=w.level.getGameTime();
   return w.group.stock.forMember(w.actor.getUUID(),dependencyMission(w),storage.store(),c.item(),now).filter(d->d.held()>0).isPresent()
       ||prospectiveHold(w,storage.store(),c.item(),now)>0;
 }
 /** Only consult a captured native catalog. A missing station does not
  * invalidate direct recovery/withdrawal of an already existing tool. */
 private boolean basicCraftBlocked(Worker w,Goal goal){
   var index=w.group.foodIndex;
   return !w.group.cx0&&goal.key().equals("EQUIP:basic_pick")&&w.station==null&&index!=null
      &&pickTargets(w,index,Blocks.STONE.defaultBlockState()).stream().noneMatch(tool->index.availableRecipe(tool,false,false));
 }
 private static boolean nativeStationBlocked(Worker w,Goal goal){
   return w.group.bottlenecks.values().stream().anyMatch(b->b.blocked().contains(goal.key()));
 }
 private boolean facilityPreparationAllowed(Worker w,Goal goal,Candidate c){
   String item=facilityInput(goal);
   if(item==null||tableGoal(goal)||(item.equals("minecraft:furnace")?w.decisionFurnaces:w.decisionChests)<1)return true;
   return !PreparationContinuity.obsoleteFacilityStep(c.offer().kind(),districtTrip(c),c.offer().target().startsWith("base-return:"));
 }
 private boolean furnaceMaterialFocus(Worker w,Goal g,Candidate c,Option o){
   if(!TechnologyProgress.furnaceMaterialRelevant(technology(w),g,o.kind(),c.item(),o.role()))return true;
   var stage=technologyStage(w);
   if(stage!=TechnologyProgress.Stage.FURNACE)return true;
   return TechnologyProgress.furnaceMaterialAllowed(true,g,stage,o.kind(),c.item(),o.role(),
      CraftBackend.plainStock(w.actor.inventory().stage()));
 }
 private boolean allowed(Worker w,Goal g,Candidate c,Option o){
   // Collection settles an exact paid batch, not a new engineering step.
   if(collectHeat(c)){
     var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     return m!=null&&m.goal().key().equals(g.key())&&heatCandidateLive(w,c,m)&&intentAllows(w,g,c);
   }
   if(heatLoad(c)&&(!Objects.equals(c.pos(),w.furnace)||!furnaceAvailable(w)))return false;
   if(directedTrip(c)&&!leadAllowed(w,leadIdentity(c),c.pos(),expedition(c)))return false;
   if(!safety(o)&&(!intentAllows(w,g,c)||!facilityPreparationAllowed(w,g,c)))return false;
    if(!safety(o)&&!furnaceMaterialFocus(w,g,c,o))return false;
   if(w.group.cx4&&g.purpose()==Purpose.DELIVER&&!hasDepositDemand(w,c,g.subject()))return false;
   if(!tableGoal(g)&&protectedWithdrawal(w,c))return false;
   if(tableGoal(g)&&!safety(o)&&!tableConditionAllows(w,g,c))return false;
   if(!safety(o)&&ordinarySurvey(c)&&(basicCraftBlocked(w,g)||nativeStationBlocked(w,g)))return false;
   if(escapeTrip(c)||g.key().equals("INFRASTRUCTURE:escape"))return escapeTrip(c)&&g.key().equals("INFRASTRUCTURE:escape")&&needsEscape(w);
   if(districtTrip(c))return scoped(w,g,c)&&districtDestinationLive(w,g,c);
   if(expedition(c))return scoped(w,g,c)&&tripKind(g)!=null;
   if(projectLight(w,c)&&!g.key().equals("INFRASTRUCTURE:lighting"))return false;
   if(mineTask(c))return mineGoal(w,g)&&scoped(w,g,c);
   if(terrainTask(c)&&!g.key().equals("SUPPLY:terrain"))return false;
   if(g.purpose()==Purpose.SURVEY)return ordinarySurvey(c);
   if(g.key().equals("SUPPLY:tools"))return scoped(w,g,c)&&!ordinarySurvey(c);
   if(g.key().equals("SUPPLY:terrain"))return (terrainTask(c)||workToolPreparation(w,g,c)||c.offer().kind()==WorkDirector.Kind.PICKUP&&c.item()!=null&&SupportMaterialAdvisor.supported(c.item()))
     &&scoped(w,g,c)&&terrainDeficit(w)>0;
   if(irrigation(c))return g.purpose()==Purpose.CULTIVATE&&w.group.bucketReady&&scoped(w,g,c);
   if(g.purpose()==Purpose.INFRASTRUCTURE){
     var project=engineeringProject(w,g);
     if(project==null||project.terminal())return false;
     return (c.offer().kind()==WorkDirector.Kind.ROAD||projectLight(w,c))&&c.pos()!=null&&c.offer().target().startsWith("engineering:"+project.id()+":")&&project.pending(resourceCell(c.pos())).isPresent()
       ||scoped(w,g,c)&&c.item()!=null&&(project.materials().containsKey(c.item())||c.offer().kind()==WorkDirector.Kind.PRODUCE||c.offer().kind()==WorkDirector.Kind.ACQUIRE||c.offer().kind()==WorkDirector.Kind.PICKUP||c.offer().kind()==WorkDirector.Kind.HAUL);
   }
   if(g.purpose()==Purpose.REFOREST){
     if(!allows(g,o)||c.item()==null)return false;
     int needed=(int)w.group.forest.opportunities(w.level.getGameTime()).stream().filter(x->x.sapling().equals(c.item())).count();
     return needed>0&&(o.kind()==WorkDirector.Kind.REPLANT||count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item())<Math.min(4,needed));
   }
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g)&&(allows(g,o)||aidScoped(w,g,c));
   if(isAid(c)||isAidNative(c))return false;
   if(technology(w)&&g.key().equals("EQUIP:iron_pickaxe")&&!safety(o)){
     if((o.kind()==WorkDirector.Kind.ACQUIRE||o.kind()==WorkDirector.Kind.PICKUP)&&c.item()!=null&&
        TechnologyProgress.neededMineral(TechnologyProgress.Stage.IRON,c.item(),CraftBackend.plainStock(w.actor.inventory().stage())))return true;
     return scoped(w,g,c)||o.kind()==WorkDirector.Kind.LIGHT||ordinarySurvey(c);
   }
   if(g.purpose()==Purpose.EQUIP&&Set.of("basic_pick","pick","deep_pick").contains(g.subject())&&o.kind()==WorkDirector.Kind.PICKUP&&"pick".equals(o.product())){
     var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());
     var probe=g.subject().equals("basic_pick")?Blocks.STONE.defaultBlockState():g.subject().equals("pick")?Blocks.IRON_ORE.defaultBlockState():Blocks.DIAMOND_ORE.defaultBlockState();
     return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&new ItemStack(BuiltInRegistries.ITEM.get(id)).isCorrectToolForDrops(probe);
   }
   if(g.purpose()==Purpose.EQUIP&&(g.subject().equals("weapon")||g.subject().equals("shield")||g.subject().equals("chest_armor")||g.subject().equals("ranged")||g.subject().equals("bucket")))
     return scoped(w,g,c)||o.kind()==WorkDirector.Kind.PICKUP&&Objects.equals(g.subject(),o.product())||o.kind()==WorkDirector.Kind.SCOUT;
   return isRelay(c)||g.purpose()==Purpose.REBALANCE?allows(g,o):miningMission(g)&&o.kind()==WorkDirector.Kind.LIGHT||scoped(w,g,c)||!w.restricted.contains(c.offer().identity())&&allows(g,o);
 }
 private boolean initial(Worker w,Goal g,Candidate c,Option o){
   if(!intentAllows(w,g,c)||!facilityPreparationAllowed(w,g,c))return false;
    if(!furnaceMaterialFocus(w,g,c,o))return false;
   if(w.group.cx4&&g.purpose()==Purpose.DELIVER&&!hasDepositDemand(w,c,g.subject()))return false;
   if(!tableGoal(g)&&protectedWithdrawal(w,c))return false;
   if(tableGoal(g)&&!tableConditionAllows(w,g,c))return false;
   if(directedTrip(c)||mineTask(c))return allowed(w,g,c,o);
   if(preparedBaseReturn(w,g,c))return allowed(w,g,c,o);
   if(g.purpose()==Purpose.SURVEY)return ordinarySurvey(c);
   if(ordinarySurvey(c)&&(g.purpose()==Purpose.SUPPLY||g.purpose()==Purpose.CULTIVATE)&&scoped(w,g,c))return allowed(w,g,c,o);
   if(g.key().equals("SUPPLY:tools")||g.key().equals("SUPPLY:terrain"))return allowed(w,g,c,o);
   if(irrigation(c))return allowed(w,g,c,o);
   if(g.purpose()==Purpose.INFRASTRUCTURE)return allowed(w,g,c,o);
   if(g.purpose()==Purpose.REFOREST)return allowed(w,g,c,o);
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g)&&(direct(g,o)||aidScoped(w,g,c));
   if(isAid(c)||isAidNative(c))return false;
   if(technology(w)&&g.key().equals("EQUIP:iron_pickaxe")&&!safety(o)){
     if((o.kind()==WorkDirector.Kind.ACQUIRE||o.kind()==WorkDirector.Kind.PICKUP)&&c.item()!=null&&
        TechnologyProgress.neededMineral(TechnologyProgress.Stage.IRON,c.item(),CraftBackend.plainStock(w.actor.inventory().stage())))return true;
     return allowed(w,g,c,o)&&(!ordinarySurvey(c)||scoped(w,g,c));
   }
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
 /** Re-read real stock on the server thread, including paused members.
  * Custody is a scheduling fact, not a stock reservation or a transfer. */
 private void refreshPreparations(Worker w){
   var g=w.group;if(g.cx0)return;
   long now=w.level.getGameTime();
   if(!g.preparationsDirty&&g.preparedRevision==g.portfolioRevision&&now-g.preparedAt<2)return;
   g.preparationsDirty=false;g.preparedAt=now;g.preparedRevision=g.portfolioRevision;
   var goals=g.goals.stream().filter(x->facilityInput(x)!=null&&g.board.site(x.subject()).isEmpty()&&g.facilityPlan.site(x.subject()).isPresent())
     .sorted(Comparator.comparing((Goal x)->g.commitments.active().stream().noneMatch(m->m.goal().key().equals(x.key())))
       .thenComparing(Comparator.comparingInt(Goal::priority).reversed()).thenComparing(Goal::key)).toList();
   var requests=goals.stream().map(x->new FacilityPreparations.Request(x.subject(),facilityInput(x),resourceCell(g.facilityPlan.site(x.subject()).orElseThrow()))).toList();
   var carriers=new ArrayList<FacilityPreparations.Carrier>();
   for(var peer:workers.values())if(peer.group==g&&live(peer)){
     var eligible=new HashSet<String>();
     for(var goal:goals)if(g.profile.permits(goal)&&g.facilityPlan.site(goal.subject()).filter(p->inside(peer,p)&&!siteFenced(interactionSite(peer,p))).isPresent())eligible.add(goal.subject());
     if(eligible.isEmpty())continue;
     var active=g.commitments.current(peer.actor.getUUID()).orElse(null);
     carriers.add(new FacilityPreparations.Carrier(peer.actor.getUUID(),CraftBackend.plainStock(peer.actor.inventory().stage()),eligible,
       active==null?null:active.goal().purpose()==Purpose.FACILITY?active.goal().subject():"other"));
   }
   var old=g.preparations.snapshot();g.preparations.reconcile(requests,carriers);
   var next=g.preparations.snapshot();
   if(!old.equals(next)||g.bottleneckRevision!=g.portfolioRevision||now-g.bottleneckAt>=20){
     updateBottlenecks(w,g.goals);g.bottleneckAt=now;g.bottleneckRevision=g.portfolioRevision;
   }
   for(var role:old.keySet())if(!Objects.equals(old.get(role),next.get(role)))
     report(w,"FACILITY_PREPARATION_CHANGED","role="+role+" carrier="+old.get(role).actor()+" status=not_current");
   for(var e:next.entrySet())if(!Objects.equals(old.get(e.getKey()),e.getValue())){
     var b=e.getValue();report(w,"FACILITY_PREPARATION_BOUND","role="+e.getKey()+" carrier="+b.actor()+" item="+b.request().item()+" site="+pos(b.request().site()).toShortString()+" observed_units=1 credit=0");
   }
 }
 private boolean preparedCarrier(Worker w,Goal goal){
   String item=facilityInput(goal);
   if(item==null||count(CraftBackend.plainStock(w.actor.inventory().stage()),item)<1)return false;
   return w.group.cx0||w.group.preparations.binding(goal.subject()).filter(b->b.actor().equals(w.actor.getUUID())).isPresent();
 }
 private boolean availablePreparedUnit(Worker w,Goal goal){
   String item=facilityInput(goal);if(item==null||w.group.cx0)return true;
   int actual=count(CraftBackend.plainStock(w.actor.inventory().stage()),item);
   if(actual==0)return true;
   long other=w.group.preparations.snapshot().values().stream().filter(b->b.actor().equals(w.actor.getUUID())&&b.request().item().equals(item)&&!b.request().role().equals(goal.subject())).count();
   return other<actual;
 }
 private boolean readyFacilityCarrier(Worker w,Goal goal,String item){
   if(item==null||w.group.cx0)return false;
   return w.group.preparations.binding(goal.subject()).filter(b->!b.actor().equals(w.actor.getUUID()))
     .map(b->workers.get(b.actor())).filter(peer->peer.group==w.group&&live(peer)&&count(CraftBackend.plainStock(peer.actor.inventory().stage()),item)>0).isPresent();
 }
 private static boolean effectiveWorkTool(ItemStack stack,BlockState state){
   return WorkToolAdvisor.effective(MiningSession.supportedTool(stack),stack.getDestroySpeed(state),!state.requiresCorrectToolForDrops()||stack.isCorrectToolForDrops(state));
 }
 private static boolean readyWorkTool(Worker w,BlockState state){
   if(effectiveWorkTool(w.actor.getMainHandItem(),state))return true;
   for(int i=0;i<36;i++)if(effectiveWorkTool(w.actor.inventory().toolAt(i),state))return true;
   return false;
 }
 private List<RecipeNeedAdvisor.Root> workToolRoots(Worker w,RecipeNeedAdvisor.Index index,SettlementCommitments.Mission mission,List<Candidate> local){
   if(mission==null||w.group.cx0||w.group.profile!=DelegationProfile.FULL||w.actor.hunger<=7||w.station==null||!currentObjective(w,mission.goal()))return List.of();
   var role=WorkToolAdvisor.role(mission.goal().key());if(role.isEmpty())return List.of();
   // The block comes from an existing authorized candidate, never a hidden scan.
   for(var c:local){
     if(c.offer().kind()!=WorkDirector.Kind.ACQUIRE||c.pos()==null||!candidateLive(w,c)||!known(w,c.pos()))continue;
     var state=w.level.getBlockState(c.pos());
     boolean work=role.get()==WorkToolAdvisor.Role.FORESTRY?!terrainTask(c)&&!mineTask(c)&&state.is(BlockTags.LOGS):terrainTask(c)&&state.is(BlockTags.MINEABLE_WITH_SHOVEL);
     if(!work)continue;
     return WorkToolAdvisor.roots(mission.goal().key(),mission.goal().priority(),w.actor.hunger,mission.goal().quantity()-mission.progress(),true,true,readyWorkTool(w,state),name->{
       var id=net.minecraft.resources.ResourceLocation.tryParse(name);
       return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&index.availableRecipe(name,true,false)&&effectiveWorkTool(new ItemStack(BuiltInRegistries.ITEM.get(id)),state);
     });
   }
   return List.of();
 }
 private boolean workToolPreparation(Worker w,Goal goal,Candidate c){
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission==null||!mission.goal().key().equals(goal.key())||w.group.profile!=DelegationProfile.FULL||w.group.cx0||w.actor.hunger<=7||c.offer().kind()!=WorkDirector.Kind.PRODUCE||!scoped(w,goal,c))return false;
   var advice=w.planOffers.getOrDefault(c.offer().identity(),Map.of()).get(goal.key());
   return WorkToolAdvisor.professionalPreparation(advice,goal.key())&&advice.first().filter(step->ProductionContinuity.matchesCraftOffer(step,c.offer().target(),c.item(),c.pos()!=null)).isPresent();
 }
 private List<RecipeNeedAdvisor.Root> roots(Worker w,RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,List<Candidate> local){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   boolean discoverAlternatives=m!=null&&m.goal().purpose()==Purpose.SURVEY&&w.group.profile!=DelegationProfile.EXPLORATION;
   var goals=new ArrayList<>(discoverAlternatives?w.group.goals.stream().filter(g->w.group.profile.permits(g)&&eligibleGoal(w,g)&&w.group.commitments.available(g)).toList():localOfferGoals(w));
   if(!w.group.cx0&&w.actor.hunger<(w.group.profile==DelegationProfile.FULL?16:12)&&goals.stream().noneMatch(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")))
     goals.add(new Goal(Purpose.SUPPLY,"food",1,100,false,1)); // standing emergency advice, never an L2 assignment outside player scope
   var roots=new ArrayList<RecipeNeedAdvisor.Root>(workToolRoots(w,index,m,local));String chest=chestRole(w);
   var present=new HashSet<>(stock.keySet());for(var src:sources)present.add(src.item());
   // A bounded subset of native recipe outputs, interpreted by the host's actual FOOD component.
   var foods=new ArrayList<String>();
   if(goals.stream().anyMatch(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("food"))){
      refreshFoodCatalog(w,index);
     var accessible=new HashMap<>(stock);
     for(var source:sources)accessible.merge(source.item(),source.count(),(a,b)->Math.min(64,a+b));
     var evidence=new HashMap<String,RecipeNeedAdvisor.Index.InputEvidence>();
     boolean heat=furnaceAvailable(w);
     for(String food:w.group.foodOutputs)index.foodInputs(food,accessible,w.station!=null,heat).ifPresent(e->evidence.put(food,e));
     foods.addAll(evidence.keySet());
     foods.sort((a,b)->{
       int order=RecipeNeedAdvisor.Index.compareFoodInputs(evidence.get(a),evidence.get(b));
       if(order!=0)return order;
       order=Integer.compare(w.group.foodEffects.getOrDefault(b,0),w.group.foodEffects.getOrDefault(a,0));
       return order!=0?order:a.compareTo(b);
     });
   }
   for(var g:goals){
     String product=switch(g.purpose()){
       case FACILITY -> !canBuild(w,g.subject())||facilityInput(g)!=null&&(count(stock,facilityInput(g))>0||readyFacilityCarrier(w,g,facilityInput(g)))?null:g.subject().equals("table")?"minecraft:crafting_table":g.subject().equals("furnace")?"minecraft:furnace":g.subject().equals(chest)?"minecraft:chest":null;
       case EQUIP -> g.subject().equals("bucket")&&!equipmentReady(w,"bucket")?"minecraft:bucket":g.subject().equals("ranged")&&!equipmentReady(w,"ranged")?(w.actor.inventory().hasPlainBow(w.actor)?"minecraft:arrow":"minecraft:bow"):
         g.subject().equals("shield")&&!equipmentReady(w,"shield")?"minecraft:shield":
         g.subject().equals("chest_armor")&&!equipmentReady(w,"chest_armor")?"minecraft:iron_chestplate":null;
       case INFRASTRUCTURE -> {
         var project=engineeringProject(w,g);
         yield project==null||project.terminal()?null:project.pending().get(0).material();
       }
       case CULTIVATE -> CultivationSupplyAdvisor.hoeNeeded(count(stock,"minecraft:wheat_seeds"),hoeSlot(w)>=0)?"minecraft:wooden_hoe":null;
       case SUPPLY -> null;
       default -> null;
     };
     var techRoot=technology(w)?TechnologyProgress.pickRoot(g):Optional.<String>empty();
     if(techRoot.isPresent()){
       String tool=techRoot.orElseThrow();
       if(index.outputs().contains(tool)&&!equipmentSatisfied(w,g))roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,1,g.priority()));
     }
     if(techRoot.isEmpty()&&(g.purpose()==Purpose.EQUIP&&(g.subject().equals("basic_pick")||g.subject().equals("pick")||g.subject().equals("deep_pick"))||g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")&&!supports(w,Blocks.STONE.defaultBlockState()))){
       BlockState probe=g.subject().equals("deep_pick")?Blocks.DIAMOND_ORE.defaultBlockState():g.subject().equals("pick")?Blocks.IRON_ORE.defaultBlockState():Blocks.STONE.defaultBlockState();
       if(!supports(w,probe))for(String tool:pickTargets(w,index,probe))if(count(stock,tool)<1)roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,1,g.priority()));
     }
     if(g.purpose()==Purpose.FACILITY&&g.subject().equals("furnace")&&product!=null&&w.station!=null&&!supports(w,Blocks.STONE.defaultBlockState())){
       var inputs=index.inputs(product);
       var blockedInputs=new HashSet<String>();
       for(var r:w.group.resources.values())if(inputs.contains(r.output())
         &&w.level.getGameTime()>=r.at()&&w.level.getGameTime()-r.at()<=400&&inside(w,r.pos())&&!canMine(w,r.state()))blockedInputs.add(r.output());
       if(index.blockedSingleInput(product,stock,sources,blockedInputs,true))for(String tool:pickTargets(w,index,Blocks.STONE.defaultBlockState()))
         if(count(stock,tool)<1)roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,1,g.priority()-1));
     }
     if(g.purpose()==Purpose.EQUIP&&g.subject().equals("weapon")&&!weapon(w)){
       var candidates=List.of("minecraft:wooden_sword","minecraft:stone_sword","minecraft:iron_sword");
       for(var sword:candidates)if(index.outputs().contains(sword)&&count(stock,sword)<1
         &&(sword.equals("minecraft:wooden_sword")||index.overlap(sword,present)>=1))
         roots.add(new RecipeNeedAdvisor.Root(g.key(),sword,1,g.priority()+EquipmentAdvisor.tier(sword)));
     }
     if(product!=null&&index.outputs().contains(product)){
       int target=g.purpose()==Purpose.INFRASTRUCTURE?Math.max(1,engineeringProject(w,g).materialTarget(product,4)):1;
       if(count(stock,product)<target)roots.add(new RecipeNeedAdvisor.Root(g.key(),product,target,g.priority()+(g.purpose()==Purpose.CULTIVATE&&count(stock,"minecraft:wheat_seeds")>0?32:0)));
     }
     if(m!=null&&miningMission(g)&&count(stock,"minecraft:torch")<2&&w.level.getBrightness(LightLayer.BLOCK,w.actor.blockPosition())<7&&w.level.getBrightness(LightLayer.SKY,w.actor.blockPosition())<7&&index.outputs().contains("minecraft:torch"))roots.add(new RecipeNeedAdvisor.Root(g.key(),"minecraft:torch",2,g.priority()));
     if(g.key().equals("SUPPLY:tools")&&w.station!=null&&w.group.toolGap>w.group.toolInbound){
       for(String tool:List.of("minecraft:stone_pickaxe","minecraft:wooden_pickaxe")){
         int held=count(stock,tool),target=CollectiveServiceAdvisor.productionTarget(held,w.group.toolGap,w.group.toolInbound);
         if(target>held&&index.outputs().contains(tool))roots.add(new RecipeNeedAdvisor.Root(g.key(),tool,target,g.priority()));
       }
     }
     if(g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")){
       for(String food:foods.stream().limit(3).toList())if(count(stock,food)<16)
           roots.add(new RecipeNeedAdvisor.Root(g.key(),food,count(stock,food)+1,g.priority()+Math.max(0,16-w.actor.hunger)*2));
     }
   }
   // Do not continually search impossible native outputs for idle bids. A
   // locally observed finished item/source may still satisfy the objective;
   // an existing mission retains its own suffix and support reconciliation.
   if(!w.group.cx0)roots.removeIf(root->(m==null||!m.goal().key().equals(root.goal()))&&
     w.group.bottlenecks.values().stream().anyMatch(b->b.blocked().contains(root.goal()))&&
     !present.contains(root.item())&&!index.availableRecipe(root.item(),w.station!=null,w.furnace!=null));
   // Do not let prospective alternatives evict an existing validated suffix.
   var balanced=new ArrayList<>(RecipeNeedAdvisor.balancedRoots(roots,8));
   if(m!=null&&w.localPlan!=null&&w.localPlan.live(m.id(),w.level.getGameTime())){
     var root=ProductionContinuity.currentRoot(roots,w.localPlan.suffix().root()).orElse(null);
     if(root!=null&&!balanced.contains(root)){
       if(balanced.size()>=8)balanced.remove(balanced.size()-1);
       balanced.add(0,root);
     }
   }
   return List.copyOf(balanced);
 }
 private AdviceRuntime.Scope adviceScope(Worker w,String revision,String channel){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return new AdviceRuntime.Scope(w.actor.getUUID(),w.interactionGeneration,w.interactionEpoch,
     m==null?null:m.id(),w.intent==null?null:w.intent.id(),revision,channel);
 }
 private List<RecipeNeedAdvisor.Advice> consumeAdvice(Worker w,AdviceRuntime.Result result,AdviceRuntime.Scope scope){
   if(!live(w)||!AdviceRuntime.matches(result,scope))return List.of();
   var q=result.query();
   report(w,"L0_QUERY_RESULT","request="+result.request()+" generation="+scope.generation()+" epoch="+scope.epoch()
     +" revision="+scope.revision()+" channel="+scope.channel()+" roots="+q.rootsExamined()+"/"+q.rootsRequested()
     +" nodes="+q.explored()+" candidates="+q.candidates().size()+" complete="+q.complete()
     +" elapsed_us="+((result.completed()-result.submitted())/1000)+" cutoff="+q.deadlineReached()
     +" statuses="+q.candidates().stream().collect(java.util.stream.Collectors.groupingBy(RecipeNeedAdvisor.Advice::status,()->new TreeMap<RecipeNeedAdvisor.Status,Long>(),java.util.stream.Collectors.counting())));
   for(var root:q.candidates().stream().map(RecipeNeedAdvisor.Advice::root).distinct().toList()){
     var results=q.candidates().stream().filter(a->a.root().equals(root)).toList();
     String diagnostic="statuses="+results.stream().map(a->a.status().name()).distinct().sorted().collect(java.util.stream.Collectors.joining(","))
       +" missing="+results.stream().flatMap(a->a.missing().stream()).distinct().sorted().limit(8).collect(java.util.stream.Collectors.joining(","));
     String rootKey=root.goal()+":"+root.item()+":"+root.count();long now=w.level.getGameTime();
     if(!diagnostic.equals(w.rootReports.get(rootKey))||now-w.rootReportAt.getOrDefault(rootKey,-200L)>=200){
       if(!w.rootReports.containsKey(rootKey)&&w.rootReports.size()>=32){String oldest=w.rootReports.keySet().iterator().next();w.rootReports.remove(oldest);w.rootReportAt.remove(oldest);}
       w.rootReports.put(rootKey,diagnostic);w.rootReportAt.put(rootKey,now);
       report(w,"L0_ROOT_RESULT","request="+result.request()+" goal="+root.goal()+" item="+root.item()+" target="+root.count()+" "+diagnostic+" credit=0");
     }
   }
   return q.candidates();
 }
 /** Poll only completed detached L0 results. Source and station authority are rechecked on the server thread. */
 private boolean ruleOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var incumbent=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(incumbent!=null&&pendingHeat(w,incumbent)){
     if(w.adviceFuture!=null)w.adviceFuture.cancel(true);
     w.adviceFuture=null;w.adviceKey=null;w.advice=List.of();return false;
   }
   var nativeIndex=production.adviceView(w.level);
   var index=nativeIndex!=null&&technology(w)?nativeIndex.technologyView():nativeIndex;
   if(index==null){
     if(w.adviceFuture!=null)w.adviceFuture.cancel(true);
     w.adviceFuture=null;w.advice=List.of();w.adviceKey=null;
     var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     if(w.localPlan!=null&&(active==null||!w.localPlan.live(active.id(),w.level.getGameTime())))w.localPlan=null;
     return false;
   }
   refreshFoodCatalog(w,nativeIndex);
   var local=new LinkedHashMap<String,Candidate>();
   for(var c:out){
     var k=c.offer().kind();if(c.item()==null||mineTask(c)||w.cooldown.containsKey(c.offer().identity()))continue;
     if(k==WorkDirector.Kind.ACQUIRE||k==WorkDirector.Kind.ACQUIRE_FOOD||k==WorkDirector.Kind.HARVEST||k==WorkDirector.Kind.PICKUP||k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))local.putIfAbsent(c.offer().identity(),c);
   }
   var orderedSources=local.values().stream().sorted(Comparator.<Candidate>comparingDouble(c->c.offer().effort()).thenComparing(c->c.offer().identity())).toList();
   var sources=WorkDirector.diversePrefix(orderedSources,Candidate::item,64).stream()
     .map(c->new RecipeNeedAdvisor.Source(c.offer().identity(),c.item(),Math.max(1,Math.min(64,c.quantity())))).toList();
   var roots=roots(w,index,stock,sources,orderedSources);boolean furnace=furnaceAvailable(w);var key=new AdviceKey(index.revision(),Map.copyOf(stock),w.station!=null,furnace,roots,adviceScope(w,index.revision(),"ordinary"));
   long now=w.level.getGameTime();
   if(!key.equals(w.adviceKey)){
     boolean sameScope=w.adviceKey!=null&&w.adviceKey.scope().equals(key.scope());
     if(w.adviceFuture!=null)w.adviceFuture.cancel(true);
     w.adviceFuture=null;
     w.advice=sameScope?w.advice.stream().filter(a->roots.contains(a.root())&&(a.status()==RecipeNeedAdvisor.Status.FOUND||a.status()==RecipeNeedAdvisor.Status.PARTIAL)).toList():List.of();
     w.adviceKey=key;w.adviceAt=-100;
   }
   if(roots.isEmpty()){w.localPlan=null;return false;}
   if(w.adviceFuture!=null&&!w.adviceFuture.isDone()&&now-w.adviceStarted>=40){
     w.adviceFuture.cancel(true);w.adviceFuture=null;w.adviceAt=now;
     report(w,"RECIPE_RETRY","reason=bounded_pending_timeout roots="+roots.size());
   }
   boolean sourceChanged=!sources.equals(w.adviceSources);
   if(w.adviceFuture!=null&&w.adviceFuture.isDone()){
     try{var result=w.adviceFuture.get();
       if(AdviceRuntime.matches(result,key.scope())&&live(w))w.advice=consumeAdvice(w,result,key.scope()).stream().filter(a->!a.root().heldCraftOnly()||WorkToolAdvisor.completePreparation(a)).toList();
     }catch(InterruptedException ex){Thread.currentThread().interrupt();}catch(ExecutionException|CancellationException ex){/* retain only previously validated positive candidates */}

     w.adviceFuture=null;w.adviceAt=now;
   }
   // Reuse a checked positive plan on unchanged relevant input; bounded periodic
   // refresh remains for incomplete/no-plan results and unseen environmental changes.
   var validation=new ProductionContinuity.DecisionValidation(index,stock,sources,w.station!=null,furnace);
   boolean positive=w.advice.stream().anyMatch(a->roots.contains(a.root())&&validation.check(a).isPresent());
   if(w.adviceFuture==null&&(now-w.adviceAt>=(positive?200:40)||sourceChanged&&now-w.adviceAt>=8)){
     w.adviceFuture=production.advise(key.scope(),index,stock,sources,w.station!=null,furnace,roots,Map.of(),true);
     if(w.adviceFuture!=null){w.adviceStarted=now;w.adviceSources=sources;w.advice=w.advice.stream().filter(a->a.status()==RecipeNeedAdvisor.Status.FOUND||a.status()==RecipeNeedAdvisor.Status.PARTIAL).toList();}
   }
   // L3 may continue a chosen local intent only while L0 can revalidate its entire suffix.
   var best=new LinkedHashMap<String,RecipeNeedAdvisor.Advice>();
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(w.localPlan!=null){
     var currentRoot=ProductionContinuity.currentRoot(roots,w.localPlan.suffix().root()).orElse(null);
     if(mission==null||!w.localPlan.suffix().revision().equals(index.revision())
       ||currentRoot==null||!w.localPlan.rebindRoot(mission.id(),currentRoot,now))w.localPlan=null;
     else {
       var resumed=w.localPlan.continuation(index,stock,sources,w.station!=null,furnace,now);
       resumed.ifPresent(tail->best.put(tail.root().goal(),tail));
       // All leading acquisitions may already be satisfied by actual stock.
       // An empty suffix is not an execution receipt or mission credit.
       if(w.localPlan.suffix().steps().isEmpty())w.localPlan=null;
     }
   }
   for(var proposal:w.advice){
     if(!roots.contains(proposal.root()))continue;
     var kept=best.get(proposal.root().goal());
     if(kept!=null&&w.localPlan!=null&&w.localPlan.continues(kept)
         &&(kept.status()==RecipeNeedAdvisor.Status.FOUND||proposal.status()!=RecipeNeedAdvisor.Status.FOUND))continue;
     var checked=validation.check(proposal);
     if(checked.isEmpty())continue;var advice=checked.get();
     best.merge(advice.root().goal(),advice,(x,y)->{
       if(x.status()!=y.status())return x.status()==RecipeNeedAdvisor.Status.FOUND?x:y;
       return ProductionContinuity.prefer(x,y);
     });
   }
   if(mission!=null&&!best.containsKey(mission.goal().key())&&w.adviceFuture==null&&sources.equals(w.adviceSources)){
     var missing=new TreeMap<String,Integer>();var present=new HashSet<>(stock.keySet());for(var source:sources)present.add(source.item());
     for(var advice:w.advice)if(roots.contains(advice.root())&&advice.root().goal().equals(mission.goal().key())&&advice.status()==RecipeNeedAdvisor.Status.NO_PLAN){
       var hints=index.dependencyHints(advice.root().item(),advice.root().count(),present,w.station!=null,furnace);
       RecipeNeedAdvisor.missingMaterialTargets(hints,advice.missing(),stock,sources).forEach((item,target)->missing.merge(item,target,Math::max));
     }
     if(w.intent!=null&&w.intent.mission().equals(mission.id()))w.intent.replaceConditions("recipe_input:",missing,stock,now);
     requestMaterial(w,mission,missing,stock);
   }
   if(mission!=null&&w.intent!=null&&w.intent.mission().equals(mission.id())&&best.containsKey(mission.goal().key())){
     var chosen=best.get(mission.goal().key());
     var step=chosen.first().orElse(null);var required=new HashMap<String,Integer>();
     if(step!=null)RecipeNeedAdvisor.action(index,step).ifPresent(action->required.putAll(action.consumes()));
     w.intent.replaceConditions("recipe_input:",required,stock,now);
   }
   for(var advice:best.values()){
     var step=advice.first().orElseThrow();var root=advice.root();
     if(step.mode()==RecipeNeedAdvisor.Mode.ACQUIRE){
       var c=local.get(step.reference());if(c!=null){authorizeAdvice(w,root,c,Math.min(c.quantity(),step.quantity()));rememberPlanOffer(w,c,advice);}
     }else if(step.mode()==RecipeNeedAdvisor.Mode.SMELT){
       if(!furnace||step.consumed().size()!=2||!ledger.free(claim(w,w.furnace)))continue;
       String name="heat:"+step.reference()+"|"+step.consumed().get(0)+"|"+step.consumed().get(1);
       var existing=out.stream().filter(c->c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().equals(name)).findFirst().orElse(null);
       if(existing==null){int size=out.size();offer(out,w,WorkDirector.Kind.PRODUCE,name,w.furnace,step.item(),step.quantity(),92,reach(w,w.furnace,false)?0:2,null,null,true);if(out.size()==size)continue;existing=out.get(out.size()-1);w.restricted.add(existing.offer().identity());}
       authorizeAdvice(w,root,existing,step.quantity());rememberPlanOffer(w,existing,advice);
     }else{
       // Goal stock for this first native crafting step, not a fabricated delta or fixed recipe.
       int target=Math.min(64,count(stock,step.item())+step.quantity());
       BlockPos station=step.table()?w.station:null;if(step.table()&&station==null)continue;
       String name=ProductionContinuity.craftOfferTarget(step);
       if(!ledger.free(null))continue;
       var existing=out.stream().filter(c->c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().equals(name)).findFirst().orElse(null);
       if(existing==null){
         offer(out,w,WorkDirector.Kind.PRODUCE,name,station,step.item(),target,90,station!=null&&!reach(w,station,false)?Math.sqrt(w.actor.blockPosition().distSqr(station))/6:0,null,null,false);
         existing=out.get(out.size()-1);w.restricted.add(existing.offer().identity());
       }
       authorizeAdvice(w,root,existing,target);rememberPlanOffer(w,existing,advice);
       w.craftAdvice.computeIfAbsent(existing.offer().identity(),k->new HashMap<>()).put(root.goal(),advice);
     }
   }
   return w.adviceFuture!=null&&now-w.adviceStarted<10;
 }
 private void rememberPlanOffer(Worker w,Candidate candidate,RecipeNeedAdvisor.Advice advice){
   w.planOffers.computeIfAbsent(candidate.offer().identity(),k->new HashMap<>()).put(advice.root().goal(),advice);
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
 private static boolean heatLoad(Candidate c){return c.offer().target().startsWith("heat:")||c.offer().target().startsWith("aid-heat:");}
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
   var index=production.adviceView(w.level);if(index==null){clearAidAdvice(w);return;}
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
   evidence.sort(Comparator.comparing(RecipeNeedAdvisor.Source::id));
   if(evidence.size()>64)evidence.subList(64,evidence.size()).clear();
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
   boolean furnace=furnaceAvailable(w);
   var key=new AidAdviceKey(req.id(),index.revision(),Map.copyOf(stock),floors,List.copyOf(evidence),w.station!=null,furnace,List.copyOf(roots),adviceScope(w,index.revision(),"aid:"+req.id()));
   if(!key.equals(w.aidAdviceKey)){clearAidAdvice(w);w.aidAdviceKey=key;}
   if(w.aidFuture!=null&&w.aidFuture.isDone()){
     try{w.aidAdvice=consumeAdvice(w,w.aidFuture.get(),key.scope());}
     catch(InterruptedException ex){Thread.currentThread().interrupt();w.aidAdvice=List.of();}
     catch(ExecutionException|CancellationException ex){w.aidAdvice=List.of();}
     w.aidFuture=null;w.aidAdviceAt=now;
   }
   if(w.aidFuture==null&&now-w.aidAdviceAt>=60)w.aidFuture=production.advise(key.scope(),index,stock,evidence,w.station!=null,furnace,roots,floors,false);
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
 private void initializeIntent(Worker w,SettlementCommitments.Mission mission){
   if(w.intent!=null&&w.intent.mission().equals(mission.id()))return;
   w.intent=w.facilityIntent!=null&&w.facilityIntent.mission().equals(mission.id())?w.facilityIntent.intent():
     new MissionIntent(mission.id(),new MissionIntent.Constraint(MissionIntent.Form.OPEN,null,Set.of(),
       w.group.cx0?Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN):Set.of()));
   w.intent.observe("mission_credit",mission.goal().quantity(),mission.progress(),w.level.getGameTime());
   report(w,"L3_INTENT_CREATED","intent="+w.intent.id()+" mission_ref="+mission.id()+" form="+w.intent.constraint().form()+" goal="+mission.goal().key());
 }
 private MissionIntent.Relation intentRelation(Worker w,Candidate c){
   if(w.facilityIntent==null)return MissionIntent.Relation.TARGET;
   if(c.offer().kind()==WorkDirector.Kind.FACILITY)return MissionIntent.Relation.TARGET;
   if(districtTrip(c))return MissionIntent.Relation.TARGET;
   return MissionIntent.Relation.DEPENDENCY;
 }
 private String intentTarget(Worker w,Candidate c){
   if(w.facilityIntent!=null&&c.pos()!=null&&(c.offer().kind()==WorkDirector.Kind.FACILITY||districtTrip(c)))
     return interactionSite(w,districtTrip(c)?districtDestination(c):c.pos()).toString();
   return c.offer().target();
 }
 private boolean intentAllows(Worker w,Goal goal,Candidate c){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m==null||!m.goal().key().equals(goal.key())||w.intent==null)return true;
   return w.intent.mission().equals(m.id())&&w.intent.permits(c.offer().kind(),intentTarget(w,c),intentRelation(w,c),Set.of());
 }
 private Optional<StrategicContinuity.Retention> paidHeatRetention(Worker w,SettlementCommitments.Mission m){
   var h=w.group.heat;
   if(m==null||h==null||!pendingHeat(w,m)||!live(w))return Optional.empty();
   return StrategicContinuity.retainPaidHeat(m,h.work(),w.level.getGameTime(),true,
     furnaceAuthorized(w,h.pos()),w.group.profile.permits(m.goal()));
 }
 private boolean heatCandidateLive(Worker w,Candidate c,SettlementCommitments.Mission m){
   var h=w.group.heat;
   return m!=null&&h!=null&&h.work().mayInspect(w.actor.getUUID(),m.id(),w.level.getGameTime())
     &&h.pos().equals(c.pos())&&Objects.equals(h.work().spec().output(),c.item())&&h.work().spec().quantity()==c.quantity()
     &&currentObjective(w,m.goal())&&furnaceAuthorized(w,h.pos());
 }
 private void closeMission(Worker w,SettlementCommitments.State state,String reason){
   closeMission(w,state,reason,SettlementWorkPool.PausePolicy.RELEASE);
 }
 private void closeMission(Worker w,SettlementCommitments.State state,String reason,SettlementWorkPool.PausePolicy policy){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(m==null)return;
   var duty=w.group.commitments.workPool().duty(w.actor.getUUID()).orElse(null);
   var result=w.group.commitments.close(w.actor.getUUID(),m.id(),state,reason,w.level.getGameTime(),policy);if(result.isEmpty())return;
   if(duty!=null)report(w,"L2_WORK_BATCH_CLOSED","order="+duty.order()+" duty="+duty.id()+" mission_ref="+m.id()+" state="+state+" continuation="+w.group.commitments.workPool().duty(w.actor.getUUID()).isPresent());
   w.group.commitments.workPool().duty(w.actor.getUUID()).filter(SettlementWorkPool.Duty::recovering).ifPresent(d->
     report(w,"L3_DUTY_RECOVERY_PENDING","duty="+d.id()+" order="+d.order()+" closed_mission="+m.id()+" retry_at="+d.retryAt()+" until="+d.until()+" empty_recoveries="+d.emptyRecoveries()+" credit=0"));
   if(w.intent!=null&&w.intent.mission().equals(m.id())){
     w.intent.close(state==SettlementCommitments.State.ACCEPTED,reason);
     report(w,"L3_INTENT_CLOSED","intent="+w.intent.id()+" mission_ref="+m.id()+" state="+w.intent.state());
     w.intent=null;
   }
   if(w.adviceFuture!=null)w.adviceFuture.cancel(true);
   w.adviceFuture=null;w.advice=List.of();w.adviceKey=null;clearAidAdvice(w);
   if(w.facilityIntent!=null&&w.facilityIntent.mission().equals(m.id())){
     var intent=w.facilityIntent;
     if(w.group.facilityTasks.current("table").filter(t->t.id().equals(intent.task())&&Set.of(FacilityCommitment.State.ACCEPTED,FacilityCommitment.State.REVOKED,FacilityCommitment.State.UNCERTAIN).contains(t.state())).isPresent())
       w.group.stock.cancelTask(intent.task(),"TASK_TERMINAL");
     if(w.group.facilityTasks.detach(intent.task(),m.id(),reason))
       report(w,"ORG_TASK_DETACHED","org_task="+intent.task()+" mission_ref="+m.id()+" reason="+state);
     w.facilityIntent=null;
   }
   w.group.materialDemands.close(m.id());w.group.stock.detach(m.id());if(tableGoal(m.goal()))archiveGroup(w);
   if(w.group.heat!=null&&Objects.equals(w.group.heat.work().mission(),m.id())
       &&w.group.heat.work().actor().equals(w.actor.getUUID())&&w.group.heat.work().state()!=HeatWork.State.COLLECTED){
     var h=w.group.heat;h.work().abandon();w.group.heat=null;deferHeatSite(w,h.site(),"MISSION_CLOSED");
     report(w,"HEAT_ABANDONED","batch="+h.work().id()+" mission_closed=true native contents retained");
   }
   if(w.breedingPlan!=null){
     report(w,"ANIMAL_PAIR_ABANDONED","first="+w.breedingPlan.first()+" second="+w.breedingPlan.second()+" reason="+reason);
     w.breedingPlan=null;
   }
   w.group.planDirty=true;w.group.preparationsDirty=true;w.missionBudget.reset();w.leadContinuity.reset();w.recipeGraceAt=-1;w.attentionLead=null;w.attentionMission=null;w.localPlan=null;w.resourceProcess.clear();w.interruptedMission=null;w.group.board.releaseActor(w.actor.getUUID());w.blocked=0;w.blockedSince=-1;
   if(state==SettlementCommitments.State.PAUSED)w.goalCooldown.put(m.goal().key(),w.level.getGameTime()+100);
   report(w,"MISSION_"+state,"id="+m.id()+" goal="+m.goal().key()+" progress="+m.progress()+"/"+m.goal().quantity()+" group="+w.group.id+" revision="+w.group.portfolioRevision+" objective_status="+objectiveStatus(w,m.goal())+" reason="+reason);
 }
 private static boolean tableGoal(Goal g){return g.purpose()==Purpose.FACILITY&&"table".equals(g.subject());}
 private void ensureTableTask(Worker w){
   var g=w.group;
   if(g.goals.stream().noneMatch(SettlementSession::tableGoal)||g.board.site("table").isPresent())return;
   var site=g.facilityPlan.site("table").orElse(null);
   if(site==null)return;
   boolean fresh=g.facilityTasks.current("table").isEmpty();
   var t=g.facilityTasks.ensure("table",TablePlacementPort.ITEM,interactionSite(w,site)).orElse(null);
   if(fresh&&t!=null){report(w,"ORG_TASK_CREATED","org_task="+t.id()+" role=table site="+site.toShortString());archiveGroup(w);}
 }
 private boolean tableTaskAvailable(Worker w,Goal g){
   if(!tableGoal(g))return true;
   return w.group.facilityTasks.available("table")&&w.group.facilityPlan.site("table").filter(p->
     w.group.facilityTasks.current("table").filter(t->t.site().equals(interactionSite(w,p))).isPresent()
       &&!siteFenced(interactionSite(w,p))).isPresent();
 }
 private void refreshTableIntent(Worker w,int held){
   w.tableHeld=held;
   if(w.facilityIntent==null)return;
   var previous=w.facilityIntent.condition();
   var condition=w.facilityIntent.observe(held);
   w.facilityIntent.intent().observe("held:"+TablePlacementPort.ITEM,1,held,w.level.getGameTime());
   if(held>0)w.facilityIntent.intent().replaceConditions("recipe_input:",Map.of(),Map.of(),w.level.getGameTime());
   if(previous!=condition){
     if(condition==FacilityIntent.Condition.REACH_AND_PLACE){
       if(w.group.facilityTasks.owns(w.facilityIntent.task(),w.actor.getUUID(),w.facilityIntent.mission(),w.facilityIntent.site()))w.group.stock.cancelTask(w.facilityIntent.task(),"CONDITION_SATISFIED");
       w.localPlan=null;
       if(w.adviceFuture!=null){w.adviceFuture.cancel(true);w.adviceFuture=null;}
       w.advice=List.of();w.adviceKey=null;
     }
     report(w,"INTENT_CONDITION","org_task="+w.facilityIntent.task()+" intent="+w.facilityIntent.id()+" mission_ref="+w.facilityIntent.mission()+" condition="+condition+" held="+held);
   }
 }
 private boolean tableConditionAllows(Worker w,Goal g,Candidate c){
   if(!tableGoal(g))return true;
   if(w.group.cx0&&!w.group.cx4&&!w.group.cx5&&w.tableHeld==0)return false;
   if(w.group.cx5&&w.tableHeld==0){
     // Only native recipe-derived acquisition/production dependencies; no fixed material sequence.
     if(!Set.of(WorkDirector.Kind.ACQUIRE,WorkDirector.Kind.PICKUP,WorkDirector.Kind.PRODUCE).contains(c.offer().kind())||!scoped(w,g,c))return false;
   }
   if(w.group.cx4&&w.tableHeld==0){
     var k=c.offer().kind();
     if(k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")){
       var wh=w.warehouses.get(c.offer().target().split(":",3)[1]);
       if(wh==null||!protectedWithdrawal(w,c))return false;
     }else if(k!=WorkDirector.Kind.PRODUCE)return false;
   }
   var site=w.group.facilityPlan.site("table").orElse(null);
   if(site==null)return false;
   FacilityIntent.Action action=FacilityIntent.Action.DEPENDENCY;
   if(c.offer().kind()==WorkDirector.Kind.FACILITY)
     action=TablePlacementPort.ITEM.equals(c.item())&&site.equals(c.pos())?FacilityIntent.Action.PLACE:FacilityIntent.Action.OTHER;
   else if(districtTrip(c))action=site.equals(districtDestination(c))?FacilityIntent.Action.TARGET_TRAVEL:FacilityIntent.Action.OTHER;
   else if(c.offer().target().startsWith("base-return:"))action=FacilityIntent.Action.OTHER;
   var intent=w.facilityIntent;
   if(intent!=null){
     if(!intent.site().equals(interactionSite(w,site)))return false;
     return intent.permits(action);
   }
   return FacilityIntent.permits(w.tableHeld,action);
 }
 private static boolean equipmentSatisfied(Worker w,Goal goal){
   if(goal.purpose()!=Purpose.EQUIP)return false;
   return switch(goal.subject()){
     case "basic_pick" -> supports(w,Blocks.STONE.defaultBlockState());
     case "pick" -> ironOreTool(w);
     case "deep_pick" -> deepTool(w);
     case "iron_pickaxe" -> ironPickReady(w);
     default -> equipmentReady(w,goal.subject());
   };
 }
 private static String facilityInput(Goal goal){
   if(goal.purpose()!=Purpose.FACILITY)return null;
   return goal.subject().equals("table")?TablePlacementPort.ITEM:goal.subject().equals("furnace")?"minecraft:furnace":WarehouseNetwork.storageRole(goal.subject())?"minecraft:chest":null;
 }
 private boolean obsoletePreparation(Worker w,SettlementCommitments.Mission m){
   if(w.task==null||w.selected==null||!Objects.equals(w.taskMission,m.id())||!processLive(w)||pendingHeat(w,m)
      ||w.support!=null||w.harvestProcess!=null||w.batchRemoved!=0||w.transferred!=0||!PreparationContinuity.beforeMutation(w.phase))return false;
   if(equipmentSatisfied(w,m.goal()))return true;
   String item=facilityInput(m.goal());
   if(item==null||count(CraftBackend.plainStock(w.actor.inventory().stage()),item)<1)return false;
   return PreparationContinuity.obsoleteFacilityStep(w.selected.offer().kind(),districtTrip(w.selected),w.selected.offer().target().startsWith("base-return:"));
 }
 private void retireObsoletePreparation(Worker w,SettlementCommitments.Mission m){
   boolean equipped=equipmentSatisfied(w,m.goal());
   report(w,"DEPENDENCY_OBSOLETE","mission_ref="+m.id()+" goal="+m.goal().key()+" lease="+w.task.id()+" condition="+(equipped?"equipment_present":"facility_item_present")+" credit=0");
   finish(w,false,"PREEMPTED_BY_CONDITION_SATISFIED");
   if(!live(w)||!w.group.commitments.current(w.actor.getUUID()).filter(x->x.id().equals(m.id())).isPresent())return;
   if(equipped)closeMission(w,SettlementCommitments.State.PAUSED,"equipment condition independently satisfied; no production attribution");
   else if(tableGoal(m.goal()))refreshTableIntent(w,count(CraftBackend.plainStock(w.actor.inventory().stage()),TablePlacementPort.ITEM));
   w.group.planDirty=true;w.nextDecision=w.level.getGameTime();
 }
 private boolean eligibleGoal(Worker w,Goal g){
   if(!w.group.profile.permits(g)||w.goalCooldown.containsKey(g.key()))return false;
   if(g.purpose()==Purpose.PLAYER_AID)return validAidGoal(w,g);
   if(g.purpose()==Purpose.DELIVER)return surplusFor(w,g.subject());
   if(g.key().equals("INFRASTRUCTURE:escape"))return needsEscape(w);
   if(g.key().equals("SUPPLY:tools"))return supports(w,Blocks.STONE.defaultBlockState())&&w.group.toolGap>0;
   if(g.key().equals("SUPPLY:terrain"))return terrainDeficit(w)>0;
   if(g.purpose()==Purpose.FACILITY){
    String item=facilityInput(g);
    // Only the explicit TECHNOLOGY furnace material phase may proceed before a
    // placement site exists; every other FACILITY goal keeps its original gate.
    boolean furnaceMaterial=technology(w)&&g.subject().equals("furnace")&&count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:furnace")<1;
    return canBuild(w,g.subject())&&(furnaceMaterial||w.group.facilityPlan.site(g.subject()).isPresent())&&tableTaskAvailable(w,g)&&!readyFacilityCarrier(w,g,item)&&availablePreparedUnit(w,g);
   }
   if(g.purpose()==Purpose.EQUIP)return g.subject().equals("basic_pick")?!supports(w,Blocks.STONE.defaultBlockState()):g.subject().equals("pick")?supports(w,Blocks.STONE.defaultBlockState())&&!ironOreTool(w):g.subject().equals("deep_pick")?ironOreTool(w)&&!deepTool(w):g.subject().equals("iron_pickaxe")?technology(w)&&ironOreTool(w)&&!ironPickReady(w):!equipmentReady(w,g.subject());
   if(g.purpose()==Purpose.REFOREST)return !w.group.forest.opportunities(w.level.getGameTime()).isEmpty();
   if(g.purpose()==Purpose.CULTIVATE)return w.group.farm.planted()<w.group.desiredPlots||w.group.farm.snapshot().stream().anyMatch(p->p.stage()==FarmLedger.Stage.MATURE);
   return true;
 }
 /** Candidate discovery is not an allocation. When a valid mission has
  * stalled at a task-free boundary, inspect other authorized jobs too.
  * The current mission is retained until L2 has an actual replacement or
  * a separate completion/invalidity condition. */
 private boolean workPoolReview(Worker w,SettlementCommitments.Mission mission,long now){
   return w.group.commitments.workPool().mayReviewAlternative(mission,w.blockedSince<0?0:Math.max(0,now-w.blockedSince),w.actor.hunger<=7);
 }
 private List<Goal> localOfferGoals(Worker w){
   var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   boolean review=active!=null&&!w.group.cx0&&w.task==null&&w.blocked>=2&&!pendingHeat(w,active)&&workPoolReview(w,active,w.level.getGameTime());
   if(active!=null&&!review)return List.of(active.goal());
   var available=w.group.goals.stream().filter(g->w.group.profile.permits(g)&&eligibleGoal(w,g)&&w.group.commitments.available(g)).toList();
   if(active==null)return available;
   var goals=new ArrayList<Goal>();goals.add(active.goal());
   available.stream().filter(g->!g.key().equals(active.goal().key())).forEach(goals::add);
   return goals;
 }
 private boolean candidateLive(Worker w,Candidate c){
   return c.offer().observed()&&c.offer().authorized()&&c.offer().benefit()>0
      &&!w.cooldown.containsKey(c.offer().identity())&&ledger.free(c.claim());
 }
 private boolean preparedBaseReturn(Worker w,Goal g,Candidate c){
   String input=facilityInput(g);
   return g.purpose()==Purpose.FACILITY&&!tableGoal(g)&&c.offer().kind()==WorkDirector.Kind.SCOUT
     &&c.offer().target().startsWith("base-return:")&&input!=null&&count(CraftBackend.plainStock(w.actor.inventory().stage()),input)>0;
 }
 private boolean assignmentCandidate(Worker w,Goal g,Candidate c,Option o){
   if(o==null||safety(o)||!candidateLive(w,c)||!allowed(w,g,c,o))return false;
   if(c.offer().kind()!=WorkDirector.Kind.SCOUT||directedTrip(c)||escapeTrip(c))return true;
   if(ordinarySurvey(c))return g.purpose()==Purpose.SURVEY
       ||(g.purpose()==Purpose.SUPPLY&&Set.of("food","materials","minerals").contains(g.subject())||g.purpose()==Purpose.CULTIVATE)&&scoped(w,g,c);
   return preparedBaseReturn(w,g,c);
 }
 private record MissionChoice(CollectiveWorkAdvisor.Ranked rank,List<Candidate> ready,boolean prepared,String displaced,Set<String> directItems){
   Goal goal(){return rank.bid().goal();}
 }
 private boolean replacementCandidate(Worker w,Goal g,Candidate c,Option o,boolean concreteOnly){
   boolean requested=w.group.commitments.requested(g,w.level.getGameTime());
   var shortage=w.group.strategicStock.get(g.subject());
   boolean depositDemand=g.purpose()==Purpose.DELIVER&&(hasDepositDemand(w,c,g.subject())
     // An observed direct surplus deposit can also address a confirmed
     // unfilled shared reserve; stale/fully covered stock is not that reason.
     ||o.kind()==WorkDirector.Kind.HAUL&&!o.taking()&&c.quantity()>0&&shortage!=null
       &&shortage.completeObservation()&&shortage.acquisitionDeficit()>0);
   boolean concrete=c.offer().kind()!=WorkDirector.Kind.SCOUT;
   boolean focused=ordinarySurvey(c)&&((g.purpose()==Purpose.SUPPLY||g.purpose()==Purpose.CULTIVATE)&&scoped(w,g,c)
       ||g.purpose()==Purpose.SURVEY&&!groupSurveyFocus(w).equals("frontier"));
   return IdleWorkAdvisor.replacementWorth(g.purpose(),concrete,directedTrip(c),escapeTrip(c),focused,g.purpose()==Purpose.DELIVER?depositDemand:requested,concreteOnly);
 }
 private MissionChoice rankMission(Worker w,List<Candidate> options,Map<Candidate,Option> descriptions,Goal replacing,boolean concreteOnly){
   var admitted=new HashMap<String,List<Candidate>>();var bids=new ArrayList<CollectiveWorkAdvisor.Bid>();var closures=new HashSet<String>();
   var genericCargo=new HashMap<String,Set<String>>();
   var directInputs=new HashMap<String,Set<String>>();
   var held=CraftBackend.plainStock(w.actor.inventory().stage());
   var recipeIndex=production.adviceView(w.level);
   for(var g:w.group.commitments.workPool().goals(w.group.goals)){
     if(!eligibleGoal(w,g)||!w.group.commitments.available(g)||replacing!=null&&g.key().equals(replacing.key()))continue;
     var ready=options.stream().filter(c->assignmentCandidate(w,g,c,descriptions.get(c))&&initial(w,g,c,descriptions.get(c))
       &&(replacing==null||replacementCandidate(w,g,c,descriptions.get(c),concreteOnly))).toList();
     if(ready.isEmpty())continue;
     admitted.put(g.key(),ready);
     boolean plotAction=g.purpose()==Purpose.CULTIVATE&&ready.stream().anyMatch(c->Set.of(WorkDirector.Kind.TILL,WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST).contains(c.offer().kind()));
     boolean concrete=ready.stream().anyMatch(c->c.offer().kind()!=WorkDirector.Kind.SCOUT);
     int readiness=CollectiveWorkAdvisor.admittedReadiness(ready.size(),g.key().equals("INFRASTRUCTURE:escape"),plotAction,concrete,g.purpose()==Purpose.SURVEY);
     double local=ready.stream().mapToDouble(c->c.offer().benefit()/(1+c.offer().effort())).max().orElse(0);
     double urgency=g.key().equals("INFRASTRUCTURE:escape")?32:g.purpose()==Purpose.SUPPLY&&g.subject().equals("food")?Math.max(0,16-w.actor.hunger)*3:0;
     if(g.purpose()==Purpose.CULTIVATE)urgency+=CultivationSupplyAdvisor.readiness(plotAction,count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:wheat_seeds")>0,hoeSlot(w)>=0,!w.group.water.isEmpty())*8;
     var bottleneck=w.group.bottlenecks.get(g.key());if(bottleneck!=null)urgency+=bottleneck.urgency();
     if(preparedCarrier(w,g)&&ready.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.FACILITY||districtTrip(c))){
       closures.add(g.key());urgency+=24;
     }
     boolean materialHelp=g.purpose()==Purpose.DELIVER&&ready.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.HAUL&&!describe(w,c).taking()&&hasDepositDemand(w,c,g.subject()));
     bids.add(new CollectiveWorkAdvisor.Bid(g,readiness,local,materialHelp||w.group.commitments.requested(g,w.level.getGameTime()),urgency+(materialHelp?24:0)));
     if(!w.group.cx0&&!w.group.cx4){
       if(g.purpose()==Purpose.DELIVER&&!materialHelp){
         var items=new HashSet<String>();
         for(var c:ready)if(c.offer().kind()==WorkDirector.Kind.HAUL&&!describe(w,c).taking()
             &&!isAid(c)&&!isRelay(c)&&c.item()!=null)items.add(c.item());
         if(!items.isEmpty())genericCargo.put(g.key(),items);
       }
       // A validated direct placement or native recipe is a use for actual
       // held stock; an acquisition suggestion by itself is not.
       if(Set.of(Purpose.INFRASTRUCTURE,Purpose.FACILITY,Purpose.EQUIP,Purpose.CULTIVATE,Purpose.SUPPLY).contains(g.purpose())){
         var items=new HashSet<String>();
         for(var c:ready){
           var kind=c.offer().kind();
           if(c.item()!=null&&count(held,c.item())>0&&
               (g.purpose()==Purpose.INFRASTRUCTURE&&(kind==WorkDirector.Kind.ROAD||projectLight(w,c))&&c.offer().target().startsWith("engineering:")
                ||g.purpose()==Purpose.CULTIVATE&&kind==WorkDirector.Kind.PLANT
                ||g.purpose()==Purpose.FACILITY&&kind==WorkDirector.Kind.FACILITY))
             items.add(c.item());
           if(kind==WorkDirector.Kind.PRODUCE&&recipeIndex!=null){
             var advice=w.planOffers.getOrDefault(c.offer().identity(),Map.of()).get(g.key());
             if(advice!=null&&advice.revision().equals(recipeIndex.revision()))
               advice.first().filter(step->step.mode()!=RecipeNeedAdvisor.Mode.ACQUIRE)
                 .flatMap(step->RecipeNeedAdvisor.action(recipeIndex,step))
                 .filter(action->action.consumes().entrySet().stream().allMatch(e->count(held,e.getKey())>=e.getValue()))
                 .ifPresent(action->items.addAll(action.consumes().keySet()));
           }
         }
         if(!items.isEmpty())directInputs.put(g.key(),items);
       }
     }
   }
   var ranked=CollectiveWorkAdvisor.rankForAssignment(bids,w.group.commitments.active().stream().filter(m->replacing==null||!m.actor().equals(w.actor.getUUID())).map(SettlementCommitments.Mission::goal).toList(),Math.max(1,w.group.memberCount),closures);
   var directRanked=CollectiveWorkAdvisor.preferDirectUse(ranked,genericCargo,directInputs);
   if(directRanked.isEmpty())return null;
   var first=directRanked.get(0);
   String displaced=ranked.get(0).equals(first)?null:ranked.get(0).bid().goal().key();
   // A genuine direct-use decision retains precedence; continuation only
   // selects another already-admitted, concrete batch at a free boundary.
   if(replacing==null&&displaced==null){
     if(w.group.commitments.workPool().deferOrdinaryAssignment(w.actor.getUUID(),directRanked,closures,w.actor.hunger<=7,w.level.getGameTime()))return null;
     first=w.group.commitments.workPool().continuation(w.actor.getUUID(),directRanked,closures,w.actor.hunger<=7,w.level.getGameTime()).orElse(first);
   }
   String key=first.bid().goal().key();
   return new MissionChoice(first,admitted.get(key),closures.contains(key),displaced,directInputs.getOrDefault(key,Set.of()));
 }
 private List<Candidate> assignMission(Worker w,MissionChoice choice,Map<Candidate,Option> descriptions){
   if(choice==null||w.group.commitments.current(w.actor.getUUID()).isPresent())return List.of();
   var best=choice.goal();
   if(!eligibleGoal(w,best)||!w.group.commitments.available(best)||!currentObjective(w,best))return List.of();
   var ready=choice.ready().stream().filter(c->assignmentCandidate(w,best,c,descriptions.get(c))&&initial(w,best,c,descriptions.get(c))).toList();
   if(ready.isEmpty())return List.of();
   var m=w.group.commitments.assign(w.actor.getUUID(),best,w.level.getGameTime()).orElse(null);
   if(m!=null){
       if(choice.displaced()!=null)report(w,"L2_DIRECT_MATERIAL_USE","instead_of="+choice.displaced()+" chosen="+best.key()+" actual_items="+choice.directItems()+" credit=0");
       w.group.preparationsDirty=true;
       if(choice.prepared())report(w,"L2_PREPARED_CLOSURE_ASSIGNED","role="+best.subject()+" mission_ref="+m.id()+" carrier="+w.actor.getUUID()+" credit=0");
       if(tableGoal(best)){
         var stub=w.group.facilityTasks.attach("table",w.actor.getUUID(),m.id()).orElse(null);
         if(stub==null){w.group.commitments.close(w.actor.getUUID(),m.id(),SettlementCommitments.State.PAUSED,"organization attachment denied",w.level.getGameTime());return List.of();}
         w.facilityIntent=new FacilityIntent(stub.id(),m.id(),stub.site(),w.group.cx5?Set.of(WorkDirector.Kind.ROAD,WorkDirector.Kind.LIGHT,WorkDirector.Kind.HAUL):Set.of(),w.group.cx0?Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN):Set.of());
         w.group.stock.attach(stub.id(),w.actor.getUUID(),m.id(),w.level.getGameTime());
         report(w,"ORG_TASK_ATTACHED","org_task="+stub.id()+" mission_ref="+m.id()+" intent="+w.facilityIntent.id());
         refreshTableIntent(w,w.tableHeld);
       }
       initializeIntent(w,m);w.blocked=0;w.group.planDirty=true;report(w,"MISSION_ASSIGNED","goal="+best.key()+" quantity="+m.goal().quantity()+" delivery="+best.delivery()+" id="+m.id()+" group="+w.group.id+" revision="+w.group.portfolioRevision);
       w.group.commitments.workPool().duty(w.actor.getUUID()).ifPresent(d->report(w,"L2_WORK_DUTY_BOUND","order="+d.order()+" duty="+d.id()+" mission_ref="+m.id()+" goal="+d.key()+" credit=0"));
       report(w,"L2_WORK_ASSIGNED","lane="+CollectiveWorkAdvisor.lane(best)+" score="+choice.rank().score()+" first_candidates="+ready.size()+" workload="+CollectiveWorkAdvisor.workload(w.group.commitments.active().stream().map(SettlementCommitments.Mission::goal).toList()));
       for(var r:w.group.commitments.claimSupport(m,w.level.getGameTime()))report(w,"L2_ASSIST_ASSIGNED","parent="+r.parent()+" requester="+r.requester()+" helper="+m.id()+" goal="+m.goal().key());
       return ready.stream().filter(c->assignmentCandidate(w,best,c,descriptions.get(c))&&initial(w,best,c,descriptions.get(c))).toList();
   }
   return List.of();
 }

 private LocalTargetClaims targets(Worker w){return localTargets.computeIfAbsent(w.level,k->new LocalTargetClaims());}
 private Set<VoxelTerrain.Cell> treeFootprint(Worker w,BlockPos p){
   var logs=new HashSet<VoxelTerrain.Cell>();
   for(var seen:w.group.resources.values())if(seen.state().is(BlockTags.LOGS)&&Math.abs(seen.pos().getX()-p.getX())<=4&&Math.abs(seen.pos().getZ()-p.getZ())<=4&&Math.abs(seen.pos().getY()-p.getY())<=12)logs.add(resourceCell(seen.pos()));
   return LocalTargetClaims.tree(resourceCell(p),logs);
 }
 private static int observedStem(Worker w,BlockPos p){
   // Only fully observed same-species vertical stem geometry. Unknown top is not short.
   var l=w.level;var base=l.getBlockState(p);
   if(!base.is(BlockTags.LOGS)||!known(w,p.below())||l.getBlockState(p.below()).is(BlockTags.LOGS))return 0;
   for(int h=1;h<=8;h++){
     var q=p.above(h);
     if(!known(w,q))return 0;
     var state=l.getBlockState(q);
     if(!sight(w,q,state.isAir()))return 0;
     if(!state.is(BlockTags.LOGS))return h;
     if(!state.is(base.getBlock())||!land(w,q))return 0;
   }
   return 0;
 }
 /** Prefer an observed grounded trunk even when foliage hides its top.
  * Do not infer unseen blocks or prohibit higher logs outright. */
 private int treeStartBonus(Worker w,BlockPos p){
   if(observedStem(w,p)>0)return 32;
   var below=p.below();
   if(!known(w,below))return 0;
   var state=w.level.getBlockState(below);
   return (state.is(Blocks.DIRT)||state.is(Blocks.GRASS_BLOCK))&&sight(w,below,false)?24:0;
 }
 private boolean forestryContinuation(Worker w,Seen seen,long now){
   if(!seen.state().is(BlockTags.LOGS))return false;
   return w.group.forestryProjects.productiveContinuation(w.group.id.toString().replace("-",""),
       new ForestryWorkJournal.Target(resourceCell(seen.pos()),claim(w,seen.pos()),seen.state().toString()),seen.output(),now);
 }
 private boolean treeCandidate(Worker w,BlockPos p){
   return targets(w).available(w.actor.getUUID(),LocalTargetClaims.Kind.TREE,treeFootprint(w,p),w.level.getGameTime());
 }
 private void reconcileSupport(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m==null||w.task!=null||!currentObjective(w,m.goal()))return;
   var receipt=w.group.commitments.takeSupport(w.actor.getUUID(),m.id(),w.level.getGameTime()).orElse(null);
   if(receipt==null)return;
   String key=receipt.goalKey();BlockPos station=key.equals("FACILITY:table")?w.station:key.equals("FACILITY:furnace")?w.furnace:null;
   boolean observed=station!=null&&known(w,station)&&land(w,station)&&
     w.level.getBlockState(station).is(key.equals("FACILITY:table")?Blocks.CRAFTING_TABLE:Blocks.FURNACE)
     &&w.group.board.site(key.substring("FACILITY:".length())).filter(station::equals).isPresent();
   if(observed){
     if(w.intent!=null&&w.intent.mission().equals(m.id()))w.intent.observe("support:"+key,1,1,w.level.getGameTime());
     boolean novel=w.missionBudget.condition(m.id(),"support:"+key);
     // A changed actual station requires revalidation, not blind replay of
     // old steps. Pending heat and actual held resources remain untouched.
     if(w.adviceFuture!=null)w.adviceFuture.cancel(true);
     w.adviceFuture=null;w.adviceKey=null;w.advice=List.of(); // next decision revalidates the existing suffix
     if(novel){w.blocked=0;w.blockedSince=-1;}w.group.planDirty=true;
   }
   report(w,"L2_SUPPORT_RECHECK","parent="+m.id()+" helper="+receipt.helper()+" effect="+receipt.effect()+" goal="+key+" actual_condition="+observed+" recipient_credit=0");
 }
 private void choose(Worker w,Mob threat){
   if(w.group.cx0&&w.group.facilityTasks.current("table").filter(t->t.state()==FacilityCommitment.State.ACCEPTED).isPresent())return;
   if(w.group.cx0&&threat!=null&&threat.isAlive()&&w.actor.hasLineOfSight(threat)&&w.actor.distanceToSqr(threat)<=64){
     report(w,w.group.cx5?"CX5_ABORTED":w.group.cx4?"CX4_ABORTED":"CX0_ABORTED","reason=THREAT");revoke(w.actor);return;
   }
   var now=w.level.getGameTime();w.cooldown.entrySet().removeIf(e->e.getValue()<=now);
   w.restricted.clear();w.scopes.clear();w.receiptOffers.clear();w.craftAdvice.clear();w.planOffers.clear();w.aidDependencies.clear();probeContinuation(w);refreshFacilities(w);reconcileSupport(w);w.goalCooldown.entrySet().removeIf(e->e.getValue()<=now);var decisionStock=CraftBackend.plainStock(w.actor.inventory().stage());w.decisionFurnaces=count(decisionStock,"minecraft:furnace");w.decisionChests=count(decisionStock,"minecraft:chest");refreshTableIntent(w,count(decisionStock,TablePlacementPort.ITEM));planGroup(w);refreshPreparations(w);var out=new ArrayList<Candidate>();var a=w.actor;
   if(threat!=null&&threat.isAlive()&&a.hasLineOfSight(threat)&&a.distanceToSqr(threat)<=64){
     boolean close=a.isWithinMeleeAttackRange(threat);
     boolean strong=a.getHealth()>a.getMaxHealth()*.65f&&a.hunger>6;
     var others=move.visibleThreats(a,threat.getUUID());var projectiles=move.incomingProjectiles(a);
     boolean slot=defenseSlot(w,threat);
     boolean engage=strong&&slot&&inside(w,threat.blockPosition())&&(close||weapon(w)||CombatSession.rangedReady(a,threat))&&!others.saturated()&&others.count()==0&&!projectiles.saturated()&&projectiles.count()==0;
     report(w,"DEFENSE_ADVICE","target="+threat.getUUID()+" engage="+engage+" slot="+slot+" strong="+strong+" additional="+others.count()+" projectiles="+projectiles.count());
     String target=threat.getUUID().toString();
     if(engage&&!w.cooldown.containsKey("DEFEND:"+target))offer(out,w,WorkDirector.Kind.DEFEND,target,null,null,0,1000,0,threat,null,false);
     else offer(out,w,WorkDirector.Kind.EVADE,target,null,null,0,1000,0,threat,null,false);
     commitBest(w,out);return;
   }
   // Final equipment transfer is an actual inventory-to-equipment move at a safe task boundary,
   // never the visual presentation stack used by MiningSession.
   if(technology(w)&&!a.getMainHandItem().is(Items.IRON_PICKAXE)&&ironPickReady(w))a.inventory().equipIronPick(a);
   int protectionChanges=a.inventory().maintainProtection(a);if(protectionChanges>0)report(w,"EQUIPMENT_READY","count="+protectionChanges+" "+a.inventory().equipmentSummary(a));
   var inv=a.inventory().stage();var stock=CraftBackend.plainStock(inv);

   if(a.hunger<16&&nutritionCapability.choose(a,w.level,16).isPresent())offer(out,w,WorkDirector.Kind.EAT,"nutrition",null,null,0,130,0,null,null,false);
   int inspected=0;
   for(var e:w.level.getEntitiesOfClass(ItemEntity.class,a.getBoundingBox().inflate(8),x->x.isAlive()&&!x.hasPickUpDelay())){
     if(inspected++>=24)break;
     var st=e.getItem();var role=category(w,st);boolean tool=st.is(net.minecraft.tags.ItemTags.PICKAXES)||equipmentMatches(w,st,"weapon")||st.getItem() instanceof net.minecraft.world.item.HoeItem||equipmentMatches(w,st,"shield")||equipmentMatches(w,st,"chest_armor")||ActorInventory.plainBow(st);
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
   // Fair semantic sample: abundant stone or grass must not crowd every tree and food observation out.
   var countsByOutput=new HashMap<String,Integer>();
   int admittedResources=0;
   var resourceOrigin=a.blockPosition();
   var resourceMission=w.group.commitments.current(a.getUUID()).orElse(null);
   var forestryContinuations=new HashSet<BlockPos>();
   var resourceCandidates=ResourceSelection.rank(queryResources(w,now),100,x->x.pos().distSqr(resourceOrigin),
     x->known(w,x.pos())&&capability.computeIfAbsent(x.state(),state->canMine(w,state)),
     x->{
       boolean continuation=forestryContinuation(w,x,now);
       if(continuation)forestryContinuations.add(x.pos());
       return continuation||resourceMission!=null&&w.resourceProcess.related(resourceMission.id(),x.output(),resourceCell(x.pos()),now);
     });
   for(var ranked:WorkDirector.diversePrefix(resourceCandidates,x->x.fact().output(),64)){
     if(admittedResources>=30)break;
     var s=ranked.fact();
     if(!MiningResources.allowed(s.state())&&!s.state().is(Blocks.SWEET_BERRY_BUSH))continue;
     var p=s.pos();if(plannedMineCell(w,p)||countsByOutput.getOrDefault(s.output(),0)>=6||!ledger.free(claim(w,p)))continue;
     if(w.cooldown.containsKey("ACQUIRE:"+p.toShortString())||!known(w,p)||!w.level.getBlockState(p).equals(s.state())||!sight(w,p,false)||!land(w,p))continue;
     if(s.state().is(Blocks.SWEET_BERRY_BUSH)){
       if(heldNutrition(w,inv)<nutritionNeed(a.hunger,8)&&!w.cooldown.containsKey("ACQUIRE_FOOD:"+p.toShortString())){
         countsByOutput.merge(s.output(),1,Integer::sum);admittedResources++;
         offer(out,w,WorkDirector.Kind.ACQUIRE_FOOD,p.toShortString(),p,s.output(),1,a.hunger<16?150:58,Math.sqrt(ranked.distanceSquared())/8,null,null,true);
       }
       continue;
     }
     // Preserve the surface and existing traveled support; mine only exposed side/top resources.
     if(!resourceSurfaceSafe(w,p)||!targets(w).retryResource(resourceCell(p),now)||plannedMineCell(w,p))continue;
     boolean log=s.state().is(BlockTags.LOGS);
     if(log&&!treeCandidate(w,p)||!log&&MiningResources.mineral(s.state())!=null&&!mineralReady(w,p))continue;
     if(!fit.computeIfAbsent(s.output(),key->{var id=net.minecraft.resources.ResourceLocation.tryParse(key);return id!=null&&BuiltInRegistries.ITEM.containsKey(id)&&a.inventory().stage().addItem(new ItemStack(BuiltInRegistries.ITEM.get(id))).isEmpty();}))continue;
     int deficit=log?w.group.materialNeed:w.group.mineralNeed;
     double val=log?50+(forestryContinuations.contains(p)?45:treeStartBonus(w,p)):s.output().equals("minecraft:diamond")?66:s.output().equals("minecraft:raw_iron")?49:s.output().equals("minecraft:cobblestone")||s.output().equals("minecraft:cobbled_deepslate")?39:42;
     if(!log&&MiningResources.mineral(s.state())!=null&&reach(w,p,false))val+=15;
     countsByOutput.merge(s.output(),1,Integer::sum);admittedResources++;
     offer(out,w,WorkDirector.Kind.ACQUIRE,p.toShortString(),p,s.output(),1,val+Math.min(15,deficit)+(ranked.related()?20:0),Math.sqrt(ranked.distanceSquared())/7,null,null,true);
   }
   terrainOffers(w,out,stock);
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
         if(!w.group.facilityPlan.site(role.getKey()).filter(p::equals).isPresent())continue;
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
   if(excess(count(stock,"minecraft:cobblestone"),reserve(w,new ItemStack(Items.COBBLESTONE),inv,stock),1)>0){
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
     if(storage.pos().distSqr(a.blockPosition())>100)continue;
     if(playerUsing(w,storage)||w.group.relayLocks.locked(storage.store(),now))continue;
     // Refresh from L4 only when this actor can actually inspect the owned chest.
     if(reach(w,storage.pos(),false)&&StorageExecution.visible(a,w.level,storage.pos()).orElse(null)==storage.identity()){
       observeWarehouse(w,storage,StorageExecution.snapshot(storage.identity()),now);
     }
     if(!w.group.stock.fresh(storage.store(),now,STOCK_AGE)){
       int before=out.size();
       offer(out,w,WorkDirector.Kind.INSPECT,storage.role(),storage.pos(),null,0,74,2,null,null,true);
       if(!w.group.cx0&&out.size()>before&&depositOpportunity(w,storage)){
         var candidate=out.get(out.size()-1);
         for(var goal:localOfferGoals(w))if(deliveryGoal(goal)&&goal.subject().equals(storage.category()))
           w.scopes.computeIfAbsent(candidate.offer().identity(),k->new HashMap<>()).put(goal.key(),1);
       }
       continue;
     }
     // Last confirmed stock is advisory; current chest contents must be rechecked at arrival.
     for(var entry:storage.observed().entrySet()){
       int have=count(stock,entry.getKey());boolean food=storage.category().equals("food");
       var id=net.minecraft.resources.ResourceLocation.tryParse(entry.getKey());if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
       var st=new ItemStack(BuiltInRegistries.ITEM.get(id));int demand=reserve(w,st,inv,stock);
       int available=visibleStock(w,storage.store(),entry.getKey(),now);
       if(available>0&&ledger.free(claim(w,storage.pos()))){
         int offered=Math.min(16,available);
         int fits=offered-a.inventory().stage().addItem(st.copyWithCount(offered)).getCount();
         if(fits<=0)continue;
         available=Math.min(available,fits);
         int personal=demand!=Integer.MAX_VALUE&&have<demand&&(!food||a.hunger<16)?Math.min(demand-have,entry.getValue()):0;
         String name="take:"+storage.role()+":"+entry.getKey();
         offer(out,w,WorkDirector.Kind.HAUL,name,storage.pos(),entry.getKey(),Math.min(16,available),food&&personal>0?110:62,reach(w,storage.pos(),false)?0:2,null,null,true);
         if(personal==0)w.restricted.add(WorkDirector.Kind.HAUL+":"+name);
         var dependency=w.group.stock.forMember(a.getUUID(),dependencyMission(w),storage.store(),entry.getKey(),now).orElse(null);
         int protectedAmount=dependency==null?prospectiveHold(w,storage.store(),entry.getKey(),now):dependency.held();
         if(protectedAmount>0){
           w.restricted.add(WorkDirector.Kind.HAUL+":"+name);
           w.scopes.computeIfAbsent(WorkDirector.Kind.HAUL+":"+name,k->new HashMap<>()).put("FACILITY:table",Math.min(available,protectedAmount));
         }
         if(shareablePick(st)&&!supports(w,Blocks.STONE.defaultBlockState())&&storage.category().equals("general")&&protectedAmount==0)
           w.scopes.computeIfAbsent(WorkDirector.Kind.HAUL+":"+name,k->new HashMap<>()).put("EQUIP:basic_pick",1);
         if(st.is(Items.WHEAT_SEEDS)&&have==0&&CultivationSupplyAdvisor.target(w.group.desiredPlots,w.group.farm.planted())>0){
           int qty=Math.min(Math.min(4,available),CultivationSupplyAdvisor.target(w.group.desiredPlots,w.group.farm.planted()));
           w.scopes.computeIfAbsent(WorkDirector.Kind.HAUL+":"+name,k->new HashMap<>()).put("CULTIVATE:food",qty);
         }
       }
     }
   }
   boolean localSeedWithdrawal=out.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")&&"minecraft:wheat_seeds".equals(c.item())
     &&w.scopes.getOrDefault(c.offer().identity(),Map.of()).containsKey("CULTIVATE:food")&&!w.cooldown.containsKey(c.offer().identity()));
   if(CultivationSupplyAdvisor.gatherLocal(count(stock,"minecraft:wheat_seeds"),w.group.heldSeeds,w.group.sharedSeeds,w.group.desiredPlots,w.group.farm.planted(),cultivating,localSeedWithdrawal)){
     for(var p:w.group.seeds.keySet().stream().filter(x->known(w,x)&&x.distSqr(a.blockPosition())<=100)
         .filter(x->ledger.free(claim(w,x))&&!w.cooldown.containsKey("SEED_GATHER:"+x.toShortString()))
         .filter(x->w.level.getBlockState(x).is(Blocks.SHORT_GRASS)&&land(w,x)&&sight(w,x,false))
         .sorted(Comparator.comparingDouble(x->x.distSqr(a.blockPosition()))).limit(8).toList())
       offer(out,w,WorkDirector.Kind.SEED_GATHER,p.toShortString(),p,"minecraft:wheat_seeds",1,74,Math.sqrt(p.distSqr(a.blockPosition()))/8,null,null,true);
   }
   var offeredDeposits=new HashSet<String>();
   for(int i=0;i<inv.getContainerSize();i++){
     var s=inv.getItem(i);if(s.isEmpty()||!s.getComponentsPatch().isEmpty()||!offeredDeposits.add(item(s)))continue;
     String type=category(w,s);if(type==null)continue;
     int surplus=excess(count(stock,item(s)),reserve(w,s,inv,stock),16);
     if(surplus<=0)continue;
     var options=w.warehouses.values().stream().filter(storage->storage.pos().distSqr(a.blockPosition())<=100&&ledger.free(claim(w,storage.pos())))
       .map(storage->capacityStore(w,storage,now)).toList();
     for(var ranked:WarehouseCapacityAdvisor.rank(options,type,item(s),surplus,s.getMaxStackSize()).stream().limit(3).toList()){
       var storage=w.warehouses.get(ranked.store().role());
       var demand=materialDemand(w,item(s),type,storage.store());
       var stable=stableDonorNeed(w,item(s),type,storage.store());
       double benefit=102+Math.max(-15,Math.min(15,ranked.score()))+(demand.isPresent()||stable.isPresent()?35:0);
       offer(out,w,WorkDirector.Kind.HAUL,storage.role()+":"+item(s),storage.pos(),item(s),stable.map(n->Math.min(n.missing(),ranked.quantity())).orElseGet(()->demand.map(n->Math.min(n.quantity(),ranked.quantity())).orElse(ranked.quantity())),benefit,ranked.store().distance()/8,null,null,true);
       if(shareablePick(s)&&storage.category().equals("general")&&w.group.toolGap>0)
         w.scopes.computeIfAbsent("HAUL:"+storage.role()+":"+item(s),k->new HashMap<>()).put("SUPPLY:tools",Math.min(2,Math.min(surplus,w.group.toolGap)));

     }
   }
   farmOffers(w,out,stock);irrigationOffers(w,out,stock);
   forestOffers(w,out,stock);animalOffers(w,out,stock);planGroup(w);refreshPreparations(w);
   if((w.group.mineSite==null||w.group.mineSite.terminal())&&now-w.lastMinePlanning>=40&&supports(w,Blocks.STONE.defaultBlockState())){
     w.lastMinePlanning=now;planMineSite(w);
   }
   mineOffers(w,out);engineeringOffers(w,out,stock);shelterOffers(w,out,stock);lightingOffers(w,out,stock);relayOffers(w,out);aidOffers(w,out);aidRuleOffers(w,out,stock);boolean pendingRules=ruleOffers(w,out,stock);materialReceiptOffers(w,out,stock);districtTripOffers(w,out,stock);expeditionOffers(w,out,stock);
   var waitingMission=w.group.commitments.current(a.getUUID()).orElse(null);
   boolean waitingAdvice=pendingRules&&w.adviceFuture!=null&&!w.adviceFuture.isDone();
   boolean usefulNow=waitingAdvice&&out.stream().anyMatch(c->{
     if(w.cooldown.containsKey(c.offer().identity()))return false;
     var option=describe(w,c);
     if(safety(option)||urgentFood(w,c)||collectHeat(c))return true;
     if(c.offer().kind()==WorkDirector.Kind.SCOUT&&!districtTrip(c))return false;
     return waitingMission!=null&&waitingMission.goal().purpose()!=Purpose.SURVEY?allowed(w,waitingMission.goal(),c,option):
       w.group.goals.stream().anyMatch(g->eligibleGoal(w,g)&&w.group.commitments.available(g)&&initial(w,g,c,option)&&allowed(w,g,c,option));
   });
   if(waitingAdvice&&!usefulNow){
     if(w.recipeGraceAt<0){w.recipeGraceAt=now-w.lastRecipeGrace>=40?now:now-10;if(w.recipeGraceAt==now)w.lastRecipeGrace=now;}
     if(IdleWorkAdvisor.awaitAdvice(waitingAdvice,usefulNow,now,w.recipeGraceAt)){
       w.idleReason=IdleWorkAdvisor.Reason.RECIPE_PENDING;
       if(w.recipeGraceAt==now)report(w,"RECIPE_DECISION_GRACE","ticks=10 reason=await_current_native_advice");
       return;
     }
   }else if(!waitingAdvice)w.recipeGraceAt=-1;
   // Scout scores are bounded by 24; no need to raycast 108 fallback cells when better work exists.
   var active=w.group.commitments.current(a.getUUID()).orElse(null);
w.surveyOfferGate=null;   var admissibleGoals=active==null?w.group.goals.stream().filter(g->eligibleGoal(w,g)&&w.group.commitments.available(g)).toList():List.<Goal>of();
   var surveyGoal=w.group.goals.stream().filter(g->g.purpose()==Purpose.SURVEY).findFirst().orElse(null);
   boolean surveyMission=active!=null&&active.goal().purpose()==Purpose.SURVEY;
   boolean surveyAlternative=active!=null&&!w.group.cx0&&w.blocked>=2&&!pendingHeat(w,active)&&workPoolReview(w,active,now)
     &&surveyGoal!=null&&w.group.profile.permits(surveyGoal)&&eligibleGoal(w,surveyGoal)&&w.group.commitments.available(surveyGoal)
     &&out.stream().noneMatch(c->candidateLive(w,c)&&allowed(w,active.goal(),c,describe(w,c)));
   boolean independentSurvey=surveyMission||surveyAlternative||active==null&&surveyGoal!=null&&eligibleGoal(w,surveyGoal)&&w.group.commitments.available(surveyGoal);
   long dependentScouts=workers.values().stream().filter(x->x.group==w.group&&x!=w&&x.task!=null&&x.selected!=null&&ordinarySurvey(x.selected)
     &&x.group.commitments.current(x.actor.getUUID()).filter(m->m.goal().purpose()==Purpose.SURVEY).isEmpty()).count();
   boolean dependencySlot=dependentScouts<Math.max(1,(w.group.memberCount+7)/8);
   boolean surveySlot=surveyCapacity(w)&&(independentSurvey||dependencySlot);
   if(independentSurvey||WorkDirector.choose(out.stream().filter(c->{var o=describe(w,c);return candidateLive(w,c)&&(active==null?admissibleGoals.stream().anyMatch(g->assignmentCandidate(w,g,c,o)&&initial(w,g,c,o)):allowed(w,active.goal(),c,o));}).map(Candidate::offer).toList(),w.cooldown.keySet()).map(WorkDirector.Decision::score).orElse(0.0)<=24){
     if(!surveySlot)w.surveyOfferGate=surveyCapacity(w)?"survey_slot_inactive":"survey_capacity_full";
      var origin=a.blockPosition();var base=w.group.baseSite;
     boolean returnBase=base!=null&&origin.distSqr(base)>36&&count(stock,"minecraft:crafting_table")+count(stock,"minecraft:chest")+count(stock,"minecraft:furnace")>0;
     BlockPos baseLeg=null;double baseDistance=returnBase?origin.distSqr(base):0;
     // Only base-return uses a direct visible approach waypoint; ordinary survey uses L0 map frontiers.
     if(returnBase){
       var offsets=SCOUT_OFFSETS;
       for(int i=0;i<Math.min(72,offsets.size());i++){
         var p=origin.offset(offsets.get(Math.floorMod(w.scoutCursor++,offsets.size())));
         if(p.distSqr(base)>=baseDistance||!known(w,p)||HumanProtection.protectedNear(w.level,p)||w.group.context.guarded(contextPos(p))||!w.group.frontier.retry(p,now)||!MoveSession.supported(origin,p)||!walkStand(w,p)||!move.destinationAvailable(a,p)||!walkSight(w,p))continue;
         baseDistance=p.distSqr(base);baseLeg=p.immutable();
       }
     }
     if(baseLeg!=null&&!surveyMission)offer(out,w,WorkDirector.Kind.SCOUT,"base-return:"+baseLeg.toShortString(),baseLeg,null,0,40,0,null,null,true);
     if(surveySlot&&(baseLeg==null||independentSurvey)){
       int offered=0;
       var frontiers=w.group.observedMap.frontiers(resourceCell(origin),now,24,c->inside(w,pos(c)),
           c->surveyEvidenceEligible(w,c,now));
       boolean outward=w.group.explorationPressure;
       if(outward&&w.group.anchor!=null)frontiers=frontiers.stream().sorted(Comparator.comparingDouble((ObservedWorldMap.Frontier q)->q.score()+Math.sqrt(pos(q.cell()).distSqr(w.group.anchor))*.7).reversed()).toList();
       if(frontiers.isEmpty())w.surveyOfferGate="no_frontier";
       for(var frontier:frontiers){
          var c=frontier.cell();var p=new BlockPos(c.x(),c.y(),c.z());
          String blocked=null;
          if(!surveyCandidate(w,p,now))blocked="frontier_candidate_rejected";
          else if(!known(w,p))blocked="frontier_unknown";
          else if(HumanProtection.protectedNear(w.level,p))blocked="frontier_protected";
          else if(w.group.context.guarded(contextPos(p)))blocked="frontier_guarded";
          else if(!w.group.frontier.retry(p,now))blocked="frontier_retry";
          else if(!MoveSession.supported(origin,p))blocked="frontier_unsupported";
          else if(!walkStand(w,p))blocked="frontier_no_stand";
          else if(!move.destinationAvailable(a,p))blocked="frontier_no_destination";
          else if(!targets(w).available(a.getUUID(),LocalTargetClaims.Kind.SURVEY,Set.of(c),now))blocked="frontier_target_unavailable";
          if(blocked!=null){if(w.surveyOfferGate==null)w.surveyOfferGate=blocked;continue;}
          // A shared stand observation is a goal hint; L0 navigation/L4 must prove the actual route.
          int before=out.size();
          offer(out,w,WorkDirector.Kind.SCOUT,p.toShortString(),p,null,0,Math.max(10,Math.min(24,frontier.score())),Math.sqrt(origin.distSqr(p))/12,null,null,true);
          if(out.size()>before){w.surveyOfferGate="offered";if(++offered>=8)break;}
       }
        if(offered==0&&w.surveyOfferGate==null)w.surveyOfferGate="frontier_offer_suppressed";
       // On a resource-poor start do not require a pre-populated frontier cache.
       // Fresh visible stand evidence still goes through the same native navigation.
       if(offered==0&&(outward||independentSurvey)){
          int fallbackBefore=out.size();
         var fallback=new ArrayList<BlockPos>();
         for(int i=0;i<24;i++){
           var q=origin.offset(SCOUT_OFFSETS.get(Math.floorMod(w.scoutCursor++,SCOUT_OFFSETS.size())));
           if(!surveyCandidate(w,q,now)||q.distSqr(origin)<9||!expeditionStand(w,q)
              ||!w.group.frontier.retry(q,now)||!w.group.observedMap.retry(resourceCell(q),now)
              ||!targets(w).available(a.getUUID(),LocalTargetClaims.Kind.SURVEY,Set.of(resourceCell(q)),now))continue;
           if(w.group.observedMap.unknown(resourceCell(q),c->inside(w,pos(c)))<4)continue;
           w.group.observedMap.stand(resourceCell(q),now,true);fallback.add(q);
         }
         fallback.stream().sorted(Comparator.comparingDouble((BlockPos q)->w.group.observedMap.unknown(resourceCell(q),c->inside(w,pos(c)))+(outward&&w.group.anchor!=null?Math.sqrt(q.distSqr(w.group.anchor))*.35:0)-Math.sqrt(q.distSqr(origin))*.25).reversed()).limit(3)
           .forEach(q->offer(out,w,WorkDirector.Kind.SCOUT,q.toShortString(),q,null,0,24,Math.sqrt(origin.distSqr(q))/12,null,null,true));
          if(out.size()>fallbackBefore)w.surveyOfferGate="offered";
          else if(now>=w.nextSurveyRecovery){
            w.nextSurveyRecovery=now+40;
            // Ordinary paths exhausted: keep survey authority and native checks,
            // but consider sparse unknowns or a wider currently visible stand.
            var recovery=w.group.observedMap.recoveryFrontiers(resourceCell(origin),now,24,c->inside(w,pos(c)),c->surveyEvidenceEligible(w,c,now));
            for(var f:recovery){
              var q=pos(f.cell());
              if(!surveyCandidate(w,q,now)||!expeditionStand(w,q)||!targets(w).available(a.getUUID(),LocalTargetClaims.Kind.SURVEY,Set.of(f.cell()),now))continue;
              offer(out,w,WorkDirector.Kind.SCOUT,q.toShortString(),q,null,0,10,Math.sqrt(origin.distSqr(q))/12,null,null,true);
              if(out.size()>fallbackBefore)break;
            }
            if(out.size()==fallbackBefore)for(int i=0;i<24;i++){
              var q=origin.offset(SURVEY_RECOVERY_OFFSETS.get(Math.floorMod(w.surveyRecoveryCursor++,SURVEY_RECOVERY_OFFSETS.size())));
              var cell=resourceCell(q);
              if(!surveyCandidate(w,q,now)||!w.group.observedMap.retry(cell,now)||w.group.observedMap.unknown(cell,c->inside(w,pos(c)))<1
                 ||!expeditionStand(w,q)||!targets(w).available(a.getUUID(),LocalTargetClaims.Kind.SURVEY,Set.of(cell),now))continue;
              w.group.observedMap.stand(cell,now,true);
              offer(out,w,WorkDirector.Kind.SCOUT,q.toShortString(),q,null,0,10,Math.sqrt(origin.distSqr(q))/12,null,null,true);
              if(out.size()>fallbackBefore)break;
            }
            if(out.size()>fallbackBefore)w.surveyOfferGate="recovery_offered";
          }
       }
     }
   }
   if(!w.group.cx0&&dependencySlot){
     var goals=localOfferGoals(w);
     // Prefer a task's actual shortage. With no relevant active mission, use L1's
     // current resource gap; never turn arbitrary warehouse takes into work.
     var shortageGoals=goals.stream().filter(goal->goal.purpose()==Purpose.SUPPLY&&Set.of("food","materials","minerals").contains(goal.subject())
           ||goal.purpose()==Purpose.CULTIVATE&&w.group.farm.planted()<w.group.desiredPlots&&count(stock,"minecraft:wheat_seeds")==0&&w.group.sharedSeeds==0)
       .filter(goal->currentObjective(w,goal)&&(!goal.subject().equals("minerals")||supports(w,Blocks.STONE.defaultBlockState()))
         &&!nativeStationBlocked(w,goal)
         &&out.stream().noneMatch(c->!ordinarySurvey(c)&&assignmentCandidate(w,goal,c,describe(w,c))&&initial(w,goal,c,describe(w,c)))).toList();
     String preferred=active!=null&&active.goal().purpose()==Purpose.SUPPLY?active.goal().subject():active!=null&&active.goal().purpose()==Purpose.CULTIVATE?"cultivate":groupSurveyFocus(w);
     var focus=shortageGoals.stream().sorted(Comparator.comparing((Goal g)->!(g.purpose()==Purpose.CULTIVATE?"cultivate":g.subject()).equals(preferred))
       .thenComparing(Comparator.comparingInt(Goal::priority).reversed())).findFirst().orElse(null);
     if(focus!=null)for(var candidate:out)if(ordinarySurvey(candidate))
       w.scopes.computeIfAbsent(candidate.offer().identity(),k->new HashMap<>()).put(focus.key(),1);
   }
   commitBest(w,out);
 }
 private static boolean collectHeat(Candidate c){return c.offer().kind()==WorkDirector.Kind.PRODUCE&&c.offer().target().startsWith("heat-collect:");}
 private String objectiveStatus(Worker w,Goal goal){
   if(tableGoal(goal)){
     var t=w.group.facilityTasks.current("table").orElse(null);
     if(t==null)return "TASK_ABSENT";
     if(t.state()==FacilityCommitment.State.UNCERTAIN||t.state()==FacilityCommitment.State.REVOKED||t.state()==FacilityCommitment.State.ACCEPTED)
       return "TASK_"+t.state();
   }
   if(!w.group.profile.permits(goal))return "PROFILE_DENIED";
   if(goal.purpose()==Purpose.PLAYER_AID&&!validAidGoal(w,goal))return "AID_INVALID";
   if(w.group.goals.stream().anyMatch(x->x.key().equals(goal.key())))return "CURRENT";
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   // Revalidate the paid batch at the execution boundary, not just at the
   // last portfolio refresh. A retained mission is not a fresh goal.
   if(paidHeatRetention(w,mission).filter(r->r.matches(mission,null,goal,true)).isPresent())return "CURRENT";
   var retention=mission==null?null:w.group.retainedMissions.get(mission.id());
   if(retention!=null&&retention.matches(mission,w.task==null?null:w.task.id(),goal,w.group.profile.permits(goal))){
     if(retention.reason()==StrategicContinuity.Reason.RESERVED_OR_PAID_HAUL){
       var r=w.relay;
       if(r==null||!r.mission().equals(mission.id())||!w.group.relayLocks.retains(r.lease(),r.ticket(),w.level.getGameTime()))return "RELAY_RETENTION_INVALID";
     }
     if(retention.reason()==StrategicContinuity.Reason.PAID_HEAT)return "HEAT_RETENTION_INVALID"; // live check above failed
     return "CURRENT";
   }
   return "PORTFOLIO_REMOVED";
 }
 private boolean currentObjective(Worker w,Goal goal){return objectiveStatus(w,goal).equals("CURRENT");}
 private boolean pendingHeat(Worker w,SettlementCommitments.Mission mission){
   var h=w.group.heat;
   return h!=null&&h.work().actor().equals(w.actor.getUUID())&&Objects.equals(h.work().mission(),mission.id())&&Set.of(HeatWork.State.WAITING,HeatWork.State.READY).contains(h.work().state());
 }
 private boolean pendingRecipe(Worker w,SettlementCommitments.Mission mission,long now){
   return w.adviceFuture!=null&&!w.adviceFuture.isDone()&&now>=w.adviceStarted&&now-w.adviceStarted<40
     &&w.adviceKey!=null&&w.adviceKey.roots().stream().anyMatch(r->r.goal().equals(mission.goal().key()));
 }
 private void admissionConflict(Worker w,WorkDirector.Offer offer,String reason){
   w.cooldown.put(offer.identity(),w.level.getGameTime()+30);
   w.idleReason=IdleWorkAdvisor.Reason.ADMISSION_CONFLICT;
   report(w,"ADMISSION_RETRY","kind="+offer.kind()+" target="+offer.target()+" reason="+reason+" cooldown=30");
 }
 private void diagnoseIdle(Worker w,List<Candidate> out,Map<Candidate,Option> descriptions){
    int eligible=0,available=0,admissible=0,ready=0;
    var goalFunnels=new ArrayList<String>();var availableGoals=new HashSet<String>();
    for(var g:w.group.goals)if(eligibleGoal(w,g)){
      eligible++;if(!w.group.commitments.available(g))continue;available++;availableGoals.add(g.key());
      int safetyN=0,allowedN=0,initialN=0,assignmentN=0,scopedN=0,restrictedN=0;
      for(var c:out){
        var option=descriptions.get(c);
        if(scoped(w,g,c))scopedN++;
        if(w.restricted.contains(c.offer().identity()))restrictedN++;
        if(safety(option)){safetyN++;continue;}
        if(!allowed(w,g,c,option))continue;
        allowedN++;
        if(!initial(w,g,c,option))continue;
        initialN++;
        if(assignmentCandidate(w,g,c,option))assignmentN++;
      }
      admissible+=initialN;ready+=assignmentN;
      int rejectSafety=safetyN,rejectAllowed=out.size()-safetyN-allowedN,rejectInitial=allowedN-initialN,rejectAssignment=initialN-assignmentN;
      String mainReject="NONE";int rejectN=0;
      if(rejectSafety>rejectN){mainReject="SAFETY";rejectN=rejectSafety;}
      if(rejectAllowed>rejectN){mainReject="ALLOWED";rejectN=rejectAllowed;}
      if(rejectInitial>rejectN){mainReject="INITIAL";rejectN=rejectInitial;}
      if(rejectAssignment>rejectN){mainReject="ASSIGNMENT";rejectN=rejectAssignment;}
      if(out.isEmpty()){mainReject="NO_OFFER";rejectN=0;}
      goalFunnels.add(g.key()+"{allowed_n="+allowedN+",initial_n="+initialN+",assignment_n="+assignmentN+",safety_n="+safetyN+",scoped_n="+scopedN+",restricted_n="+restrictedN+",max_reject="+mainReject+":"+rejectN+"}");
    }
    boolean pending=w.adviceFuture!=null&&!w.adviceFuture.isDone()&&w.level.getGameTime()-w.adviceStarted<40;
    w.idleReason=IdleWorkAdvisor.classify(w.group.goals.size(),eligible,available,out.size(),admissible,ready,pending);
    long now=w.level.getGameTime();
    if(now-w.lastBlocked>=60){
      w.lastBlocked=now;report(w,"IDLE_REASON","reason="+w.idleReason+" goals="+w.group.goals.size()+" eligible="+eligible+" available="+available+" candidates="+out.size()+" admissible="+admissible+" ready="+ready);
      if(Boolean.getBoolean("skylyn.research.snapshot")&&w.idleReason==IdleWorkAdvisor.Reason.SCOPE_MISMATCH)
        report(w,"IDLE_SCOPE_DETAIL","offers="+out.stream().limit(8).map(c->c.offer().identity()+" scopes="+w.scopes.getOrDefault(c.offer().identity(),Map.of())+" restricted="+w.restricted.contains(c.offer().identity())).toList()
          +" goals_available="+w.group.goals.stream().filter(g->eligibleGoal(w,g)&&w.group.commitments.available(g)).map(Goal::key).toList());
      if(Boolean.getBoolean("skylyn.research.snapshot")&&(w.idleReason==IdleWorkAdvisor.Reason.SCOPE_MISMATCH||w.idleReason==IdleWorkAdvisor.Reason.NO_LOCAL_OFFER)){
        int restrictedOffers=0,scopedOffers=0,scopePairs=0,scopePairsAvailable=0;
        for(var c:out){
          String identity=c.offer().identity();
          if(w.restricted.contains(identity))restrictedOffers++;
          var scopeMap=w.scopes.getOrDefault(identity,Map.of());
          if(!scopeMap.isEmpty())scopedOffers++;
          for(var key:scopeMap.keySet()){scopePairs++;if(availableGoals.contains(key))scopePairsAvailable++;}
        }
        var kindCounts=new TreeMap<String,Integer>();for(var c:out)kindCounts.merge(c.offer().kind().name(),1,Integer::sum);
        report(w,"IDLE_GOAL_FUNNEL","reason="+w.idleReason.name()+" out_n="+out.size()+" out_kinds="+kindCounts+" restricted_n="+restrictedOffers+" scoped_n="+scopedOffers+" scope_pairs="+scopePairs+" scope_pairs_available="+scopePairsAvailable+" eligible_n="+eligible+" available_n="+available+" active_exploration="+activeOrdinarySurveys(w)+" survey_limit="+w.group.surveyLimit+" survey_capacity="+surveyCapacity(w)+" goal_funnel="+(goalFunnels.isEmpty()?"none":String.join(";",goalFunnels)));
        boolean technologyMine=technology(w)&&availableGoals.stream().anyMatch(k->k.equals("FACILITY:furnace")||k.equals("EQUIP:iron_pickaxe")||k.equals("EQUIP:pick"));
        if(availableGoals.contains("SUPPLY:minerals")||technologyMine)report(w,"MINE_OFFER_GATE","goal="+(technologyMine?"TECHNOLOGY_FURNACE":"SUPPLY:minerals")+" gate="+(w.mineOfferGate==null?"not_evaluated":w.mineOfferGate)+w.mineOfferDenialDetail);
        if(availableGoals.contains("SURVEY:frontier"))report(w,"SURVEY_OFFER_GATE","goal=SURVEY:frontier gate="+(w.surveyOfferGate==null?"not_evaluated":w.surveyOfferGate));
      }
      for(var g:w.group.goals)if(preparedCarrier(w,g))
        report(w,"FACILITY_PREPARATION_WAIT","role="+g.subject()+" carrier="+w.actor.getUUID()+" held=1 reason=no_current_admitted_closure credit=0");
    }
  }
 private WorkExperience.Key experienceKey(Worker w,Candidate c){
   if(!directedTrip(c)||c.pos()==null)return null;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission==null)return null;
   var lead=leadIdentity(c);if(lead==null||lead.length()>96)return null;
   return new WorkExperience.Key(lead,districtTrip(c)?"district":"resource",resourceCell(w.actor.blockPosition()),resourceCell(c.pos()));
 }
 private Optional<WorkDirector.Decision> economicChoice(Worker w,List<Candidate> candidates){
   var byOffer=new HashMap<WorkDirector.Offer,ActionEconomics.Estimate>();
   long now=w.level.getGameTime();
   for(var c:candidates){
     var key=experienceKey(w,c);var sample=key==null?Optional.<WorkExperience.Sample>empty():w.group.experience.current(key,now);
     byOffer.put(c.offer(),ActionEconomics.rank(c.offer(),sample));
   }
   var chosen=WorkDirector.choose(byOffer.keySet(),w.cooldown.keySet(),o->byOffer.get(o).score());
   if(chosen.isPresent()){
     var e=byOffer.get(chosen.get().offer());
     if(e.measured())report(w,"L0_ECONOMIC_ADVICE","kind="+chosen.get().offer().kind()+" modifier="+e.modifier()+" scope=admitted_candidates");
   }
   return chosen;
 }
 private void accountEngineeringCost(Worker w,boolean ok,String outcome){
   if(w.task==null||w.selected==null)return;
   var target=w.selected.offer().target();
   if(!target.startsWith("engineering:")||!(w.selected.offer().kind()==WorkDirector.Kind.ROAD||w.selected.offer().kind()==WorkDirector.Kind.LIGHT))return;
   var end=target.indexOf(':',12);if(end<0)return;
   UUID project;try{project=UUID.fromString(target.substring(12,end));}catch(IllegalArgumentException ex){return;}
   long ticks=w.level.getGameTime()-w.task.issued();
   boolean placed=ok&&outcome.equals("PLACED");
   if(w.group.engineeringCosts.observe(project,w.task.id(),ticks,placed))
     report(w,"ENGINEERING_ACTION_COST","asset="+project+" actor_ticks="+ticks+" placed="+placed+" includes_upstream=false");
 }
 private void rememberTravelExperience(Worker w,boolean ok,String outcome){
   if(w.task==null||w.experienceKey==null||w.selected==null||!directedTrip(w.selected)||!live(w)||!processLive(w))return;
   var evidence=WorkExperience.movementOutcome(ok,w.verifiedApproach,outcome);
   if(evidence.isEmpty())return;
   boolean success=evidence.get();
   long now=w.level.getGameTime(),duration=now-w.task.issued();
   if(w.group.experience.observeCurrent(w.task.id(),w.actor.getUUID(),w.experienceKey,now,duration,success))
     report(w,"SHARED_TRAVEL_EXPERIENCE","purpose="+w.experienceKey.purpose()+" success="+success+" ticks="+duration+" physical_progress="+w.verifiedApproach+" stock_credit=0");
 }
 private void commitBest(Worker w,List<Candidate> out){commitBest(w,out,null);}
 /** Forced choice is local to this boundary, never carried across ticks or
  * installed as a separate scheduler/lease. */
 private void commitBest(Worker w,List<Candidate> out,MissionChoice substitution){
   var a=w.actor;var now=w.level.getGameTime();
   if(needsEscape(w))offer(out,w,WorkDirector.Kind.SCOUT,"escape-return:"+a.getUUID(),w.home,null,0,140,0,null,null,false);
   var descriptions=new HashMap<Candidate,Option>();for(var c:out)descriptions.put(c,describe(w,c));
   var m=w.group.commitments.current(a.getUUID()).orElse(null);
   // Standard guard / eating is standing authority, not a new organization-level task.
   var safetyOptions=w.group.cx0?List.<Candidate>of():out.stream().filter(c->safety(descriptions.get(c))||urgentFood(w,c)).toList();
   var emergencyOffers=safetyOptions.stream().map(Candidate::offer).toList();
   var emergency=w.group.profile==DelegationProfile.FULL&&!w.group.cx0
     ?FoodSecurityAdvisor.survivalChoice(emergencyOffers,w.cooldown.keySet()):WorkDirector.choose(emergencyOffers,w.cooldown.keySet());
   // A brief defense/retreat retry cooldown is not an inability to do the
   // interrupted productive mission. Do not spend its blocked-work budget.
   if(emergency.isEmpty()&&!out.isEmpty()&&out.stream().allMatch(c->c.offer().kind()==WorkDirector.Kind.DEFEND||c.offer().kind()==WorkDirector.Kind.EVADE))return;
   if(m!=null&&(m.goal().purpose()==Purpose.SURVEY||m.goal().purpose()==Purpose.EQUIP||m.goal().purpose()==Purpose.FACILITY||m.goal().purpose()==Purpose.SUPPLY||m.goal().purpose()==Purpose.CULTIVATE||m.goal().purpose()==Purpose.REFOREST||m.goal().purpose()==Purpose.HUSBANDRY||m.goal().purpose()==Purpose.INFRASTRUCTURE||m.goal().purpose()==Purpose.INSPECT||m.goal().purpose()==Purpose.DELIVER||m.goal().purpose()==Purpose.REBALANCE||m.goal().purpose()==Purpose.PLAYER_AID)&&!currentObjective(w,m.goal())){
     closeMission(w,SettlementCommitments.State.PAUSED,"L1 portfolio no longer has this deficit or condition");m=null;
      if(emergency.isEmpty()){w.nextDecision=now+1;return;}
   }
   if(m!=null&&!pendingHeat(w,m)&&(now-m.issued()>2400||m.steps()>=24||m.failures()>=5)){
      closeMission(w,SettlementCommitments.State.PAUSED,"bounded local planning exhausted; L2 may reassign",SettlementWorkPool.PausePolicy.RECOVER_LOCAL);m=null;
      if(emergency.isEmpty()){w.nextDecision=now+1;return;}
    }
   if(m!=null&&!pendingHeat(w,m)&&m.goal().purpose()==Purpose.FACILITY&&facilityInput(m.goal())!=null
       &&count(CraftBackend.plainStock(w.actor.inventory().stage()),facilityInput(m.goal()))==0&&readyFacilityCarrier(w,m.goal(),facilityInput(m.goal()))){
     report(w,"FACILITY_CARRIER_HANDOFF","mission_ref="+m.id()+" role="+m.goal().subject()+" reason=actual_product_on_peer credit=0");
     closeMission(w,SettlementCommitments.State.PAUSED,"prepared product observed on another eligible member");m=null;
     if(emergency.isEmpty()){w.nextDecision=now+1;return;}
   }
   if(m!=null&&!pendingHeat(w,m)&&(m.goal().purpose()==Purpose.DELIVER&&!surplusFor(w,m.goal().subject())
       ||m.goal().key().equals("SUPPLY:terrain")&&terrainDeficit(w)<=0)){
     report(w,"DEPENDENCY_OBSOLETE","mission_ref="+m.id()+" goal="+m.goal().key()+" lease=none condition=member_no_longer_needs_this_work credit=0");
     closeMission(w,SettlementCommitments.State.PAUSED,"member-specific condition no longer needs this work; no effect credit");m=null;
     if(emergency.isEmpty()){w.nextDecision=now+1;return;}
   }
   if(m!=null&&!pendingHeat(w,m)&&equipmentSatisfied(w,m.goal())){
     report(w,"DEPENDENCY_OBSOLETE","mission_ref="+m.id()+" goal="+m.goal().key()+" lease=none condition=equipment_present credit=0");
     closeMission(w,SettlementCommitments.State.PAUSED,"equipment condition independently satisfied; no production attribution");m=null;
   }
   if(m!=null&&m.goal().purpose()==Purpose.SURVEY&&w.group.profile!=DelegationProfile.EXPLORATION&&w.task==null&&emergency.isEmpty()){
     var replacement=rankMission(w,out,descriptions,m.goal(),true);
     if(replacement!=null){
       report(w,"L2_SURVEY_YIELD","mission_ref="+m.id()+" reason=concrete_admitted_alternative replacement="+replacement.goal().key());
       closeMission(w,SettlementCommitments.State.PAUSED,"survey safe boundary; concrete work available");m=null;substitution=replacement;
     }
   }
   if(m!=null&&emergency.isEmpty()&&!pendingHeat(w,m)&&!m.goal().key().equals("INFRASTRUCTURE:escape")
      &&w.group.goals.stream().anyMatch(g->g.key().equals("INFRASTRUCTURE:escape")&&w.group.commitments.available(g))
      &&out.stream().anyMatch(c->escapeTrip(c)&&!w.cooldown.containsKey(c.offer().identity()))){
     closeMission(w,SettlementCommitments.State.PAUSED,"reported underground escape; reassign at task boundary");m=null;
   }
   var heatOwner=m;
   out.removeIf(c->collectHeat(c)&&(!heatCandidateLive(w,c,heatOwner)||!intentAllows(w,heatOwner.goal(),c)));
   var retrieval=WorkDirector.choose(out.stream().filter(SettlementSession::collectHeat).map(Candidate::offer).toList(),w.cooldown.keySet());
   if(m!=null&&pendingHeat(w,m)&&emergency.isEmpty()&&retrieval.isEmpty()){
     w.idleReason=IdleWorkAdvisor.Reason.HEAT_PENDING;return;
   }
   List<Candidate> assigned=null;
   if(emergency.isEmpty()&&retrieval.isEmpty()&&m==null){
     var choice=substitution!=null?substitution:rankMission(w,out,descriptions,null,false);
     assigned=assignMission(w,choice,descriptions);m=w.group.commitments.current(a.getUUID()).orElse(null);
     if(substitution!=null)report(w,"L2_REPLACEMENT_RESULT","goal="+substitution.goal().key()+" mission_ref="+(m==null?"none":m.id())+" first_candidates="+assigned.size()+" status="+(m==null||assigned.isEmpty()?"RECHECK_DENIED":"ADMITTED")+" credit=0");
   }
   var mission=m;var admittedFirst=assigned;
   if(mission!=null)initializeIntent(w,mission);
   var inScope=out.stream().filter(c->!w.group.cx0&&(safety(descriptions.get(c))||urgentFood(w,c))||mission!=null&&(!w.group.cx0||!safety(descriptions.get(c))&&!urgentFood(w,c))&&allowed(w,mission.goal(),c,descriptions.get(c))
       &&(admittedFirst!=null?admittedFirst.contains(c):mission.steps()>0||assignmentCandidate(w,mission.goal(),c,descriptions.get(c))&&initial(w,mission.goal(),c,descriptions.get(c)))).toList();
   var scoped=inScope.stream().filter(c->candidateLive(w,c)).toList();
   var advised=mission==null?List.<Candidate>of():scoped.stream().filter(c->scoped(w,mission.goal(),c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
   if(mission!=null&&mission.goal().purpose()==Purpose.PLAYER_AID&&scoped.stream().anyMatch(c->isAid(c)&&!w.cooldown.containsKey(c.offer().identity())))
     advised=scoped.stream().filter(SettlementSession::isAid).toList();
   // A validated direct dependency receives precedence within this mission; safety remains first.
   var productive=scoped.stream().filter(c->c.offer().kind()!=WorkDirector.Kind.SCOUT&&!w.cooldown.containsKey(c.offer().identity())).toList();
   var advisedProductive=advised.stream().filter(productive::contains).toList();
   var actionable=advisedProductive.isEmpty()?productive:advisedProductive;
   if(mission!=null&&mission.goal().key().equals("SUPPLY:tools")){
     var deposits=productive.stream().filter(c->c.offer().kind()==WorkDirector.Kind.HAUL&&!describe(w,c).taking()&&shareablePick(c.item())&&scoped(w,mission.goal(),c)).toList();
     if(!deposits.isEmpty())actionable=deposits;
   }
   if(mission!=null&&mission.goal().key().equals("EQUIP:basic_pick")){
     var receipts=productive.stream().filter(c->c.offer().kind()==WorkDirector.Kind.HAUL&&describe(w,c).taking()&&shareablePick(c.item())&&scoped(w,mission.goal(),c)).toList();
     if(!receipts.isEmpty())actionable=receipts;
   }
   if(mission!=null&&deliveryGoal(mission.goal())){
     var legs=scoped.stream().filter(c->districtTrip(c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
     if(!legs.isEmpty())actionable=legs;
   }
   if(mission!=null&&mission.goal().purpose()==Purpose.DELIVER){
     var requested=productive.stream().filter(c->c.offer().kind()==WorkDirector.Kind.HAUL&&!describe(w,c).taking()&&hasDepositDemand(w,c,mission.goal().subject())).toList();
     if(!requested.isEmpty())actionable=requested;
   }
   if(mission!=null&&mission.goal().purpose()==Purpose.FACILITY){
     var placements=productive.stream().filter(c->c.offer().kind()==WorkDirector.Kind.FACILITY).toList();
     var legs=scoped.stream().filter(c->districtTrip(c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
     if(!placements.isEmpty())actionable=placements;
     else if(actionable.isEmpty()&&!legs.isEmpty())actionable=legs;
   }
   if(mission!=null&&mission.goal().key().equals("SUPPLY:minerals")){
     var face=productive.stream().filter(this::mineTask).toList();
     if(!face.isEmpty())actionable=face;
   }
   if(mission!=null&&mission.goal().purpose()==Purpose.INFRASTRUCTURE){
     var project=engineeringProject(w,mission.goal());
     var placements=productive.stream().filter(c->(c.offer().kind()==WorkDirector.Kind.ROAD||projectLight(w,c))&&project!=null&&c.offer().target().startsWith("engineering:"+project.id()+":")).toList();
     var legs=scoped.stream().filter(c->districtTrip(c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
     if(!placements.isEmpty())actionable=placements;
     else if(!legs.isEmpty())actionable=legs;
   }
   if(mission!=null&&mission.goal().purpose()==Purpose.CULTIVATE){
     var plotActions=productive.stream().filter(c->Set.of(WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST,WorkDirector.Kind.TILL).contains(c.offer().kind())).toList();
     if(plotActions.isEmpty()){
       var irrigationActions=productive.stream().filter(SettlementSession::irrigation).toList();
       var legs=scoped.stream().filter(c->districtTrip(c)&&!w.cooldown.containsKey(c.offer().identity())).toList();
       if(!irrigationActions.isEmpty())actionable=irrigationActions;
       else if(!legs.isEmpty())actionable=legs;
     }else{
       var renew=plotActions.stream().filter(c->c.offer().kind()!=WorkDirector.Kind.TILL).toList();
       actionable=renew.isEmpty()?plotActions:renew;
     }
   }
   if(mission!=null&&w.localPlan!=null&&w.localPlan.live(mission.id(),now)){
     // Preserve prior explicit target/placement, delivery and renewal priorities.
     // Within the existing admissible set, prefer the revalidated selected step.
     var continuation=actionable.stream().filter(c->w.localPlan.continues(w.planOffers.getOrDefault(c.offer().identity(),Map.of()).get(mission.goal().key()))).toList();
     if(!continuation.isEmpty())actionable=continuation;
   }
   if(mission!=null&&actionable.isEmpty()&&mission.id().equals(w.attentionMission)&&w.attentionLead!=null){
     var continuation=scoped.stream().filter(c->w.attentionLead.equals(leadIdentity(c))&&!w.cooldown.containsKey(c.offer().identity())).toList();
     if(!continuation.isEmpty())actionable=continuation;
   }
   if(mission!=null&&w.group.profile==DelegationProfile.FULL&&!w.group.cx0){
     // Only prefer verified receipt candidates within the already selected work face.
     // Existing native recipe/plan, safety and facility priorities stay authoritative.
     var receipts=actionable.stream().filter(c->w.receiptOffers.containsKey(c.offer().identity())).toList();
     if(!receipts.isEmpty()&&actionable.stream().noneMatch(c->scoped(w,mission.goal(),c)&&!w.receiptOffers.containsKey(c.offer().identity())))actionable=receipts;
   }
   var decision=emergency.isPresent()?emergency:retrieval.isPresent()?retrieval:economicChoice(w,actionable.isEmpty()?scoped:actionable);
   if(decision.isEmpty()){
     if(mission==null){w.blockedSince=-1;diagnoseIdle(w,out,descriptions);return;}
     if(w.blockedSince<0)w.blockedSince=now;
     boolean support=w.group.commitments.supporting(mission.id(),now);
     boolean material=w.group.materialDemands.waiting(mission.id(),now,n->materialDemandLive(w.group,n))
       ||w.group.materialDemands.receipt(mission.id(),w.actor.getUUID(),now,n->materialDemandLive(w.group,n)).isPresent()
       ||w.facilityIntent!=null&&w.group.stock.dependency(w.facilityIntent.task(),now).isPresent();
     boolean recipe=pendingRecipe(w,mission,now);
     boolean heat=pendingHeat(w,mission);
     boolean reviewDue=now-w.missionBlockedAt>=10;
     boolean reviewAllowed=reviewDue&&w.blocked>=1&&!heat&&workPoolReview(w,mission,now)&&(!(material||support)||now-w.blockedSince>=200)&&(!recipe||now-w.blockedSince>=40);
     var replacement=reviewAllowed?rankMission(w,out,descriptions,mission.goal(),false):null;
     boolean alternate=replacement!=null;
     if(w.intent!=null)w.intent.blocked(heat?"HEAT_PENDING":material?"MATERIAL_PENDING":recipe?"RECIPE_PENDING":"NO_ADMISSIBLE_CANDIDATE",now);
     if(now-w.missionBlockedAt>=10){
       w.missionBlockedAt=now;
       if(!heat){
         w.blocked=Math.min(1000,w.blocked+1);
         boolean requestPending=w.group.commitments.pending(now).stream().anyMatch(r->r.parent().equals(mission.id()));
         if(w.blocked==2||w.blocked>2&&!material&&!support&&!recipe&&!requestPending&&now-w.lastSupportAt>=100){
           if(w.blocked==2&&w.leadContinuity.distinct(mission.id())>0)report(w,"DIRECTED_LEAD_WAIT","mission_ref="+mission.id()+" distinct="+w.leadContinuity.distinct(mission.id())+" reason=no_admissible_continuation credit=0");
           if(reviewPreparedStorageSite(w,mission)){
             // Site-dependent offers and replacement ranking were computed against
             // the old plan. Discard this decision batch, keep the mission.
             w.blockedSince=-1;w.blocked=0;w.nextDecision=now+1;return;
           }
           requestSupport(w,mission);
         }
       }
       boolean linkedSupport=support||w.group.commitments.supporting(mission.id(),now);
       var action=IdleWorkAdvisor.reconcile(w.blocked,now-w.blockedSince,material||linkedSupport,recipe,heat,alternate);
       if(action==IdleWorkAdvisor.Action.RELEASE){
         if(w.group.commitments.pending(now).stream().anyMatch(r->r.parent().equals(mission.id())))report(w,"L1_REVIEW_REQUIRED","parent="+mission.id()+" reason=unresolved assistance; changing to observed alternative at task boundary");
         report(w,"L3_INTENT_BLOCKED","intent="+w.intent.id()+" mission_ref="+mission.id()+" reason="+w.intent.reason()+" alternate="+alternate);
         report(w,"L2_RECONCILE","goal="+mission.goal().key()+" action=release_blocked_member alternate_ready="+alternate+" replacement="+replacement.goal().key()+" first_candidates="+replacement.ready().size()+" blocked_ticks="+(now-w.blockedSince));
         closeMission(w,SettlementCommitments.State.PAUSED,"L3 blocked; L2 releases member for existing goals");
         w.blockedSince=-1;w.nextDecision=now;commitBest(w,out,replacement);return;
       }
     }
     w.idleReason=heat?IdleWorkAdvisor.Reason.HEAT_PENDING:material?IdleWorkAdvisor.Reason.MATERIAL_PENDING:recipe?IdleWorkAdvisor.Reason.RECIPE_PENDING:
       support||w.group.commitments.pending(now).stream().anyMatch(r->r.parent().equals(mission.id()))?IdleWorkAdvisor.Reason.SUPPORT_PENDING:
       out.isEmpty()?IdleWorkAdvisor.Reason.NO_LOCAL_OFFER:inScope.isEmpty()?IdleWorkAdvisor.Reason.SCOPE_MISMATCH:IdleWorkAdvisor.Reason.CANDIDATE_COOLDOWN;
     if(now-w.lastBlocked>=60){
        w.lastBlocked=now;report(w,"BLOCKED","reason="+w.idleReason+" goal="+mission.goal().key()+" candidates="+out.size()+" scoped="+inScope.size()+" ready="+scoped.size()+" alternate="+alternate+" alternative_reviewed="+reviewAllowed);
        boolean technologyMineMission=technology(w)&&(mission.goal().key().equals("FACILITY:furnace")||mission.goal().key().equals("EQUIP:iron_pickaxe")||mission.goal().key().equals("EQUIP:pick"));
        if(Boolean.getBoolean("skylyn.research.snapshot")&&(mission.goal().key().equals("SUPPLY:minerals")||technologyMineMission)&&(w.idleReason==IdleWorkAdvisor.Reason.SCOPE_MISMATCH||w.idleReason==IdleWorkAdvisor.Reason.NO_LOCAL_OFFER))
          report(w,"MINE_OFFER_GATE","goal="+(technologyMineMission?"TECHNOLOGY_FURNACE":mission.goal().key())+" gate="+(w.mineOfferGate==null?"not_evaluated":w.mineOfferGate)+w.mineOfferDenialDetail);
        if(Boolean.getBoolean("skylyn.research.snapshot")&&mission.goal().purpose()==Purpose.SURVEY&&(w.idleReason==IdleWorkAdvisor.Reason.SCOPE_MISMATCH||w.idleReason==IdleWorkAdvisor.Reason.NO_LOCAL_OFFER))
          report(w,"SURVEY_OFFER_GATE","goal=SURVEY:frontier gate="+(w.surveyOfferGate==null?"not_evaluated":w.surveyOfferGate));
      }
     return;
   }
   var o=decision.get().offer();var c=out.stream().filter(x->x.offer().equals(o)).findFirst().orElseThrow();
   var receiptOffer=w.receiptOffers.get(c.offer().identity());
   if(receiptOffer!=null&&(mission==null||!receiptOffer.original().mission().equals(mission.id())))w.receiptOffers.remove(c.offer().identity());
   w.withdrawAllowance=0;w.withdrawTarget=0;
   AidDependency dep=mission!=null&&mission.goal().purpose()==Purpose.PLAYER_AID&&aidScoped(w,mission.goal(),c)?w.aidDependencies.get(c.offer().identity()):null;
   if(mission!=null&&scoped(w,mission.goal(),c)){
    int advisedQty=w.scopes.get(c.offer().identity()).get(mission.goal().key());
    if(c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")){
       w.withdrawAllowance=advisedQty;
       w.withdrawTarget=count(CraftBackend.plainStock(a.inventory().stage()),c.item())+advisedQty;
     }
    if(c.offer().kind()==WorkDirector.Kind.PRODUCE||c.offer().kind()==WorkDirector.Kind.HAUL&&w.withdrawAllowance>0||(dep!=null||mission.goal().key().equals("SUPPLY:terrain"))&&c.offer().kind()==WorkDirector.Kind.PICKUP)
      c=new Candidate(c.offer(),c.pos(),c.item(),c.offer().kind()==WorkDirector.Kind.PRODUCE?advisedQty:Math.min(advisedQty,c.quantity()),c.enemy(),c.drop(),c.claim());
    report(w,"L0_DEPENDENCY","goal="+mission.goal().key()+" next="+c.offer().kind()+" item="+c.item()+" planned="+advisedQty);
   }
   String role=dep==null?constructionRole(w,c):null;
   // None of these reservations is an executable task yet. Any rejected
   // gate or exception before publication must undo all provisional claims.
   try(var admission=new TaskAdmission()){
     admission.onRollback(()->{w.withdrawAllowance=0;w.withdrawTarget=0;});
     if(role!=null){
       if(!w.group.board.reserve(role,a.getUUID(),now,now+300)){admissionConflict(w,o,"FACILITY_RESERVATION");return;}
       admission.onRollback(()->w.group.board.release(role,a.getUUID()));
     }
     if(o.kind()==WorkDirector.Kind.FACILITY&&role!=null){
       if(!w.group.facilityPlan.site(role).filter(c.pos()::equals).isPresent()){admissionConflict(w,o,"FACILITY_SITE_CHANGED");return;}
     }
     var task=ledger.start(a.getUUID(),o,c.claim(),now).orElse(null);
     if(task==null){admissionConflict(w,o,"EXCLUSIVE_CLAIM");return;}
     admission.onRollback(()->ledger.finish(task));
     boolean tree=o.kind()==WorkDirector.Kind.ACQUIRE&&c.pos()!=null&&known(w,c.pos())&&w.level.getBlockState(c.pos()).is(BlockTags.LOGS);
     boolean survey=ordinarySurvey(c);
     if(survey&&!surveyCandidate(w,c.pos(),now)){
       w.idleReason=IdleWorkAdvisor.Reason.ADMISSION_CONFLICT;return;
     }
     if(tree||survey){
       var footprint=tree?treeFootprint(w,c.pos()):Set.of(resourceCell(c.pos()));
       var targetClaims=targets(w);
       if(!targetClaims.claim(a.getUUID(),task.id(),tree?LocalTargetClaims.Kind.TREE:LocalTargetClaims.Kind.SURVEY,footprint,now)){
         w.cooldown.put(o.identity(),now+40);
         report(w,"L3_TARGET_CONFLICT","kind="+o.kind()+" target="+c.pos().toShortString());w.idleReason=IdleWorkAdvisor.Reason.ADMISSION_CONFLICT;return;
       }
       admission.onRollback(()->targetClaims.release(a.getUUID(),task.id()));
       report(w,"L3_TARGET_CLAIM","kind="+o.kind()+" task="+task.id()+" target="+c.pos().toShortString()+" footprint="+footprint.size()+" joint=false");
     }
     if(isAid(c)&&!startAid(w,c,mission,now,admission)){w.cooldown.put(c.offer().identity(),now+30);return;}
     if(isRelay(c)&&!startRelay(w,c,mission,now,admission)){w.cooldown.put(c.offer().identity(),now+30);return;}
     if(c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")){
       String warehouseRole=c.offer().target().split(":",3)[1];var wh=w.warehouses.get(warehouseRole);
       int need=withdrawalNeed(w,c);
       UUID dependencyMission=mission!=null&&mission.id().equals(dependencyMission(w))&&allowed(w,mission.goal(),c,describe(w,c))?mission.id():null;
       int available=wh==null?0:dependencyMission==null?w.group.stock.available(wh.store(),c.item(),now,STOCK_AGE):w.group.stock.availableFor(wh.store(),c.item(),a.getUUID(),dependencyMission,now,STOCK_AGE);
       int qty=Math.min(Math.min(c.quantity(),need),available);
       var receipt=w.receiptOffers.get(c.offer().identity());
       if(receipt!=null)qty=wh!=null&&mission!=null&&receipt.original().mission().equals(mission.id())&&receipt.original().store().equals(wh.store())&&receipt.original().category().equals(wh.category())&&receipt.original().item().equals(c.item())?
         materialReceiptLimit(w,receipt,CraftBackend.plainStock(a.inventory().stage()),qty,now):0;
       if(dep!=null)qty=Math.min(qty,aidSourceLimit(w,c,now));
       var reserved=qty>0?(dependencyMission==null?w.group.stock.reserve(wh.store(),c.item(),a.getUUID(),mission==null?null:mission.id(),qty,now,now+600,STOCK_AGE):
         w.group.stock.reserveFor(wh.store(),c.item(),a.getUUID(),dependencyMission,qty,now,now+600,STOCK_AGE)).orElse(null):null;
       if(reserved==null){admissionConflict(w,o,"STOCK_RESERVATION");return;}
       provisionalStock(w,admission,reserved);
       report(w,"STOCK_RESERVED","store="+wh.store()+" item="+c.item()+" qty="+qty+" claim="+reserved.id());
     }
     // Stage decision metadata before publishing a task. No native action
     // is started by this scope; subsequent failures use the normal finish path.
     var craft=mission==null?null:w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).get(mission.goal().key());
     UUID craftMission=craft==null?null:mission.id();boolean craftEmergency=false;
     if(craft==null&&urgentFood(w,c)&&c.offer().target().startsWith("rule:")){
       craft=w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).get("SUPPLY:food");
       craftEmergency=craft!=null;
     }
     UUID taskMission=mission!=null&&!craftEmergency&&!safety(describe(w,c))&&allowed(w,mission.goal(),c,describe(w,c))?mission.id():null;
     if(collectHeat(c)&&mission!=null&&w.group.heat!=null&&Objects.equals(w.group.heat.work().mission(),mission.id()))taskMission=mission.id();
     LocalProductionPlan plan=w.localPlan;RecipeNeedAdvisor.Step planStep=null;Map<String,Integer> planBefore=Map.of();
     if(mission!=null&&mission.id().equals(taskMission)&&dep==null){
       var proposal=w.planOffers.getOrDefault(c.offer().identity(),Map.of()).get(mission.goal().key());
       if(proposal!=null){
         if(plan==null||!plan.live(mission.id(),now)||!plan.continues(proposal)){
           plan=new LocalProductionPlan(mission.id(),proposal,now);
           report(w,"L3_PLAN_SELECTED","mission="+mission.id()+" root="+proposal.root().item()+" status="+proposal.status()+" steps="+proposal.steps().size());
         }
         planStep=proposal.first().orElse(null);planBefore=Map.copyOf(CraftBackend.plainStock(a.inventory().stage()));
       }
     }
     var experience=experienceKey(w,c);
     int beforeItem=c.item()==null?0:count(CraftBackend.plainStock(a.inventory().stage()),c.item());
     w.activeCraft=craft;w.activeCraftMission=craftMission;w.activeCraftEmergency=craftEmergency;w.taskMission=taskMission;
     w.localPlan=plan;w.activePlanStep=planStep;w.planBefore=planBefore;
     w.activeAidDependency=dep;w.buildRole=role;w.selected=c;w.experienceKey=experience;w.beforeItem=beforeItem;
     w.directedOrigin=null;w.verifiedApproach=false;w.verifiedMineAdvance=false;w.phase="START";w.recipeGraceAt=-1;w.blocked=0;w.blockedSince=-1;w.idleReason=IdleWorkAdvisor.Reason.DECISION_QUEUE;w.transferred=0;
     w.task=task;admission.commit();
   }
   w.sharedDiscoveryObserver=null;w.sharedDiscoveryAt=0;
   if(c.offer().kind()==WorkDirector.Kind.ACQUIRE&&c.pos()!=null&&!mineTask(c)){
     var source=currentResource(w,c.pos(),now);
     if(source!=null&&!a.getUUID().equals(source.observer())&&Objects.equals(c.item(),source.output())){
       w.sharedDiscoveryObserver=source.observer();w.sharedDiscoveryAt=source.at();
       report(w,"SHARED_RESOURCE_ADMITTED","observer="+source.observer()+" observed_at="+source.at()+" item="+c.item()+" site="+c.pos().toShortString());
     }
   }
   if(mission!=null&&directedTrip(c)){
     String lead=leadIdentity(c);
     if(!mission.id().equals(w.attentionMission)||!Objects.equals(lead,w.attentionLead))
       report(w,"MISSION_ATTENTION","mission_ref="+mission.id()+" lead="+lead+" reason=current_admissible_target");
     w.attentionMission=mission.id();w.attentionLead=lead;
   }
   if(w.taskMission!=null){
     if(w.intent==null||!w.intent.mission().equals(w.taskMission)||!w.intent.begin(w.task.id(),c.offer().kind(),intentTarget(w,c),intentRelation(w,c))){
       finish(w,false,"INTENT_BINDING_DENIED");return;
     }
     report(w,"L3_INTENT_EXECUTION","intent="+w.intent.id()+" mission_ref="+w.taskMission+" lease="+w.task.id()+" kind="+c.offer().kind());
   }
   researchBegin(w);
   if(dep!=null)report(w,"AID_DEPENDENCY","request="+dep.request()+" mode="+dep.step().mode()+" item="+dep.step().item()+" qty="+c.quantity()+" recipe="+dep.step().reference());
   if(mission!=null&&mission.id().equals(w.interruptedMission)&&!safety(describe(w,c))&&!urgentFood(w,c)){
     report(w,"MISSION_REPLANNED","id="+mission.id()+" new_task="+w.task.id()+" old_action_not_replayed=true");w.interruptedMission=null;
   }
   report(w,"DECISION","kind="+o.kind()+" target="+o.target()+" score="+decision.get().score()+" site="+(c.pos()==null?"none":c.pos().asLong()));
   if(Boolean.getBoolean("skylyn.research.snapshot")&&c.pos()!=null&&Set.of(WorkDirector.Kind.ACQUIRE,WorkDirector.Kind.ACQUIRE_FOOD).contains(o.kind())){
     var source=currentResource(w,c.pos(),now);
     if(source!=null&&Objects.equals(source.output(),c.item()))
       report(w,"RESOURCE_SOURCE_ADOPTED","site="+c.pos().asLong()+" item="+source.output()+" observer="+source.observer()+" observed_tick="+source.at()+" production_credit=0");
   }
   advance(w);
 }
 private static boolean materialDemandLive(Group g,MaterialDemandBoard.Need need){
   return g.commitments.current(need.requester()).filter(m->m.id().equals(need.mission())&&g.profile.permits(m.goal())&&g.goals.stream().anyMatch(goal->goal.key().equals(m.goal().key()))).isPresent()
     &&g.warehouses.values().stream().anyMatch(wh->wh.store().equals(need.store()))
     &&g.goals.stream().anyMatch(x->x.key().equals("DELIVER:"+need.category())&&g.profile.permits(x));
 }
 private UUID dependencyMission(Worker w){
   var i=w.facilityIntent;
   if(i==null||!live(w)||!w.group.facilityTasks.owns(i.task(),w.actor.getUUID(),i.mission(),i.site()))return null;
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return m!=null&&m.id().equals(i.mission())&&currentObjective(w,m.goal())?m.id():null;
 }
 private Optional<WarehouseLedger.Dependency> stableDonorNeed(Worker w,String item,String category,UUID store){
   var g=w.group;long now=w.level.getGameTime();
   if(!live(w)||g.goals.stream().noneMatch(x->x.key().equals("DELIVER:"+category)&&g.profile.permits(x)))return Optional.empty();
   return g.stock.donorNeed(w.actor.getUUID(),store,item,now,d->stableDependencyLive(w,d));
 }
 private boolean stableDependencyLive(Worker donor,WarehouseLedger.Dependency d){
   var g=donor.group;
   var task=g.facilityTasks.current("table").orElse(null);
   if(!live(donor)||task==null||!task.id().equals(d.task())||
      g.goals.stream().noneMatch(goal->tableGoal(goal)&&g.profile.permits(goal)))return false;
   if(d.actor()==null)return d.mission()==null&&Set.of(FacilityCommitment.State.WAITING,FacilityCommitment.State.PAUSED).contains(task.state());
   var receiver=workers.get(d.actor());
   return receiver!=null&&receiver.group==g&&Objects.equals(dependencyMission(receiver),d.mission());
 }
 private int visibleStock(Worker w,UUID store,String item,long now){
   var mission=dependencyMission(w);
   if(mission!=null)return w.group.stock.availableFor(store,item,w.actor.getUUID(),mission,now,STOCK_AGE);
   int free=w.group.stock.available(store,item,now,STOCK_AGE);
   return free+prospectiveHold(w,store,item,now);
 }
 private int prospectiveHold(Worker w,UUID store,String item,long now){
   if(w.group.commitments.current(w.actor.getUUID()).isPresent()||w.tableHeld>0)return 0;
   var goal=w.group.goals.stream().filter(SettlementSession::tableGoal).findFirst().orElse(null);
   if(goal==null||!eligibleGoal(w,goal))return 0;
   var t=w.group.facilityTasks.current("table").orElse(null);
   return t==null?0:w.group.stock.prospective(t.id(),store,item,now,STOCK_AGE);
 }
 /** A deposited ordinary demand may suggest an existing local withdrawal,
  * but never reserve stock or create a new mission. Native recipe advice wins. */
 private int materialReceiptLimit(Worker w,MaterialDemandBoard.Receipt expected,Map<String,Integer> stock,int available,long now){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(m==null||!live(w)||!currentObjective(w,m.goal())||w.intent==null||!w.intent.mission().equals(m.id()))return 0;
   var receipt=w.group.materialDemands.receipt(m.id(),w.actor.getUUID(),now,n->materialDemandLive(w.group,n)).orElse(null);
   if(receipt==null||!receipt.sameRequest(expected))return 0;
   String item=receipt.original().item();
   int target=w.intent.conditions().stream().filter(c->c.key().equals("recipe_input:"+item)).mapToInt(MissionIntent.Condition::required).findFirst().orElse(0);
   return receipt.quantity(count(stock,item),target,available);
 }
 private void materialReceiptOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(m==null||pendingHeat(w,m))return;
   long now=w.level.getGameTime();
   var receipt=w.group.materialDemands.receipt(m.id(),w.actor.getUUID(),now,n->materialDemandLive(w.group,n)).orElse(null);
   if(receipt==null)return;
   var need=receipt.original();
   for(var c:out){
     if(c.offer().kind()!=WorkDirector.Kind.HAUL||!c.offer().target().startsWith("take:")||!need.item().equals(c.item())||
        scoped(w,m.goal(),c)||protectedWithdrawal(w,c)||urgentFood(w,c)||!candidateLive(w,c))continue;
     var wh=w.warehouses.get(c.offer().target().split(":",3)[1]);
     if(wh==null||!need.store().equals(wh.store())||!need.category().equals(wh.category()))continue;
     int qty=materialReceiptLimit(w,receipt,stock,Math.min(c.quantity(),w.group.stock.available(wh.store(),c.item(),now,STOCK_AGE)),now);
     if(qty<=0)continue;
     w.scopes.computeIfAbsent(c.offer().identity(),k->new HashMap<>()).put(m.goal().key(),qty);
     w.receiptOffers.put(c.offer().identity(),receipt);
   }
 }
 private Optional<MaterialDemandBoard.Need> materialDemand(Worker w,String key,String category,UUID store){
   return w.group.materialDemands.match(w.actor.getUUID(),store,key,category,w.level.getGameTime(),n->materialDemandLive(w.group,n));
 }
 private boolean hasDepositDemand(Worker w,Candidate c,String category){
   if(c.item()==null||c.pos()==null||c.offer().kind()!=WorkDirector.Kind.HAUL||c.offer().target().startsWith("take:"))return false;
   var storage=w.warehouses.values().stream().filter(wh->wh.pos().equals(c.pos())&&wh.category().equals(category)).findFirst().orElse(null);
   return storage!=null&&(stableDonorNeed(w,c.item(),category,storage.store()).isPresent()||materialDemand(w,c.item(),category,storage.store()).isPresent());
 }
 private void requestMaterial(Worker w,SettlementCommitments.Mission m,Map<String,Integer> missing,Map<String,Integer> stock){
   var g=w.group;long now=w.level.getGameTime();
   if(!live(w)||!g.profile.permits(m.goal())||!currentObjective(w,m.goal())||!Set.of(Purpose.EQUIP,Purpose.CULTIVATE,Purpose.FACILITY,Purpose.SUPPLY,Purpose.INFRASTRUCTURE).contains(m.goal().purpose()))return;
   var intent=w.facilityIntent;
   boolean stable=tableGoal(m.goal())&&intent!=null&&intent.mission().equals(m.id());
   if(stable&&g.stock.dependency(intent.task(),now).isPresent())return;
   if(!stable&&(g.materialDemands.waiting(m.id(),now,n->materialDemandLive(g,n))||!g.materialDemands.canRequest(m.id())))return;
   for(var e:missing.entrySet().stream().sorted(Map.Entry.comparingByKey()).limit(16).toList()){
     String key=e.getKey();var id=net.minecraft.resources.ResourceLocation.tryParse(key);
     if(id==null||!BuiltInRegistries.ITEM.containsKey(id))continue;
     var stack=new ItemStack(BuiltInRegistries.ITEM.get(id));String cat=category(w,stack);
     if(cat==null||!g.goals.stream().anyMatch(x->x.key().equals("DELIVER:"+cat)&&g.profile.permits(x)))continue;
     int deficit=Math.max(0,Math.min(16,e.getValue())-count(stock,key));if(deficit==0)continue;
     // A fresh accessible shared withdrawal is preferable; peer stock is never an executable source.
     if(w.warehouses.values().stream().anyMatch(wh->wh.category().equals(cat)&&g.stock.available(wh.store(),key,now,STOCK_AGE)>0))continue;
     if(w.warehouses.values().stream().noneMatch(wh->wh.category().equals(cat)))continue;
     for(var destination:w.warehouses.values().stream().filter(wh->wh.category().equals(cat)).sorted(Comparator.comparing(Warehouse::store)).toList()){
       int surplus=0;
       for(var evidence:organizationAssets(w,false)){
         var peer=evidence.assets();if(peer.actor().equals(w.actor.getUUID())||peer.holdings().getOrDefault(key,0)==0)continue;
         var x=workers.get(peer.actor());
         if(x==null||!live(x)||!x.interactionGeneration.equals(peer.generation()))continue;
         var donorStore=x.warehouses.values().stream().filter(wh->wh.store().equals(destination.store())).findFirst().orElse(null);
         int transferable=evidence.transferable().getOrDefault(key,0);
         if(donorStore==null||!warehouseLive(x,donorStore)||!WarehouseCapacityAdvisor.mayApproachForDeposit(
             capacityStore(x,donorStore,now),cat,key,transferable,stack.getMaxStackSize()))continue;
         surplus+=Math.min(deficit,transferable);
         if(surplus>=deficit)break;
       }
       int qty=Math.min(deficit,surplus);
       var destinationCapacity=capacityStore(w,destination,now);
       if(destinationCapacity.fresh())qty=Math.min(qty,destinationCapacity.capacity().room(key,stack.getMaxStackSize()));
       if(qty<=0)continue;
       if(stable){
         var need=g.stock.request(intent.task(),destination.store(),key,qty,now,now+600).orElse(null);
         if(need!=null&&g.stock.attach(intent.task(),w.actor.getUUID(),m.id(),now)){
           report(w,"ORG_DEPENDENCY_REQUEST","dependency="+need.id()+" org_task="+intent.task()+" item="+key+" qty="+qty+" store="+destination.store()+" mission_ref="+m.id());
           g.planDirty=true;return;
         }
         continue;
       }
       var need=new MaterialDemandBoard.Need(m.id(),w.actor.getUUID(),destination.store(),key,cat,qty,now,now+200);
       int receiptGrace=g.profile==DelegationProfile.FULL&&!g.cx0?400:0;
       if(g.materialDemands.request(need,receiptGrace)){
         report(w,"MATERIAL_DEMAND","parent="+m.id()+" item="+key+" category="+cat+" quantity="+qty+" store="+destination.store()+" expires="+(now+200)+" receipt_grace="+receiptGrace);
         g.planDirty=true;return;
       }
     }
   }
 }
 private void requestSupport(Worker w,SettlementCommitments.Mission m){
   String needed=null;
   var g=m.goal();w.lastSupportAt=w.level.getGameTime();
   var advice=g.purpose()==Purpose.PLAYER_AID?w.aidAdvice:w.advice;
   if(w.furnace==null&&advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.missing().contains("station:furnace")))needed="FACILITY:furnace";
   if(w.station==null&&advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.missing().contains("station:table")))needed="FACILITY:table";
   if(w.localPlan!=null&&w.localPlan.live(m.id(),w.level.getGameTime())){
     var next=w.localPlan.suffix().first().orElse(null);
     if(next!=null&&next.table()&&w.station==null)needed="FACILITY:table";
     if(next!=null&&next.mode()==RecipeNeedAdvisor.Mode.SMELT&&w.furnace==null)needed="FACILITY:furnace";
   }
   if(needed==null)needed=w.group.bottlenecks.values().stream().filter(b->b.blocked().contains(g.key())).sorted(Comparator.comparing(BottleneckAdvisor.Bottleneck::prerequisite)).map(BottleneckAdvisor.Bottleneck::prerequisite).findFirst().orElse(null);
   if(g.purpose()==Purpose.SUPPLY&&g.subject().equals("minerals")&&!supports(w,Blocks.STONE.defaultBlockState()))needed="EQUIP:basic_pick";
   if(g.purpose()==Purpose.FACILITY&&facilityInput(g)!=null&&count(CraftBackend.plainStock(w.actor.inventory().stage()),facilityInput(g))>0){
     report(w,"FACILITY_CONDITION_BLOCKED","role="+g.subject()+" mission_ref="+m.id()+" condition=service_pose_or_site held=1 credit=0");
     return; // Additional materials cannot resolve a held finished product's pose.
   }
   if(needed==null&&g.purpose()==Purpose.FACILITY)needed="SUPPLY:"+(g.subject().equals("furnace")?"minerals":"materials");
   if(g.purpose()==Purpose.SUPPLY&&g.delivery()&&w.warehouses.values().stream().noneMatch(wh->wh.category().equals(g.subject())))needed="FACILITY:"+g.subject();
   if(needed==null){report(w,"ASSIST_REQUEST","goal="+g.key()+" reason=local route or capability unresolved; no confirmed compatible helper goal");return;}
   final String key=needed;
   var authorized=w.group.goals.stream().filter(x->x.key().equals(key)).findFirst().orElse(null);
   if(authorized==null){report(w,"L1_REVIEW_REQUIRED","parent="+m.id()+" unmet="+key+" reason=outside current delegated portfolio");w.group.planDirty=true;return;}
   if(w.group.commitments.request(w.actor.getUUID(),key,w.level.getGameTime(),w.level.getGameTime()+600)){
     report(w,"ASSIST_REQUEST","parent="+m.id()+" need="+key+" requester="+w.actor.getUUID());
     if(w.group.commitments.available(authorized))report(w,"L2_ASSIST_PENDING","parent="+m.id()+" need="+key+" only idle qualified members");
     else report(w,"L2_ASSIST_EXISTING","parent="+m.id()+" need="+key+" existing commitments retained");
     for(var helper:w.group.commitments.active())if(helper.goal().key().equals(key)&&!helper.actor().equals(w.actor.getUUID())){
       for(var r:w.group.commitments.claimSupport(helper,w.level.getGameTime()))
         report(w,"L2_ASSIST_ASSIGNED","parent="+r.parent()+" requester="+r.requester()+" helper="+helper.id()+" goal="+helper.goal().key()+" existing=true");
     }
   }
 }
 private boolean urgentFood(Worker w,Candidate c){
   if(w.actor.hunger>=16)return false;
   var o=describe(w,c);
   return "food".equals(o.role())&&(!w.restricted.contains(c.offer().identity())||o.kind()==WorkDirector.Kind.PRODUCE&&w.craftAdvice.getOrDefault(c.offer().identity(),Map.of()).containsKey("SUPPLY:food"))&&(o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.ACQUIRE_FOOD||o.kind()==WorkDirector.Kind.HAUL&&o.taking()||o.kind()==WorkDirector.Kind.PRODUCE);
 }
 private void observeMission(Worker w,boolean ok,String outcome){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);if(m==null)return;
   var c=w.selected;var g=m.goal();var o=describe(w,c);int credit=0,dependencyGain=0;
   var disposition=MissionActionAccounting.classify(c.offer().kind(),outcome,m.id().equals(w.taskMission));
   if(disposition==MissionActionAccounting.Disposition.INTERRUPTED){
     if(!m.id().equals(w.taskMission))return;
     w.interruptedMission=m.id();if(w.adviceFuture!=null)w.adviceFuture.cancel(true);w.adviceFuture=null;w.adviceKey=null;w.advice=List.of();report(w,"MISSION_INTERRUPTED","id="+m.id()+" reason="+outcome+" replan=true");return;
   }
   if(disposition!=MissionActionAccounting.Disposition.MISSION_ACTION)return;
   if(collectHeat(c)&&(!outcome.equals("HEAT_COLLECTED")||w.group.heat==null||!Objects.equals(w.group.heat.work().mission(),m.id())))return;
   if(ok){
     int gain=c.item()==null?0:Math.max(0,count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item())-w.beforeItem);
     if(c.offer().kind()==WorkDirector.Kind.ACQUIRE)gain=Math.min(gain,w.recovery.recovered());
     if(collectHeat(c))gain=outcome.equals("HEAT_COLLECTED")?c.quantity():0;
     if(mineTask(c)&&("minecraft:dirt".equals(c.item())||w.resourceExpected!=null&&(w.resourceExpected.is(BlockTags.LEAVES)||MiningResources.plannedRockOutput(w.resourceExpected)!=null)))gain=0;
     if(gain>0&&scoped(w,g,c)&&c.item()!=null)dependencyGain=gain;
     boolean matching=Objects.equals(g.subject(),o.role());
     boolean preparingTool=Objects.equals(w.activeCraftMission,m.id())&&WorkToolAdvisor.professionalPreparation(w.activeCraft,g.key());
     credit=switch(g.purpose()){
       case FACILITY -> o.kind()==WorkDirector.Kind.FACILITY&&matching&&w.group.board.site(g.subject()).isPresent()&&(!tableGoal(g)||w.facilityIntent!=null&&w.group.facilityTasks.current("table").filter(t->t.id().equals(w.facilityIntent.task())&&t.state()==FacilityCommitment.State.ACCEPTED).isPresent())?1:0;
       case EQUIP -> g.subject().equals("basic_pick")?supports(w,Blocks.STONE.defaultBlockState())?1:0:g.subject().equals("pick")?ironOreTool(w)?1:0:g.subject().equals("deep_pick")?deepTool(w)?1:0:g.subject().equals("iron_pickaxe")?ironPickReady(w)?1:0:equipmentReady(w,g.subject())?1:0;
       case PLAYER_AID -> isAid(c)&&outcome.equals("AID_DELIVERED")?1:0;
       case REBALANCE -> isRelay(c)&&outcome.equals("RELAY_DELIVERED")?1:0;
        case DELIVER -> o.kind()==WorkDirector.Kind.HAUL&&matching&&!o.taking()&&!isRelay(c)?w.transferred:0;
       case SUPPLY -> preparingTool?0:g.key().equals("SUPPLY:terrain")?SupportMaterialAdvisor.supported(c.item())?gain:0:g.key().equals("SUPPLY:tools")?o.kind()==WorkDirector.Kind.HAUL&&!o.taking()&&shareablePick(c.item())&&"general".equals(o.role())?w.transferred:0:matching?(g.delivery()?o.kind()==WorkDirector.Kind.HAUL&&!o.taking()?w.transferred:0:(o.kind()==WorkDirector.Kind.ACQUIRE||o.kind()==WorkDirector.Kind.ACQUIRE_FOOD||o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.PRODUCE)?gain:0)*("food".equals(g.subject())?nutrition(w,c.item()):1):0;
       case RECOVER -> o.kind()==WorkDirector.Kind.PICKUP&&matching?gain:0;
       case SURVEY -> o.kind()==WorkDirector.Kind.SCOUT&&outcome.equals("SURVEY_GAIN")?1:0;
       case REFOREST -> o.kind()==WorkDirector.Kind.REPLANT&&outcome.equals("SAPLING_PLANTED")?1:0;
       case HUSBANDRY -> o.kind()==WorkDirector.Kind.FEED_ANIMAL&&outcome.equals("ANIMAL_FEED_OBSERVED")&&w.pairConfirmed?1:0;
       case INFRASTRUCTURE -> escapeTrip(c)&&g.key().equals("INFRASTRUCTURE:escape")&&outcome.contains("return=ARRIVED")?1:(o.kind()==WorkDirector.Kind.ROAD||projectLight(w,c))&&outcome.equals("PLACED")&&engineeringProject(w,g)!=null&&engineeringProject(w,g).entries().stream().anyMatch(e->e.work().cell().equals(resourceCell(c.pos()))&&e.state()==EngineeringProject.State.PLACED)?1:0;
       case INSPECT -> o.kind()==WorkDirector.Kind.INSPECT&&matching?1:0;
       case CULTIVATE -> ((o.kind()==WorkDirector.Kind.PLANT||o.kind()==WorkDirector.Kind.TILL&&outcome.equals("DRY_PLOT_PLANTED")||o.kind()==WorkDirector.Kind.HARVEST&&outcome.equals("RENEWAL_OBSERVED"))
         &&w.group.farm.get(c.pos()).filter(plot->plot.stage()==FarmLedger.Stage.PLANTED).isPresent()
         ||o.kind()==WorkDirector.Kind.HARVEST&&outcome.equals("HARVEST_OBSERVED_NEEDS_SEED")&&gain>0
         &&w.group.farm.get(c.pos()).filter(plot->plot.stage()==FarmLedger.Stage.TILLED).isPresent())?1:0;
     };
   }
   if(ok&&dependencyGain>0&&Objects.equals(w.activeCraftMission,m.id())&&WorkToolAdvisor.professionalPreparation(w.activeCraft,g.key())&&Objects.equals(c.item(),w.activeCraft.root().item()))
     report(w,"L3_WORK_TOOL_PREPARED","mission_ref="+m.id()+" goal="+g.key()+" tool="+c.item()+" quantity="+dependencyGain+" production_credit=0");
   var revised=w.group.commitments.observe(w.actor.getUUID(),m.id(),w.task.id(),ok,credit,outcome+" kind="+o.kind()+" item="+c.item()+" transfer="+w.transferred).orElse(null);
   if(revised==null)return;
   boolean productiveEffect=ok&&(credit>0||dependencyGain>0||w.verifiedPlanAdvance);
   if(productiveEffect){
     w.leadContinuity.effect(m.id());w.attentionLead=null;w.attentionMission=null;
   }
   if(ok&&outcome.equals("WAREHOUSE_INSPECTED")&&deliveryGoal(g)&&scoped(w,g,c)){
     boolean fresh=w.missionBudget.condition(m.id(),"warehouse_inspected:"+c.pos().asLong());
     w.verifiedPlanAdvance|=fresh;
     report(w,"DELIVERY_CAPACITY_RECHECK","site="+c.pos().asLong()+" role="+g.subject()+" novel="+fresh+" credit=0");
   }
   if(dependencyGain>0&&w.missionBudget.condition(m.id(),"input:"+c.item()))
     report(w,"MISSION_CONDITION_PROGRESS","mission_ref="+m.id()+" condition=input:"+c.item()+" observed_gain="+dependencyGain+" credit=0 source=scoped_inventory");
   if(ok&&credit>0){
     int linked=w.group.commitments.publishSupport(w.actor.getUUID(),m.id(),w.task.id(),w.level.getGameTime());
     if(linked>0)report(w,"L2_SUPPORT_EFFECT","helper="+m.id()+" effect="+w.task.id()+" goal="+g.key()+" recipients="+linked+" helper_credit="+credit);
     if(revised.progress()<g.quantity())for(var r:w.group.commitments.claimSupport(revised,w.level.getGameTime()))
       report(w,"L2_ASSIST_ASSIGNED","parent="+r.parent()+" requester="+r.requester()+" helper="+m.id()+" goal="+g.key()+" existing=true");
   }
   if(w.intent!=null&&w.intent.mission().equals(m.id()))w.intent.observe("mission_credit",g.quantity(),revised.progress(),w.level.getGameTime());
   if(ok&&credit>0&&g.key().equals("SUPPLY:terrain"))report(w,"TERRAIN_STOCK_OBSERVED","item="+c.item()+" acquired="+credit);
   if(ok&&credit>0&&g.key().equals("SUPPLY:tools"))report(w,"TOOL_SUPPLY_OBSERVED","mission="+m.id()+" item="+c.item()+" deposited="+credit);
   if(ok&&credit>0&&g.key().equals("EQUIP:basic_pick")&&o.kind()==WorkDirector.Kind.HAUL&&o.taking()&&shareablePick(c.item()))report(w,"TOOL_ENABLEMENT_OBSERVED","mission="+m.id()+" item="+c.item()+" quantity="+w.transferred);
   report(w,"MISSION_PROGRESS","id="+m.id()+" goal="+g.key()+" delta="+credit+" progress="+revised.progress()+"/"+g.quantity()+" steps="+revised.steps()+" outcome="+outcome);
   if(revised.progress()>=g.quantity())closeMission(w,SettlementCommitments.State.ACCEPTED,"confirmed task acceptance");
   else if(!pendingHeat(w,m)&&g.purpose()!=Purpose.SURVEY&&w.missionBudget.surveyExhausted(m.id(),ordinarySurvey(c),ok&&outcome.equals("SURVEY_GAIN"),productiveEffect)){
     closeMission(w,SettlementCommitments.State.PAUSED,"two survey attempts without required resource evidence or intervening productive effect",SettlementWorkPool.PausePolicy.RECOVER_LOCAL);return;
   }
   else if(!pendingHeat(w,m)&&w.missionBudget.observe(m.id(),credit,w.verifiedPlanAdvance||w.verifiedApproach||w.verifiedMineAdvance||outcome.equals("IRRIGATION_FILLED")||outcome.equals("IRRIGATION_PLACED"),outcome.equals("HEAT_LOADED_PENDING_OUTPUT"))>=MissionProgressBudget.limit(g.purpose())){
     report(w,"L2_RECONCILE","goal="+g.key()+" action=release_no_credit_member steps="+revised.steps());
     closeMission(w,SettlementCommitments.State.PAUSED,"bounded steps without mission credit or verified plan progress",SettlementWorkPool.PausePolicy.RECOVER_LOCAL);
   }
   else if(revised.steps()>=3&&credit==0&&w.level.getGameTime()-w.lastSupportAt>=100&&w.advice.stream().anyMatch(x->x.root().goal().equals(g.key())&&x.status()!=RecipeNeedAdvisor.Status.FOUND&&x.status()!=RecipeNeedAdvisor.Status.ALREADY))requestSupport(w,revised);
 }
 private int withdrawalNeed(Worker w,Candidate c){
   var id=net.minecraft.resources.ResourceLocation.tryParse(c.item());if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return 0;
   var inv=w.actor.inventory().stage();var st=new ItemStack(BuiltInRegistries.ITEM.get(id));var stock=CraftBackend.plainStock(inv);
   int d=reserve(w,st,inv,stock);
   return SettlementPolicy.withdrawalNeed(count(stock,c.item()),d,w.withdrawTarget);
 }
 private static boolean farmNear(Worker w,BlockPos p,int radius){
   if(w.group.farm.owns(p))return true;if(radius==0)return false;for(var d:Direction.values())if(w.group.farm.owns(p.relative(d)))return true;return false;
 }
 private static Map<String,VoxelTerrain.Cell> intendedFacilityCells(Group g){
   var out=new TreeMap<>(facilityCells(g));g.facilityPlan.snapshot().forEach((role,p)->out.putIfAbsent(role,resourceCell(p)));return Map.copyOf(out);
 }
 private static Map<String,VoxelTerrain.Cell> facilityCells(Group g){
   var out=new TreeMap<String,VoxelTerrain.Cell>();g.board.snapshot().forEach((role,pos)->out.put(role,resourceCell(pos)));return Map.copyOf(out);
 }
 private static Set<VoxelTerrain.Cell> farmCells(Group g){
   var out=new HashSet<VoxelTerrain.Cell>();for(var plot:g.farm.snapshot())out.add(resourceCell(plot.cell()));return Set.copyOf(out);
 }
 private void chooseBase(Worker w){
   var g=w.group;long now=w.level.getGameTime();if(g.baseSite!=null)return;
   for(var asset:g.engineering.snapshot())if(asset.kind()==EngineeringAssets.Kind.BASE){
     var q=pos(asset.anchor());
     if(q.distSqr(w.actor.blockPosition())<=100&&inside(w,q)&&land(w,q)&&walkStand(w,q)&&walkSight(w,q)){
       g.baseSite=q.immutable();report(w,"BASE_SELECTED","site="+q.toShortString()+" source=reobserved_historical_base");return;
     }
   }
   if(!g.board.snapshot().isEmpty()){
     g.baseSite=g.board.site("table").orElseGet(()->g.board.snapshot().values().iterator().next()).immutable();
     report(w,"BASE_SELECTED","site="+g.baseSite.toShortString()+" source=existing_facility");return;
   }
   if(g.baseSearchAt<0)g.baseSearchAt=now;
   var origin=w.actor.blockPosition();
   // A distant peer cannot consume the shared commissioning observation slot.
   if(origin.distSqr(g.anchor)>196||now-g.baseSelectionAt<20)return;
   g.baseSelectionAt=now;probeCommissioning(w,g.anchor,now);
   // Nearby stand evidence can be updated by the existing observation-sized footprint check.
   var candidates=new ArrayList<BaseSiteAdvisor.Site>();
   for(int dx:new int[]{0,-2,2,-4,4})for(int dz:new int[]{0,-2,2,-4,4}){
     var p=origin.offset(dx,0,dz);
     if(p.distSqr(g.anchor)>144||!land(w,p)||!walkStand(w,p)||!walkSight(w,p))continue;
     g.observedMap.stand(resourceCell(p),now,true);
     int faces=0;
     for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(walkStand(w,q)&&land(w,q)&&walkSight(w,q)){
       faces++;g.observedMap.stand(resourceCell(q),now,true);
     }}
     boolean water=g.water.keySet().stream().anyMatch(q->q.distSqr(p)<=64&&known(w,q)&&w.level.getBlockState(q).is(Blocks.WATER));
     candidates.add(new BaseSiteAdvisor.Site(resourceCell(p),faces,Math.sqrt(p.distSqr(g.anchor)),water,true));
   }
   var evidence=g.observedMap.stands(now,c->BaseSiteAdvisor.inDistrict(resourceCell(g.anchor),c,12));
   var best=candidates.stream().filter(c->c.clearNeighbors()>=2)
     .filter(c->SettlementSpaceAdvisor.footprint(evidence,c.cell())>=10)
     .sorted(Comparator.comparingDouble((BaseSiteAdvisor.Site c)->SettlementSpaceAdvisor.footprint(evidence,c.cell())*1.6+c.clearNeighbors()*4+(c.waterNearby()?6:0)-c.spawnDistance()*.5)
       .thenComparingInt(c->-c.cell().x()).thenComparingInt(c->-c.cell().z()).reversed()).limit(8)
     .filter(c->CommissioningAdvisor.tableSites(c.cell(),evidence).stream().map(SettlementSession::pos)
       .anyMatch(p->placeable(w,p,false)&&!siteFenced(interactionSite(w,p))&&g.traffic.getOrDefault(p,0)<2)).findFirst();
   if(best.isEmpty()&&(now-g.baseSearchAt)%100<5)report(w,"COMMISSIONING_BLOCKED","condition=base_footprint observed_stands="+evidence.size()+" candidate_centers="+candidates.size()+" credit=0");
   best.ifPresent(site->{var c=site.cell();g.baseSite=new BlockPos(c.x(),c.y(),c.z());g.commissioningProbe=0;
     report(w,"BASE_SELECTED","site="+g.baseSite.toShortString()+" clear_faces="+site.clearNeighbors()+" water="+site.waterNearby()+" footprint="+SettlementSpaceAdvisor.footprint(evidence,c));});
 }
 /** Existing bounded line-of-sight perception, focused on the actual first service gap. */
 private void probeCommissioning(Worker w,BlockPos center,long now){
   var g=w.group;
   if(center==null||g.cx0||g.board.site("table").isPresent()||now-g.commissioningAt<20||center.distSqr(w.actor.blockPosition())>100)return;
   g.commissioningAt=now;
   var cells=CommissioningAdvisor.probes(resourceCell(center),5);
   for(int i=0;i<24;i++){
     var q=pos(cells.get(Math.floorMod(g.commissioningProbe++,cells.size())));
     if(!known(w,q)||!inside(w,q)||!walkSight(w,q))continue;
     g.observedMap.stand(resourceCell(q),now,walkStand(w,q)&&land(w,q));
   }
 }
 private void updateLayout(Worker w,boolean force){
   var g=w.group;long now=w.level.getGameTime();if(g.baseSite==null)return;
   if(!force&&now-g.layoutAt<40)return;
   probeCommissioning(w,g.baseSite,now);
   var center=resourceCell(g.baseSite);
   var stands=g.observedMap.stands(now,c->BaseSiteAdvisor.inDistrict(center,c,10));
   var old=g.layout;g.layoutStands=stands;
   g.layout=SettlementSpaceAdvisor.layout(center,stands,facilityCells(g),farmCells(g));g.layoutAt=now;
   if(g.baseTemplate==null&&!g.cx0){
     var fixed=intendedFacilityCells(g);var excluded=new HashSet<>(farmCells(g));excluded.addAll(g.excavatedMineCells);excluded.addAll(g.mineSupports);
     for(var plan:EngineeringTemplates.fit(center,g.layout.connected(),fixed,excluded)){
       if(plan.slots().values().stream().anyMatch(c->!inside(w,pos(c)))||plan.aisle().stream().anyMatch(c->!inside(w,pos(c))))continue;
       g.baseTemplate=plan;
       report(w,"L2_BASE_TEMPLATE_SELECTED","template=starter_base rotation="+plan.rotation()+" center="+g.baseSite.toShortString()+" slots="+plan.slots().size()+" evidence=observed_fit");break;
     }
   }
   if(old==null||!old.service().equals(g.layout.service())||!old.disconnected().equals(g.layout.disconnected()))
     report(w,"BASE_LAYOUT","center="+g.baseSite.toShortString()+" connected="+g.layout.connected().size()+" access="+g.layout.access().size()+" warehouse="+g.layout.warehouse().size()+" workshop="+g.layout.workshop().size()+" disconnected="+g.layout.disconnected());
 }
 private static boolean mineStone(BlockState state){return state.is(Blocks.STONE)||state.is(Blocks.DEEPSLATE);}
 private boolean plannedTerrainCut(Worker w,BlockPos p){
   return plannedTerrainCut(w,p,false);
 }
 // Null is ALLOW; otherwise the first evaluated rejecting predicate.
 private boolean plannedTerrainCut(Worker w,BlockPos p,boolean prospective){
   return plannedTerrainCutDenial(w,p,prospective)==null;
 }
 private String plannedTerrainCutDenial(Worker w,BlockPos p,boolean prospective){
   if(w.group.engineering.intact(EngineeringAssets.Kind.ROAD,resourceCell(p),w.level.getGameTime()))return "CUT_ROAD_ASSET";
   if(w.group.engineering.intact(EngineeringAssets.Kind.SHELTER,resourceCell(p),w.level.getGameTime()))return "CUT_SHELTER_ASSET";
   if(w.group.engineering.intact(EngineeringAssets.Kind.LIGHT,resourceCell(p),w.level.getGameTime()))return "CUT_LIGHT_ASSET";
   if(!land(w,p))return "CUT_LAND";
   if(inBase(w,p))return "CUT_IN_BASE";
   if(siteFenced(interactionSite(w,p)))return "CUT_SITE_FENCED";
   if(!prospective){
     if(p.equals(w.actor.blockPosition().below()))return "CUT_OWN_FLOOR";
     if(p.equals(w.actor.blockPosition()))return "CUT_OWN_BODY";
   }
   if(shelterReserved(w,p))return "CUT_SHELTER_RESERVED";
   if(shelterReserved(w,p.above()))return "CUT_ABOVE_SHELTER_RESERVED";
   if(farmNear(w,p,1))return "CUT_FARM_NEAR";
   if(farmNear(w,p.above(),1))return "CUT_ABOVE_FARM_NEAR";
   if(baseAccess(w,p,true))return "CUT_BASE_ACCESS";
   if(baseAccess(w,p.above(),true))return "CUT_ABOVE_BASE_ACCESS";
   if(w.group.excavatedMineCells.contains(resourceCell(p)))return "CUT_EXCAVATED_CELL";
   if(w.group.mineSupports.contains(resourceCell(p)))return "CUT_MINE_SUPPORT";
   var project=w.group.mineSite;
   if(w.group.excavatedMineCells.contains(resourceCell(p.above()))){
     if(project==null)return "CUT_ABOVE_EXCAVATED_NO_PROJECT";
     if(!project.ownsIncompleteColumn(resourceCell(p)))return "CUT_ABOVE_EXCAVATED_NOT_OWNED_COLUMN";
   }
   if(w.group.facilityPlan.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4))return "CUT_FACILITY_NEAR";
   if(w.group.board.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4))return "CUT_BOARD_NEAR";
   if(w.group.roadHistory.contains(resourceCell(p)))return "CUT_ROAD_HISTORY";
   if(w.group.accessProject!=null&&w.group.accessProject.entries().stream().anyMatch(e->e.work().cell().equals(resourceCell(p))))return "CUT_ACCESS_PROJECT";
   if(prospective)return null;
   if(move.cutConflicts(w.level,p))return "CUT_MOVEMENT_DESTINATION";
   if(workers.values().stream().anyMatch(x->x.level==w.level&&live(x)&&p.equals(x.actor.blockPosition().below())))return "CUT_ACTOR_FLOOR";
   return w.level.getEntities(w.actor,new AABB(p).inflate(.05,1,.05)).stream().noneMatch(e->e instanceof net.minecraft.world.entity.LivingEntity)
       ?null:"CUT_LIVING_ENTITY_OCCUPIED";
 }
 private static EngineeringKnowledge.Surface engineeringSurface(BlockState state){
   if(state.isAir())return EngineeringKnowledge.Surface.AIR;
   if(state.is(Blocks.DIRT)||state.is(Blocks.GRASS_BLOCK))return EngineeringKnowledge.Surface.SOIL;
   if(state.is(BlockTags.LEAVES)&&MiningResources.clearance(state))return EngineeringKnowledge.Surface.NATURAL_LEAVES;
   if(mineStone(state))return EngineeringKnowledge.Surface.ROCK;
   return EngineeringKnowledge.Surface.OTHER;
 }
 private static String mineOutput(BlockState state,boolean descending){
   String item=MiningResources.mineral(state);
   if(item!=null)return item;
   if(descending){var rock=MiningResources.plannedRockOutput(state);if(rock!=null)return rock;}
   if(descending&&(state.is(Blocks.DIRT)||state.is(Blocks.GRASS_BLOCK)))return "minecraft:dirt";
   if(descending&&state.is(BlockTags.LEAVES)&&MiningResources.clearance(state))return id(state);
   return null;
 }
 private EngineeringKnowledge.RouteCheck mineRouteCheck(Worker w,MineSitePlan project){
   var stands=project.completedStands();var body=new HashMap<VoxelTerrain.Cell,Boolean>();var floors=new HashMap<VoxelTerrain.Cell,Boolean>();
   // Only re-check geometry of already observed/built route, not hidden ore.
   for(var c:EngineeringKnowledge.returnClearance(stands)){
     var q=pos(c);if(known(w,q)&&w.group.excavatedMineCells.contains(c))body.put(c,MoveSession.mineBodyClear(w.level,q)&&land(w,q));
   }
   for(var c:stands){
     var q=pos(c);var floor=q.below();
     if(known(w,q)&&known(w,q.above())&&known(w,floor)){
       var st=w.level.getBlockState(floor);
       floors.put(resourceCell(floor),walkStand(w,q)&&land(w,q)&&land(w,floor)&&st.isFaceSturdy(w.level,floor,Direction.UP)&&st.getFluidState().isEmpty()&&!(st.getBlock() instanceof net.minecraft.world.level.block.FallingBlock));
     }
   }
   return EngineeringKnowledge.route(stands,body,floors);
 }
 private boolean mineRouteUsable(Worker w,MineSitePlan project){return mineRouteCheck(w,project).state()==EngineeringKnowledge.RouteState.USABLE_GEOMETRY;}
 private void auditMineRoute(Worker w,MineSitePlan project){
   var audit=mineRouteCheck(w,project);
   report(w,"MINE_RETURN_GEOMETRY","project="+project.id()+" state="+audit.state()+" stands="+project.completedStands().size()+" missing="+audit.missing().size()+" blocked="+audit.blocked().size()+" traversal_proven=false");
   if(audit.state()!=EngineeringKnowledge.RouteState.USABLE_GEOMETRY){project.block();w.group.planDirty=true;}
   else {
     w.group.mineSupports.addAll(project.completedStands().stream().map(c->c.offset(0,-1,0)).toList());
     w.group.excavatedMineCells.addAll(EngineeringKnowledge.returnClearance(project.completedStands()));
   }
 }
 private boolean mineEntryUsable(Worker w,BlockPos p){
   if(!walkStand(w,p)||!land(w,p)||!land(w,p.above())||!land(w,p.below())
       ||!MoveSession.mineBodyClear(w.level,p)||!MoveSession.mineBodyClear(w.level,p.above()))return false;
   var floor=w.level.getBlockState(p.below());
   return floor.isFaceSturdy(w.level,p.below(),Direction.UP)&&floor.getFluidState().isEmpty()
       &&!(floor.getBlock() instanceof net.minecraft.world.level.block.FallingBlock);
 }
 /** Mine-specific ore semantics, not a general-purpose terrain clearing permission. */
 private static EngineeringKnowledge.Surface mineSurface(BlockState state){
   return MiningResources.mineral(state)!=null||MiningResources.plannedRockOutput(state)!=null?EngineeringKnowledge.Surface.ROCK:engineeringSurface(state);
 }
 /** Local mutation safety check, not a search for hidden ores. Never
  * cut into an adjacent fluid or unsupported falling block. */
 private boolean dryMineNeighbors(Worker w,BlockPos p){
   for(var d:Direction.values()){
     var q=p.relative(d);if(!known(w,q))return false;
     var neighbor=w.level.getBlockState(q);
     if(!neighbor.getFluidState().isEmpty()||neighbor.getBlock() instanceof FallingBlock)return false;
   }
   return true;
 }
 /** A visible mineral is not necessarily a recoverable source. A normal cut must
  * leave solid ground directly under the drop; no ledge, fluid or occupied support.
  * Planned shaft cuts use their separately audited section floor instead. */
 private boolean mineralCutSafe(Worker w,BlockPos p){
   if(!known(w,p)||!land(w,p)||siteFenced(interactionSite(w,p))||!resourceSurfaceSafe(w,p)||plannedMineCell(w,p)||!dryMineNeighbors(w,p))return false;
   var floor=p.below();
   if(!known(w,floor)||!land(w,floor))return false;
   var st=w.level.getBlockState(floor);
   if(!st.isFaceSturdy(w.level,floor,Direction.UP)||!st.getFluidState().isEmpty()||st.getBlock() instanceof FallingBlock)return false;
   if(move.cutConflicts(w.level,p)||workers.values().stream().anyMatch(x->x.level==w.level&&live(x)&&p.equals(x.actor.blockPosition().below())))return false;
   return w.level.getEntities(w.actor,new AABB(p).inflate(.05,1,.05)).stream().noneMatch(e->e instanceof net.minecraft.world.entity.LivingEntity);
 }
 private boolean mineralPose(Worker w,BlockPos q,BlockPos target){
   if(q.equals(target)||q.below().equals(target)||!land(w,q)||!walkStand(w,q))return false;
   var eye=new Vec3(q.getX()+.5,q.getY()+w.actor.getEyePosition().y-w.actor.getY(),q.getZ()+.5);
   var end=Vec3.atCenterOf(target);
   if(eye.distanceToSqr(end)>9)return false;
   for(int x=Math.min(q.getX(),target.getX())>>4;x<=(Math.max(q.getX(),target.getX())>>4);x++)
     for(int z=Math.min(q.getZ(),target.getZ())>>4;z<=(Math.max(q.getZ(),target.getZ())>>4);z++)
       if(!w.level.hasChunkAt(new BlockPos(x*16,target.getY(),z*16)))return false;
   var hit=w.level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,w.actor));
   return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target);
 }
 private boolean mineralReady(Worker w,BlockPos p){
   if(!mineralCutSafe(w,p)||!sight(w,p,false))return false;
   if(reach(w,p,false)&&walkStand(w,w.actor.blockPosition()))return true;
   var origin=w.actor.blockPosition();
   var query=new ReachAdvisor.Query(resourceCell(origin),resourceCell(p),w.actor.getEyePosition().y-w.actor.getY(),3,Set.of(),List.of());
   // The alternatives are local, visible, and checked for a usable interaction
   // ray from the proposed pose, rather than just distance to the ore.
   return MinecraftKnowledge.reach(ReachAdvisor.DIRECT,query).orElseThrow().stream().limit(12)
     .map(c->pos(c.station())).anyMatch(q->known(w,q)&&walkSight(w,q)&&move.destinationAvailable(w.actor,q)
       &&MoveSession.supported(origin,q)&&mineralPose(w,q,p));
 }
 private boolean exposedMineralReady(Worker w,long now){
   var origin=w.actor.blockPosition();
   var techStage=technology(w)?technologyStage(w):null;
   var techStock=technology(w)?CraftBackend.plainStock(w.actor.inventory().stage()):Map.<String,Integer>of();
   return queryResources(w,now).stream().filter(r->r.pos().distSqr(origin)<=100&&MiningResources.mineral(r.state())!=null
     &&(techStage==null||TechnologyProgress.neededMineral(techStage,r.output(),techStock)))
     .sorted(Comparator.comparingDouble(r->r.pos().distSqr(origin))).limit(24)
     .anyMatch(r->known(w,r.pos())&&w.level.getBlockState(r.pos()).equals(r.state())&&canMine(w,r.state())
       &&ledger.free(claim(w,r.pos()))&&targets(w).retryResource(resourceCell(r.pos()),now)
       &&!w.cooldown.containsKey("ACQUIRE:"+r.pos().toShortString())&&mineralReady(w,r.pos())
       &&w.actor.inventory().stage().addItem(new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(r.output())))).isEmpty());
 }
 private boolean mineCellSafe(Worker w,BlockPos p,BlockPos service){
   return mineCellDenial(w,p,service)==null;
 }
 private String mineCellDenial(Worker w,BlockPos p,BlockPos service){
   if(!land(w,p))return "CELL_TARGET_LAND";
   if(siteFenced(interactionSite(w,p)))return "CELL_TARGET_SITE_FENCED";
   var surfaceDenial=resourceSurfaceDenial(w,p);
   if(surfaceDenial!=null)return surfaceDenial;
   if(move.cutConflicts(w.level,p))return "CUT_MOVEMENT_DESTINATION";
   if(workers.values().stream().anyMatch(x->x.level==w.level&&live(x)&&p.equals(x.actor.blockPosition().below())))return "CUT_ACTOR_FLOOR";
   if(!land(w,service))return "CELL_SERVICE_LAND";
   if(!walkStand(w,service))return "CELL_SERVICE_STAND";
   if(!sight(w,p,false))return "CELL_NOT_VISIBLE";
   var project=w.group.mineSite;
   boolean exact=project!=null&&project.next().filter(resourceCell(p)::equals).isPresent();
   if(exact&&!mineRouteUsable(w,project))return "CELL_RETURN_ROUTE";
   boolean stairs=exact&&project.descending();
   var state=w.level.getBlockState(p);
   var surface=mineSurface(state);
   if(!stairs&&(surface!=EngineeringKnowledge.Surface.ROCK||MiningResources.plannedRockOutput(state)!=null))return "CELL_NOT_ROCK";
   if(stairs&&!MiningResources.excavation(state)&&MiningResources.mineral(state)==null&&MiningResources.plannedRockOutput(state)==null)return "CELL_NOT_EXCAVATABLE";
   boolean reachable=reach(w,p,false);
   var advice=EngineeringKnowledge.clear(new EngineeringKnowledge.CellEvidence(surface,true,reachable,canMine(w,state)));
   if(!canMine(w,state))return "CELL_CANNOT_MINE";
   if(!advice.contains(EngineeringKnowledge.Need.CLEAR)&&!advice.contains(EngineeringKnowledge.Need.EXCAVATE)
       &&!(advice.contains(EngineeringKnowledge.Need.VERIFY)&&!reachable&&surface!=EngineeringKnowledge.Surface.UNKNOWN&&surface!=EngineeringKnowledge.Surface.OTHER))return "CELL_CLEARANCE_ADVICE";
   int dy=p.getY()-service.getY();if(stairs?dy< -1||dy>1:dy<0||dy>1)return "CELL_HEIGHT_DELTA";
   // Staged safety. walkStand(service) above already checks the current service
   // stand. Intermediate cells of a descending section validate the current
   // service floor; the final cell of the section additionally requires the
   // destination floor to be known, sturdy, dry and non-falling before it is
   // opened. The new service is only offered further cells after walkStand and
   // mineRouteUsable validate body clearance, floor and the return route.
   boolean finalStairCell=stairs&&p.equals(pos(project.sectionStand()));
   var floor=stairs?(finalStairCell?p.below():service.below()):p.below(dy+1);
   if(!known(w,floor))return "CELL_FLOOR_UNKNOWN";
   var floorState=w.level.getBlockState(floor);
   if(!floorState.isFaceSturdy(w.level,floor,Direction.UP))return "CELL_FLOOR_NOT_STURDY";
   if(!floorState.getFluidState().isEmpty())return "CELL_FLOOR_FLUID";
   if(floorState.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)return "CELL_FLOOR_FALLING";
   if(w.level.getBrightness(LightLayer.BLOCK,service)<8&&w.level.getBrightness(LightLayer.SKY,service)<8)return "CELL_LIGHTING";
   // Local host safety probe, not resource discovery: no liquids, unstable gravel/sand or unknown neighbors.
   if(!dryMineNeighbors(w,p))return "CELL_DRY_NEIGHBORS";
   if(stairs){
     if(inBase(w,p))return "CELL_STAIRS_IN_BASE";
     if(baseAccess(w,p,true))return "CELL_STAIRS_BASE_ACCESS";
     if(farmNear(w,p,1))return "CELL_STAIRS_FARM_NEAR";
     if(siteFenced(interactionSite(w,p)))return "CELL_STAIRS_SITE_FENCED";
   }
   return null;
 }
 private static void rememberMineEntrance(Group group,String key){
   // Bounded search history, not a lifetime quota on mining. Actual excavated
   // geometry and support protection are kept separately and never evicted here.
   if(group.mineEntrances.size()>=64)group.mineEntrances.remove(group.mineEntrances.iterator().next());
   group.mineEntrances.add(key);
 }
 private boolean extendMineSite(Worker w,MineSitePlan project,long now){
   var service=pos(project.service());
   if(w.group.mineSite!=project||!project.continuationPending(now,w.group.mineProgressAt)||!mineServiceAvailable(w)||w.group.goals.stream().noneMatch(g->mineGoal(w,g)&&w.group.profile.permits(g))
       ||!supports(w,Blocks.STONE.defaultBlockState())||!mineRouteUsable(w,project)
       ||service.distSqr(w.actor.blockPosition())>36||!walkSight(w,service)
       ||w.level.getBrightness(LightLayer.BLOCK,service)<8&&w.level.getBrightness(LightLayer.SKY,service)<8
       ||exposedMineralReady(w,now))return false;
   var stands=project.completedStands();var last=stands.get(stands.size()-2);
   var directions=new ArrayList<Direction>();
   for(var d:Direction.Plane.HORIZONTAL)directions.add(d);
   directions.sort(Comparator.comparing(d->d.getStepX()!=project.service().x()-last.x()||d.getStepZ()!=project.service().z()-last.z()));
   for(var d:directions){
     var proposal=project.extension(d.getStepX(),d.getStepZ());if(proposal.isEmpty())continue;
     var floor=pos(proposal.get(proposal.size()-1)).below();
     // Floor and neighbor probes are only mutation-safety checks, never hidden resource observations.
     if(!land(w,floor)||!known(w,floor))continue;
     var fs=w.level.getBlockState(floor);
     if(!fs.isFaceSturdy(w.level,floor,Direction.UP)||!fs.getFluidState().isEmpty()||fs.getBlock() instanceof FallingBlock)continue;
     if(proposal.stream().anyMatch(c->!plannedTerrainCut(w,pos(c),true)||!ledger.free(claim(w,pos(c)))))continue;
     var first=pos(proposal.get(0));
     if(!known(w,first)||!dryMineNeighbors(w,first))continue;
     var st=w.level.getBlockState(first);
     if(!sight(w,first,st.isAir())||!(st.isAir()?MoveSession.mineBodyClear(w.level,first):mineOutput(st,project.descending())!=null&&canMine(w,st)))continue;
     boolean repair=!project.completed();
     if(!project.extend(project.id(),d.getStepX(),d.getStepZ(),proposal))continue;
     w.group.mineProgressAt=now;w.group.mineServiceRetryAt=now;w.group.planDirty=true;
     report(w,repair?"MINE_PROJECT_REDIRECTED":"MINE_PROJECT_EXTENDED","project="+project.id()+" service="+service.toShortString()+" direction="+d.name()
       +" prior_stands="+stands.size()+" total_cells="+project.cells().size()+" geology_unknown=true credit=0");
     return true;
   }
   return false;
 }
 private void planMineSite(Worker w){
   var g=w.group;
   if(g.mineSite!=null&&g.mineSite.terminal()){
     var now=w.level.getGameTime();
     if(g.mineralNeed<=0||workers.values().stream().anyMatch(x->x.group==g&&x.selected!=null&&mineTask(x.selected)))return;
     // Do not abandon a completed usable excavation simply because the initial
     // three sections ended. Allow a bounded return to the audited service.
     if(extendMineSite(w,g.mineSite,now))return;
     if(now-g.mineProgressAt<200||g.mineSite.continuationPending(now,g.mineProgressAt))return;
     rememberEngineering(w);g.mineSite=null;
   }
   if(g.mineSite!=null){
     if(!g.mineSite.terminal()&&g.mineralNeed>0&&w.level.getGameTime()-g.mineProgressAt>600
       &&workers.values().stream().noneMatch(x->x.group==g&&x.selected!=null&&mineTask(x.selected))){
       g.mineSite.block();g.mineProgressAt=w.level.getGameTime();report(w,"MINE_PROJECT_TERMINAL","project="+g.mineSite.id()+" removed="+g.mineSite.removed()+" geometry_progress="+g.mineSite.progress()+" reason=stalled route_unverified=true");
     }
     return;
   }
   if(g.mineralNeed<=0||g.goals.stream().noneMatch(goal->mineGoal(w,goal)&&g.profile.permits(goal))||!supports(w,Blocks.STONE.defaultBlockState()))return;
   var now=w.level.getGameTime();var origin=w.actor.blockPosition();
   if(exposedMineralReady(w,now))return;
   if(!technology(w)||technologyStage(w)!=TechnologyProgress.Stage.IRON)for(var seen:g.resources.values().stream().filter(x->now>=x.at()&&now-x.at()<=400&&mineStone(x.state())&&x.pos().distSqr(origin)<=64)
       .sorted(Comparator.comparingDouble(x->x.pos().distSqr(origin))).limit(12).toList()){
     var foot=seen.pos();var head=foot.above();
     if(!known(w,head)||!mineStone(w.level.getBlockState(head)))continue;
     for(var d:Direction.Plane.HORIZONTAL){
       var entry=foot.relative(d.getOpposite());
       if(g.baseSite!=null&&entry.distSqr(g.baseSite)<36||g.facilityPlan.snapshot().containsValue(entry))continue;
       if(!mineEntryUsable(w,entry)||!walkSight(w,entry)||!mineCellSafe(w,foot,entry)||!mineCellSafe(w,head,entry))continue;
       var plan=new MineSitePlan(resourceCell(entry),d.getStepX(),d.getStepZ());
       String entranceKey=entry.asLong()+":"+d.name();
       if(g.mineEntrances.contains(entranceKey))continue;
       if(plan.cells().stream().anyMatch(c->g.excavatedMineCells.contains(c)||g.mineSupports.contains(c)||siteFenced(interactionSite(w,pos(c)))||!inside(w,pos(c))||g.facilityPlan.snapshot().containsValue(pos(c))||!ledger.free(claim(w,pos(c)))))continue;
       rememberMineEntrance(g,entranceKey);g.mineSite=plan;g.mineProgressAt=now;g.mineServiceRetryAt=now;g.planDirty=true;g.mineSupports.add(resourceCell(entry.below()));g.excavatedMineCells.add(resourceCell(entry));g.excavatedMineCells.add(resourceCell(entry.above()));observeDistrict(w,foot,entry,"minerals",now);
       report(w,"L2_MINE_PLANNED","project="+plan.id()+" entrance="+entry.toShortString()+" sections=3 cells=6");return;
     }
   }
   // No directly recoverable exposed rock. A verified dry surface face offers
   // a lawful entry; unknown geology remains unknown.
   var entries=g.observedMap.stands(now,c->pos(c).distSqr(origin)<=64).stream()
       .map(SettlementSession::pos).sorted(Comparator.comparingDouble(q->q.distSqr(origin)+4.0*(q.getY()-origin.getY()))).limit(16).toList();
   for(var entry:entries){
     if(inBase(w,entry)||!mineEntryUsable(w,entry)||!walkSight(w,entry))continue;
     for(var d:Direction.Plane.HORIZONTAL){
       var face=entry.relative(d).below();
       if(!known(w,face)||!sight(w,face,false)||!plannedTerrainCut(w,face))continue;
        if(!dryMineNeighbors(w,face))continue;
       var surface=w.level.getBlockState(face);
       if(mineOutput(surface,true)==null||!canMine(w,surface))continue;
       // Discard an unsupported first stair before reserving a whole shaft.
       var floor=face.below();
       if(!land(w,floor))continue;
       var fs=w.level.getBlockState(floor);
       if(!fs.isFaceSturdy(w.level,floor,Direction.UP)||!fs.getFluidState().isEmpty()||fs.getBlock() instanceof FallingBlock)continue;
       var plan=new MineSitePlan(resourceCell(entry),d.getStepX(),d.getStepZ(),true);
       String entranceKey=entry.asLong()+":"+d.name()+":stairs";
       if(g.mineEntrances.contains(entranceKey)||plan.cells().stream().anyMatch(c->!plannedTerrainCut(w,pos(c),true)||!ledger.free(claim(w,pos(c)))))continue;
       rememberMineEntrance(g,entranceKey);g.mineSite=plan;g.mineProgressAt=now;g.mineServiceRetryAt=now;g.planDirty=true;g.mineSupports.add(resourceCell(entry.below()));g.excavatedMineCells.add(resourceCell(entry));g.excavatedMineCells.add(resourceCell(entry.above()));
       report(w,"L2_MINE_PLANNED","project="+plan.id()+" entrance="+entry.toShortString()+" mode=descending sections=3 cells="+plan.cells().size()+" geology_unknown=true");return;
     }
   }
 }
 private static boolean plannedMineCell(Worker w,BlockPos p){
   var project=w.group.mineSite;return w.group.excavatedMineCells.contains(resourceCell(p))||w.group.mineSupports.contains(resourceCell(p))||project!=null&&project.reserves(resourceCell(p));
 }
 private static boolean terrainTask(Candidate c){return c!=null&&c.offer().kind()==WorkDirector.Kind.ACQUIRE&&c.offer().target().startsWith("terrain-stock:");}
 private boolean terrainSourceSafe(Worker w,BlockPos p){
   if(p.getY()<w.actor.blockPosition().getY()||!known(w,p)||!land(w,p)||plannedMineCell(w,p)||!resourceSurfaceSafe(w,p)||!reach(w,p,false)||!sight(w,p,false))return false;
   if(inBase(w,p)||farmNear(w,p,1)||farmNear(w,p.above(),1)||baseAccess(w,p,true)||baseAccess(w,p.above(),true))return false;
   if(!known(w,p.above())||!w.level.getBlockState(p.above()).isAir()||!sight(w,p.above(),true))return false;
   if(w.level.getEntities(w.actor,new AABB(p).inflate(.05,1,.05)).stream().anyMatch(e->e instanceof net.minecraft.world.entity.LivingEntity))return false;
   if(move.cutConflicts(w.level,p)||workers.values().stream().anyMatch(x->x.level==w.level&&live(x)&&p.equals(x.actor.blockPosition().below())))return false;
   var state=w.level.getBlockState(p);
   if(MiningResources.terrain(state)==null||!canMine(w,state))return false;
   for(var d:Direction.values()){
     var q=p.relative(d);if(!known(w,q))return false;
     var st=w.level.getBlockState(q);
     if(!st.getFluidState().isEmpty()||st.getBlock() instanceof FallingBlock)return false;
   }
   return true;
 }
 private void terrainOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   if(w.group.cx0||!productionTerrain(w))return;
   int deficit=terrainDeficit(w);if(deficit==0)return;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission!=null&&!mission.goal().key().equals("SUPPLY:terrain")&&mission.goal().purpose()!=Purpose.SURVEY)return;
   int before=out.size();var origin=w.actor.blockPosition();long now=w.level.getGameTime();
   // Only recent shared observations. Never scan unknown blocks for resources.
   for(var fact:w.group.observedMap.localFacts(resourceCell(origin),now,400,3,24,
       k->k.equals("minecraft:grass_block")||k.equals("minecraft:stone")||k.equals("minecraft:deepslate")||SupportMaterialAdvisor.supported(k))){
     var p=pos(fact.cell());if(!known(w,p)||!ledger.free(claim(w,p))||!terrainSourceSafe(w,p))continue;
     var state=w.level.getBlockState(p);if(!id(state).equals(fact.fact().block()))continue;
     var item=MiningResources.terrain(state);if(item==null||!SupportMaterialAdvisor.supported(item))continue;
     var stack=new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item)));
     if(!w.actor.inventory().stage().addItem(stack).isEmpty())continue;
     int ticks=cutCost(w,p,false);if(ticks==Integer.MAX_VALUE)continue;
     int n=out.size();offer(out,w,WorkDirector.Kind.ACQUIRE,"terrain-stock:"+p.toShortString(),p,item,1,70-SupportMaterialAdvisor.preference(item)*3,Math.sqrt(p.distSqr(origin))/5+ticks/40.0,null,null,true);
     if(out.size()>n){var c=out.get(out.size()-1);w.restricted.add(c.offer().identity());w.scopes.computeIfAbsent(c.offer().identity(),k->new HashMap<>()).put("SUPPLY:terrain",1);}
     if(out.size()-before>=4)break;
   }
   for(var c:out)if(c.offer().kind()==WorkDirector.Kind.PICKUP&&c.item()!=null&&SupportMaterialAdvisor.supported(c.item())&&c.drop()!=null){
     var e=w.level.getEntity(c.drop());
     if(e instanceof ItemEntity drop&&drop.getItem().getComponentsPatch().isEmpty())
       w.scopes.computeIfAbsent(c.offer().identity(),k->new HashMap<>()).put("SUPPLY:terrain",Math.min(deficit,c.quantity()));
   }
 }
 private boolean mineTask(Candidate c){return c!=null&&c.offer().kind()==WorkDirector.Kind.ACQUIRE&&c.offer().target().startsWith("mine-project:");}
 /** A stale offer must not authorize a cut in a replacement project, even
  * if the new project happens to propose the same cell. */
 private boolean mineCandidateMatches(MineSitePlan project,Candidate c){
   return project!=null&&mineTask(c)&&c.pos()!=null
       &&c.offer().target().equals("mine-project:"+project.id()+":"+c.pos().toShortString())
       &&project.next().filter(resourceCell(c.pos())::equals).isPresent();
 }
 private boolean mineServiceAvailable(Worker w){
   var project=w.group.mineSite;if(project==null)return false;
   var dest=pos(project.service());
   return workers.values().stream().noneMatch(x->x!=w&&x.group==w.group&&live(x)&&x.task!=null&&x.selected!=null&&
     (mineTask(x.selected)||mineDistrictTrip(x.selected)&&project.id().equals(mineDistrictProject(x.selected))&&dest.equals(districtDestination(x.selected))));
 }
 private void mineOffers(Worker w,List<Candidate> out){
    w.mineOfferGate=null;w.mineOfferDenialDetail="";
   var project=w.group.mineSite;
   if(project==null){w.mineOfferGate="no_project";return;}
   if(project.terminal()){w.mineOfferGate="project_terminal";return;}
   if(w.group.mineralNeed<=0){w.mineOfferGate="no_mineral_need";return;}
   if(!mineServiceAvailable(w)){w.mineOfferGate="mine_service_busy";return;}
   var next=project.next().orElseThrow();var p=pos(next);var service=pos(project.service());
   if(!supports(w,Blocks.STONE.defaultBlockState())){w.mineOfferGate="no_tool";return;}
   if(!known(w,p)){w.mineOfferGate="cell_unknown";return;}
   if(p.distSqr(w.actor.blockPosition())>100){w.mineOfferGate="too_far";return;}
   if(land(w,p)&&mineRouteUsable(w,project)&&walkStand(w,service)&&w.level.getBlockState(p).isAir()&&sight(w,p,true)
       &&MoveSession.mineBodyClear(w.level,p)
       &&(!next.equals(project.sectionStand())||mineEntryUsable(w,p))
       &&workers.values().stream().noneMatch(x->x.group==w.group&&x.selected!=null&&mineTask(x.selected))){
     w.mineOfferGate="air_cell";
     if(project.observedAir(project.id(),next,true)){
       w.group.mineProgressAt=w.level.getGameTime();w.group.mineServiceRetryAt=w.level.getGameTime();w.group.excavatedMineCells.add(next);
       report(w,"MINE_GEOMETRY_OBSERVED","project="+project.id()+" site="+p.toShortString()+" air=true resource_credit=0");
       if(next.equals(project.service()))auditMineRoute(w,project);
     }
     return;
   }
   var actualDenial=mineCellDenial(w,p,service);
   if(actualDenial!=null){
     w.mineOfferGate="cell_unsafe";
     // Snapshot the actual result, not a later reconstruction of its cause.
     w.mineOfferDenialDetail=" n2i=1 actual_denial="+actualDenial+" project="+project.id()
         +" site="+p.toShortString()+" service="+service.toShortString()
         +" progress="+project.progress()+"/"+project.cells().size()+" removed="+project.removed()
         +" surface="+id(w.level.getBlockState(p));
     if(w.actor.blockPosition().equals(service)&&w.level.getGameTime()-w.lastMineBlockedReport>=100){
       w.lastMineBlockedReport=w.level.getGameTime();w.group.mineServiceRetryAt=w.level.getGameTime()+100;
       var audit=mineRouteCheck(w,project);
       // Preserve the legacy diagnostic precedence and its surface recheck.
       // This recheck is distinct from the actual first rejection above.
       String surfaceRecheck="NOT_EVALUATED";
       String reason;
       if(audit.state()!=EngineeringKnowledge.RouteState.USABLE_GEOMETRY)reason="return_"+audit.state();
       else if(!sight(w,p,w.level.getBlockState(p).isAir()))reason="not_visible";
       else{
         var denial=resourceSurfaceDenial(w,p);
         surfaceRecheck=denial==null?"ALLOW":denial;
         if(denial!=null)reason="protected_surface";
         else reason=w.level.getBrightness(LightLayer.BLOCK,service)<8&&w.level.getBrightness(LightLayer.SKY,service)<8?"lighting_needed":"native_geometry_or_material";
       }
       report(w,"MINE_CONDITION_BLOCKED","project="+project.id()+" site="+p.toShortString()+" reason="+reason
           +" route_missing="+audit.missing()+" route_blocked="+audit.blocked()
           +" surface="+id(w.level.getBlockState(p))+" in_base="+inBase(w,p)+" access="+baseAccess(w,p,true)
           +" above_access="+baseAccess(w,p.above(),true)+" own_floor="+p.equals(w.actor.blockPosition().below())
           +" mine_support="+w.group.mineSupports.contains(resourceCell(p))+" excavated="+w.group.excavatedMineCells.contains(resourceCell(p))
           +" above_excavated="+w.group.excavatedMineCells.contains(resourceCell(p.above()))
           +" n2i=1 actual_denial="+actualDenial+" legacy_surface_recheck="+surfaceRecheck
           +" owns_incomplete_column_now="+project.ownsIncompleteColumn(resourceCell(p))
           +" descending="+project.descending()+" service="+service.toShortString()
           +" progress="+project.progress()+"/"+project.cells().size()+" removed="+project.removed()+" credit=0");
      var floor=pos(project.sectionStand()).below();
      if(known(w,floor)){
         var fs=w.level.getBlockState(floor);
         if(!fs.isFaceSturdy(w.level,floor,Direction.UP)||!fs.getFluidState().isEmpty()||fs.getBlock() instanceof FallingBlock){
           project.block();w.group.mineProgressAt=w.level.getGameTime();w.group.planDirty=true;
           report(w,"MINE_PROJECT_TERMINAL","project="+project.id()+" removed="+project.removed()+" geometry_progress="+project.progress()+" reason=unsupported_section_floor route_unverified=true");
         }
       }
     }
     return;
   }
   var state=w.level.getBlockState(p);String item=mineOutput(state,project.descending());
   if(item==null){w.mineOfferGate="no_output";return;}
   w.mineOfferGate="other_mineral_available";
   if(MiningResources.mineral(state)==null&&out.stream().anyMatch(c->c.offer().kind()==WorkDirector.Kind.ACQUIRE
       &&!terrainTask(c)&&!mineTask(c)&&c.pos()!=null&&known(w,c.pos())&&MiningResources.mineral(w.level.getBlockState(c.pos()))!=null
       &&!w.cooldown.containsKey(c.offer().identity())&&w.group.goals.stream().anyMatch(g->mineGoal(w,g)&&allowed(w,g,c,describe(w,c)))))return;
   if(reach(w,p,false)&&EngineeringKnowledge.clearancePlan(new EngineeringKnowledge.CellEvidence(mineSurface(state),true,true,canMine(w,state))).candidates().isEmpty()){w.mineOfferGate="no_clearance";return;}
   var now=w.level.getGameTime();var seen=new Seen(p.immutable(),state,item,now,w.actor.getUUID(),w.interactionGeneration);
   if(MiningResources.mineral(state)!=null)publishResource(w,seen);
   int before=out.size();
   offer(out,w,WorkDirector.Kind.ACQUIRE,"mine-project:"+project.id()+":"+p.toShortString(),p,item,1,112,Math.sqrt(w.actor.blockPosition().distSqr(p))/6,null,null,true);
   if(out.size()>before){
     var scopes=w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),k->new HashMap<>());
     scopes.put("SUPPLY:minerals",1);
     if(technology(w))for(var goal:localOfferGoals(w))if(mineGoal(w,goal))scopes.put(goal.key(),1);
     w.mineOfferGate="offered";
   }else w.mineOfferGate="offer_not_added";
 }
 private void planAccessProject(Worker w){
   var g=w.group;
   if(g.accessProject!=null){
     if(g.accessProject.terminal()&&!g.accessTerminalReported){
       g.accessTerminalReported=true;report(w,"ENGINEERING_TERMINAL","project="+g.accessProject.id()+" accepted="+g.accessProject.accepted()
         +" placed="+g.accessProject.count(EngineeringProject.State.PLACED)+" total="+g.accessProject.entries().size());
     }
     if(g.accessProject.terminal()&&w.level.getGameTime()-g.accessAuditAt>=100){
       var observed=new HashMap<VoxelTerrain.Cell,String>();
       for(var entry:g.accessProject.entries())if(entry.state()==EngineeringProject.State.PLACED){
         var cell=entry.work().cell();var p=new BlockPos(cell.x(),cell.y(),cell.z());
         if(known(w,p)&&p.distSqr(w.actor.blockPosition())<=100&&sight(w,p,w.level.getBlockState(p).isAir()))
           observed.put(cell,id(w.level.getBlockState(p)));
       }
       if(!observed.isEmpty()){
         var audit=g.accessProject.audit(observed);g.accessAuditAt=w.level.getGameTime();
         report(w,"ENGINEERING_RECHECK","project="+g.accessProject.id()+" intact="+audit.intact()+" changed="+audit.changed()+" unknown="+audit.unknown()+" observation_only=true");
       }
     }
     if(!g.accessProject.terminal()||w.level.getGameTime()-g.accessAuditAt<0||
       workers.values().stream().anyMatch(x->x.group==g&&x.selected!=null&&x.selected.offer().target().startsWith("engineering:"+g.accessProject.id()+":")))return;
     rememberProject(w,g.accessProject,EngineeringAssets.Kind.ROAD);
     for(var entry:g.accessProject.entries())if(entry.state()==EngineeringProject.State.PLACED)g.roadHistory.add(entry.work().cell());
     g.accessProject=null;g.accessTerminalReported=false;
   }
   if(w.group.cx0||!g.profile.permits(new Goal(Purpose.INFRASTRUCTURE,"access",1,56,false,1))||w.level.getGameTime()-g.accessPlanAt<40)return;
   g.accessPlanAt=w.level.getGameTime();
   var work=new ArrayList<EngineeringProject.Work>();
   var repairHints=new LinkedHashSet<VoxelTerrain.Cell>();
   long now=w.level.getGameTime();
   for(var notice:g.distress.current(now)){
     var peer=workers.get(notice.actor());
     if(notice.gap()!=null&&peer!=null&&peer.group==g&&live(peer)&&pos(notice.at()).distSqr(peer.actor.blockPosition())<=4
       &&ReturnJourney.needed(resourceCell(peer.home),resourceCell(peer.actor.blockPosition())))repairHints.add(notice.gap());
   }
   for(var asset:g.engineering.snapshot())if(asset.kind()==EngineeringAssets.Kind.ROAD||asset.kind()==EngineeringAssets.Kind.MINE)
     for(var spec:g.engineering.maintenance(asset,now))if(asset.kind()==EngineeringAssets.Kind.ROAD||spec.requirement()==EngineeringAssets.Requirement.STABLE_FLOOR)repairHints.add(spec.cell());
   if(g.baseTemplate!=null)g.baseTemplate.aisle().stream().sorted(Comparator.comparingInt(VoxelTerrain.Cell::x).thenComparingInt(VoxelTerrain.Cell::z))
     .map(c->c.offset(0,-1,0)).forEach(repairHints::add);
   var actual=new TreeMap<String,Integer>();
   for(var peer:workers.values())if(peer.group==g&&live(peer))terrainFree(peer,peer.actor.inventory().stage()).forEach((key,n)->actual.merge(key,n,Integer::sum));
   String material=SupportMaterialAdvisor.materials().stream().filter(k->count(actual,k)>0).findFirst().orElse(null);
   if(material!=null){
     int inspected=0;
     for(var cell:repairHints.stream().sorted(Comparator.comparingDouble(c->pos(c).distSqr(w.actor.blockPosition()))).toList()){
       if(inspected++>=32||work.size()>=Math.min(4,count(actual,material)))break;
       var p=pos(cell);
       var observer=workers.values().stream().filter(x->x.group==g&&live(x)&&x.actor.blockPosition().distSqr(p)<=36&&known(x,p))
         .min(Comparator.comparingDouble(x->x.actor.blockPosition().distSqr(p))).orElse(null);
       if(observer==null||!observer.level.getBlockState(p).isAir()||!sight(observer,p,true)||!gapProjectGeometry(observer,p,material))continue;
       work.add(new EngineeringProject.Work(cell,"minecraft:air",material,material));
     }
   }
   if(!work.isEmpty()){
     g.accessProject=new EngineeringProject(work);g.accessTerminalReported=false;
     report(w,"ENGINEERING_PLANNED","project="+g.accessProject.id()+" kind=access_repair cells="+work.size()+" materials="+g.accessProject.materials()+" traversal_proven=false");return;
   }
   if(g.roadRounds>=4||g.layout==null||g.board.snapshot().isEmpty())return;
   for(var cell:g.layout.access().stream().sorted(Comparator.comparingDouble((VoxelTerrain.Cell c)->ActionEconomics.servicePriority(g.traffic.getOrDefault(pos(c),0),BaseLayoutAdvisor.distance(g.layout.center(),c))).reversed()
     .thenComparingInt(VoxelTerrain.Cell::x).thenComparingInt(VoxelTerrain.Cell::z).thenComparingInt(VoxelTerrain.Cell::y)).toList()){
     if(work.size()>=12)break;
     var p=new BlockPos(cell.x(),cell.y(),cell.z()).below();
     if(g.roadHistory.contains(resourceCell(p))||siteFenced(interactionSite(w,p))||plannedMineCell(w,p)||shelterReserved(w,p.above()))continue;
     if(!land(w,p)||!land(w,p.above())||!walkStand(w,p.above())||!sight(w,p,false)||farmNear(w,p.above(),1))continue;
     var old=w.level.getBlockState(p);
     if(!old.is(Blocks.DIRT)&&!old.is(Blocks.GRASS_BLOCK))continue;
     work.add(new EngineeringProject.Work(resourceCell(p),id(old),"minecraft:cobblestone","minecraft:cobblestone"));
   }
   if(work.size()<2)return;
   g.accessProject=new EngineeringProject(work);g.roadRounds++;
   report(w,"ENGINEERING_PLANNED","project="+g.accessProject.id()+" kind=access cells="+work.size()+" materials="+g.accessProject.materials());
 }
 private static EngineeringProject engineeringProject(Worker w,Goal goal){
   if(goal.purpose()!=Purpose.INFRASTRUCTURE)return null;
   return goal.subject().equals("shelter")?w.group.shelterProject:goal.subject().equals("access")?w.group.accessProject:goal.subject().equals("lighting")?w.group.lightProject:null;
 }
 private static boolean shelterReserved(Worker w,BlockPos p){
   var plan=w.group.shelterPlan;if(plan==null)return false;var cell=resourceCell(p);
   var project=w.group.shelterProject;if(project==null)return false;
   if(project.terminal()&&!project.accepted())return project.entries().stream().anyMatch(e->e.work().cell().equals(cell)&&e.state()!=EngineeringProject.State.INVALIDATED);
   return plan.work().stream().anyMatch(x->x.cell().equals(cell))||
     java.util.stream.Stream.of(plan.service(),plan.entrance(),plan.outside(),plan.table()).anyMatch(q->q.equals(cell)||q.offset(0,1,0).equals(cell));
 }
 private void planShelter(Worker w){
   var g=w.group;if(g.shelterProject!=null||g.layout==null||!g.profile.permits(new Goal(Purpose.INFRASTRUCTURE,"shelter",1,64,false,1)))return;
   if(w.level.getGameTime()-g.shelterPlanAt<100)return;
   g.shelterPlanAt=w.level.getGameTime();
   var actual=new TreeMap<String,Integer>();
   for(var peer:workers.values())if(peer.group==g&&live(peer))
     CraftBackend.plainStock(peer.actor.inventory().stage()).forEach((k,n)->actual.merge(k,n,Integer::sum));
   long now=w.level.getGameTime();
   for(var wh:g.warehouses.values())if(g.stock.fresh(wh.store(),now,STOCK_AGE))
     for(String item:wh.observed().keySet())if(SurvivalEngineering.isShelterMaterial(item))
       actual.merge(item,g.stock.available(wh.store(),item,now,STOCK_AGE),Integer::sum);
   String material=SurvivalEngineering.shelterMaterial(actual);
   if(count(actual,material)==0){
     var index=production.adviceView(w.level);
     if(index==null)return;
     material=index.outputs().stream().filter(SurvivalEngineering::isShelterMaterial)
       .filter(k->index.inputs(k).stream().anyMatch(i->count(actual,i)>0))
       .sorted().findFirst().orElse(null);
     if(material==null)return;
   }
   var table=g.board.site("table").orElse(null);
   var anchors=new ArrayList<BlockPos>();
   if(table!=null&&known(w,table)&&w.level.getBlockState(table).is(Blocks.CRAFTING_TABLE))anchors.add(table);
   g.layout.connected().stream().map(SettlementSession::pos).filter(q->q.distSqr(w.actor.blockPosition())<=64&&walkStand(w,q)&&walkSight(w,q)&&!baseAccess(w,q))
     .sorted(Comparator.comparingDouble(q->q.distSqr(w.actor.blockPosition()))).limit(6).forEach(anchors::add);
   // Preserve the full shelter; use a smaller covered bay only if it does not fit.
   for(boolean compact:new boolean[]{false,true})for(var anchor:anchors)
     for(var plan:compact?WorkshopShelter.coveredBays(resourceCell(anchor),material):EngineeringTemplates.shelters(resourceCell(anchor),material)){
     boolean standalone=!anchor.equals(table);
     var service=pos(plan.service());var entry=pos(plan.entrance());var outside=pos(plan.outside());
     if(!land(w,service)||!land(w,entry)||!land(w,outside)||!walkStand(w,service)||!walkStand(w,entry)||!walkStand(w,outside))continue;
     if(!g.layout.connected().contains(plan.outside())||!standalone&&!g.layout.service().getOrDefault("table",plan.service()).equals(plan.service()))continue;
     if(standalone&&(!land(w,anchor)||!walkStand(w,anchor)||g.facilityPlan.snapshot().containsValue(anchor)||farmNear(w,anchor,1)||plannedMineCell(w,anchor)))continue;
     boolean clear=true;
     for(var cell:plan.work()){
       var q=pos(cell.cell());
       if(!land(w,q)||!inBase(w,q)||!sight(w,q,true)||!w.level.getBlockState(q).isAir()||farmNear(w,q,1)||plannedMineCell(w,q)
           ||g.baseTemplate!=null&&(g.baseTemplate.slots().values().stream().anyMatch(c->c.x()==q.getX()&&c.z()==q.getZ()&&q.getY()>=c.y()&&q.getY()<=c.y()+1)
              ||g.baseTemplate.aisle().contains(resourceCell(q))||g.baseTemplate.aisle().contains(resourceCell(q.below())))
           ||g.facilityPlan.snapshot().containsValue(q)||g.board.snapshot().containsValue(q)
           ||g.layout.access().contains(cell.cell())||g.layout.access().contains(resourceCell(q.below()))
           ||q.getY()==anchor.getY()&&!w.level.getBlockState(q.below()).isFaceSturdy(w.level,q.below(),Direction.UP)){
         clear=false;break;
       }
     }
     if(!clear)continue;
     g.standaloneShelter=standalone;g.shelterPlan=plan;g.shelterProject=new EngineeringProject(plan.work());g.shelterProgressAt=w.level.getGameTime();g.planDirty=true;
     report(w,"SHELTER_PLANNED","project="+g.shelterProject.id()+" anchor="+anchor.toShortString()+" standalone="+standalone+" material="+material+" entrance="+entry.toShortString()+" cells="+plan.work().size()+" compact="+compact);return;
   }
 }
 private boolean shelterGeometry(Worker w,BlockPos p){
   var plan=w.group.shelterPlan;if(plan==null||!land(w,p)||!inBase(w,p)||farmNear(w,p,1)||plannedMineCell(w,p)||w.group.facilityPlan.snapshot().containsValue(p)||w.group.board.snapshot().containsValue(p))return false;
   if((w.group.standaloneShelter?!walkStand(w,pos(plan.table())):w.group.board.site("table").filter(pos(plan.table())::equals).isEmpty())||!walkStand(w,pos(plan.entrance()))||!walkStand(w,pos(plan.service()))||!walkStand(w,pos(plan.outside())))return false;
   if(!known(w,p.below())||w.actor.getBoundingBox().intersects(new AABB(p))||!w.level.getEntities(w.actor,new AABB(p)).isEmpty())return false;
   for(var d:Direction.values()){
     var q=p.relative(d);
     if(known(w,q)&&w.level.getBlockState(q).isFaceSturdy(w.level,q,d.getOpposite()))return true;
   }
   return false;
 }
 private void shelterOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var project=w.group.shelterProject;if(project==null||project.terminal())return;
   String material=project.pending().get(0).material();int held=count(stock,material),offered=0;boolean local=false;
   for(var work:project.pending()){
     var q=pos(work.cell());
     if(!known(w,q)||!sight(w,q,w.level.getBlockState(q).isAir()))continue;
     if(!w.level.getBlockState(q).isAir()){
       if(!ledger.free(claim(w,q)))continue;
       project.block(project.id(),work.cell(),EngineeringProject.State.INVALIDATED);w.group.planDirty=true;continue;
     }
     if(!shelterGeometry(w,q))continue;
     local=true;
     if(held>0&&offered++<4)offer(out,w,WorkDirector.Kind.ROAD,"engineering:"+project.id()+":"+q.toShortString(),q,work.material(),1,103,Math.sqrt(q.distSqr(w.actor.blockPosition()))/6,null,null,true);
   }
   if(!local||held>=4)return;
   int target=project.materialTarget(material,4),missing=target-held;if(missing<=0)return;
   boolean source=false;
   for(var c:out)if(material.equals(c.item())&&!mineTask(c)&&!w.cooldown.containsKey(c.offer().identity())&&
       (c.offer().kind()==WorkDirector.Kind.ACQUIRE||c.offer().kind()==WorkDirector.Kind.PICKUP||c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))){
     if(protectedWithdrawal(w,c))continue;
     w.scopes.computeIfAbsent(c.offer().identity(),x->new HashMap<>()).put("INFRASTRUCTURE:shelter",Math.min(missing,c.quantity()));source=true;
   }
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(!source&&mission!=null&&mission.goal().key().equals("INFRASTRUCTURE:shelter"))requestMaterial(w,mission,Map.of(material,target),stock);
 }
 private boolean lightGeometry(Worker w,BlockPos p){
   return land(w,p)&&known(w,p.below())&&!siteFenced(interactionSite(w,p))&&!farmNear(w,p,1)&&!shelterReserved(w,p)
     &&!plannedMineCell(w,p)&&!baseAccess(w,p,true)&&!w.group.facilityPlan.snapshot().containsValue(p)
     &&!w.group.board.snapshot().containsValue(p)&&!w.actor.getBoundingBox().intersects(new AABB(p))
     &&w.level.getEntities(w.actor,new AABB(p)).isEmpty()&&Blocks.TORCH.defaultBlockState().canSurvive(w.level,p);
 }
 private void planLighting(Worker w){
   var g=w.group;long now=w.level.getGameTime();
   if(!g.profile.permits(new Goal(Purpose.INFRASTRUCTURE,"lighting",1,74,false,1))||now-g.lightPlanAt<100)return;
   g.lightPlanAt=now;
   if(g.lightProject!=null&&!g.lightProject.terminal()){
     if(now-g.lightProgressAt<2400||workers.values().stream().anyMatch(x->x.group==g&&x.selected!=null&&projectLight(x,x.selected)))return;
     for(var e:g.lightProject.pending())g.lightProject.block(g.lightProject.id(),e.cell(),EngineeringProject.State.INVALIDATED);
     g.planDirty=true;report(w,"LIGHTING_OPPORTUNITY_EXPIRED","project="+g.lightProject.id()+" reason=no_verified_placement");
   }
   var anchors=new LinkedHashSet<BlockPos>();
   if(g.mineSite!=null&&(!g.mineSite.terminal()||mineServicePending(w)))anchors.add(pos(g.mineSite.service()));
   if(g.shelterPlan!=null)anchors.add(pos(g.shelterPlan.outside()));
   if(g.layout!=null)g.layout.service().values().stream().map(SettlementSession::pos).limit(8).forEach(anchors::add);
   var cells=new ArrayList<EngineeringProject.Work>();
   for(var anchor:anchors){
     if(!known(w,anchor)||anchor.distSqr(w.actor.blockPosition())>100||!walkSight(w,anchor)||w.level.getBrightness(LightLayer.BLOCK,anchor)>=8)continue;
     var lightSites=new ArrayList<BlockPos>();
     for(var d:Direction.Plane.HORIZONTAL)lightSites.add(anchor.relative(d));
     lightSites.sort(Comparator.comparingInt(q->w.group.engineering.changed(EngineeringAssets.Kind.LIGHT,resourceCell(q),now)?0:1));
     for(var q:lightSites){
       if(!known(w,q)||!w.level.getBlockState(q).isAir()||!sight(w,q,true)||!lightGeometry(w,q))continue;
       if(cells.stream().anyMatch(c->pos(c.cell()).distSqr(q)<16))continue;
       cells.add(new EngineeringProject.Work(resourceCell(q),"minecraft:air","minecraft:torch","minecraft:torch"));break;
     }
     if(cells.size()>=3)break;
   }
   if(cells.isEmpty())return;
   rememberProject(w,g.lightProject,EngineeringAssets.Kind.LIGHT);g.lightProject=new EngineeringProject(cells);g.lightProgressAt=now;g.planDirty=true;
   report(w,"LIGHTING_PLANNED","project="+g.lightProject.id()+" cells="+cells.size()+" daylight_independent=true");
 }
 private boolean projectLight(Worker w,Candidate c){
   return w.group.lightProject!=null&&c.offer().kind()==WorkDirector.Kind.LIGHT&&c.offer().target().startsWith("engineering:"+w.group.lightProject.id()+":");
 }
 private void lightingOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var project=w.group.lightProject;if(project==null||project.terminal())return;
   int held=count(stock,"minecraft:torch");
   boolean local=false;
   for(var work:project.pending()){
     var p=pos(work.cell());
     if(!known(w,p)||!sight(w,p,w.level.getBlockState(p).isAir()))continue;
     if(!w.level.getBlockState(p).isAir()||w.level.getBrightness(LightLayer.BLOCK,p)>=8){
       if(!ledger.free(claim(w,p)))continue;
       project.block(project.id(),work.cell(),EngineeringProject.State.INVALIDATED);w.group.planDirty=true;continue;
     }
     if(!lightGeometry(w,p))continue;
     local=true;
     if(held>0)offer(out,w,WorkDirector.Kind.LIGHT,"engineering:"+project.id()+":"+p.toShortString(),p,"minecraft:torch",1,108,Math.sqrt(p.distSqr(w.actor.blockPosition()))/6,null,null,true);
   }
   if(!local||held>=project.materialTarget("minecraft:torch",2))return;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   for(var c:out)if("minecraft:torch".equals(c.item())&&!protectedWithdrawal(w,c)&&(c.offer().kind()==WorkDirector.Kind.PICKUP||c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:")))
     w.scopes.computeIfAbsent(c.offer().identity(),k->new HashMap<>()).put("INFRASTRUCTURE:lighting",1);
   if(mission!=null&&mission.goal().key().equals("INFRASTRUCTURE:lighting"))
     requestMaterial(w,mission,Map.of("minecraft:torch",Math.max(1,project.materialTarget("minecraft:torch",2))),stock);
 }
 private String lightBuild(Worker w,Candidate c){
   var project=w.group.lightProject;var p=c.pos();var task=w.task;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(project==null||mission==null||!mission.goal().key().equals("INFRASTRUCTURE:lighting")||!projectLight(w,c)||!restrictedScope(w,c,task))return "LIGHTING_STALE";
   var work=project.pending(resourceCell(p)).orElse(null);
   if(work==null||!w.level.getBlockState(p).isAir()||!reach(w,p,true)||!lightGeometry(w,p))return "LIGHTING_STALE";
   var before=w.actor.inventory().stage();var staged=w.actor.inventory().stage();boolean found=false;
   for(int j=0;j<staged.getContainerSize();j++){var st=staged.getItem(j);if(st.is(Items.TORCH)&&st.getComponentsPatch().isEmpty()){st.shrink(1);found=true;break;}}
   if(!found)return "LIGHTING_INPUT_MISSING";
   var result=new RestrictedActorPlacement(w.actor,w.level,p,Blocks.TORCH.defaultBlockState(),w.level.getBlockState(p),w.level.getBlockState(p.below()),before,staged,
     ()->known(w,p)&&known(w,p.below()),()->restrictedScope(w,c,task)&&land(w,p),
     ()->w.level.getBlockState(p).isAir()&&reach(w,p,true),()->lightGeometry(w,p)).place();
   if(result.status()==PlacementInteraction.NativeStatus.UNKNOWN){
     restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "LIGHTING_EFFECT_UNKNOWN";
   }
   if(result.status()!=PlacementInteraction.NativeStatus.APPLIED)return "LIGHTING_DENIED_"+result.reason();
   int debit=count(CraftBackend.plainStock(before),"minecraft:torch")-count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:torch");
   if(!restrictedScope(w,c,task)||!project.observed(project.id(),resourceCell(p),work.expected(),id(w.level.getBlockState(p)),debit)){
     restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "LIGHTING_RECEIPT_UNCONFIRMED";
   }
   w.group.lightProgressAt=w.level.getGameTime();w.group.planDirty=true;w.actor.present(ActionPresentation.PLACE,new ItemStack(Items.TORCH),p,12,true);
   rememberProject(w,project,EngineeringAssets.Kind.LIGHT);
   report(w,"LIGHTING_BLOCK_OBSERVED","project="+project.id()+" site="+p.toShortString()+" debit="+debit+" remaining="+project.pending().size());return "PLACED";
 }
 private boolean gapProjectGeometry(Worker w,BlockPos p,String material){
   if(!SupportMaterialAdvisor.supported(material)||!known(w,p)||!known(w,p.below())||!known(w,p.above())||!known(w,p.above(2))
      ||!land(w,p)||!land(w,p.below())||!land(w,p.above())||!land(w,p.above(2))||siteFenced(interactionSite(w,p))
      ||farmNear(w,p,1)||farmNear(w,p.above(),1)||shelterReserved(w,p)||shelterReserved(w,p.above())
      ||w.group.facilityPlan.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=1)
      ||w.group.board.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=1))return false;
   var state=w.level.getBlockState(p);
   if(!state.isAir()&&!id(state).equals(material)||!stableTerrainFloor(w,p.below(),w.level.getBlockState(p.below()))
      ||!w.level.getBlockState(p.above()).isAir()||!w.level.getBlockState(p.above(2)).isAir())return false;
   if(plannedMineCell(w,p)&&!w.group.mineSupports.contains(resourceCell(p)))return false;
   if(w.level.getEntities(w.actor,new AABB(p).inflate(.02)).stream().anyMatch(e->e instanceof net.minecraft.world.entity.LivingEntity)||w.actor.getBoundingBox().intersects(new AABB(p)))return false;
   for(var d:Direction.values()){
     var q=p.relative(d);if(!known(w,q))return false;
     var st=w.level.getBlockState(q);if(!st.getFluidState().isEmpty()||st.getBlock() instanceof FallingBlock)return false;
   }
   for(var d:Direction.Plane.HORIZONTAL){var q=p.above().relative(d);if(walkStand(w,q)&&walkSight(w,q)&&land(w,q))return true;}
   return false;
 }
 private boolean roadGeometry(Worker w,BlockPos p,EngineeringProject.Work work){
   if(work.expected().equals("minecraft:air"))return gapProjectGeometry(w,p,work.material());
   var g=w.group;
   return g.layout!=null&&g.layout.access().contains(resourceCell(p.above()))&&land(w,p)&&land(w,p.above())&&known(w,p.below())&&!farmNear(w,p.above(),1)
      &&!plannedMineCell(w,p)&&!shelterReserved(w,p.above())&&stand(w,p.above());
 }
 private boolean roadSite(Worker w,BlockPos p,EngineeringProject.Work work,boolean requireReach){
   if(!roadGeometry(w,p,work)||!id(w.level.getBlockState(p)).equals(work.expected()))return false;
   boolean air=work.expected().equals("minecraft:air");
   return requireReach?reach(w,p,air):sight(w,p,air);
 }
 private void engineeringOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var project=w.group.accessProject;if(project==null||project.terminal())return;
   boolean localSite=false;int offered=0;
   for(var work:project.pending()){
     var p=pos(work.cell());boolean air=work.expected().equals("minecraft:air");
     if(!known(w,p)||!sight(w,p,w.level.getBlockState(p).isAir()))continue;
     if(!id(w.level.getBlockState(p)).equals(work.expected())){
       project.block(project.id(),work.cell(),EngineeringProject.State.INVALIDATED);w.group.planDirty=true;
       report(w,"ENGINEERING_INVALIDATED","project="+project.id()+" site="+p.toShortString());continue;
     }
     if(!roadSite(w,p,work,false))continue;
     localSite=true;
     if(count(stock,work.material())>0&&offered++<4)offer(out,w,WorkDirector.Kind.ROAD,"engineering:"+project.id()+":"+p.toShortString(),p,work.material(),1,air?115:98,Math.sqrt(p.distSqr(w.actor.blockPosition()))/6,null,null,true);
   }
   if(!localSite||project.terminal())return;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   for(var entry:project.materials().entrySet()){
     String material=entry.getKey();int demand=Math.min(4,entry.getValue()),held=count(stock,material);
     if(held>=demand)continue;
     if(mission!=null&&mission.goal().key().equals("INFRASTRUCTURE:access")&&out.stream().noneMatch(c->material.equals(c.item())&&!mineTask(c)&&!protectedWithdrawal(w,c)&&!w.cooldown.containsKey(c.offer().identity())&&(c.offer().kind()==WorkDirector.Kind.ACQUIRE||c.offer().kind()==WorkDirector.Kind.PICKUP||c.offer().kind()==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))))
       requestMaterial(w,mission,Map.of(material,demand),stock);
     for(var c:out){
       if(!material.equals(c.item())||mineTask(c)||protectedWithdrawal(w,c)||w.cooldown.containsKey(c.offer().identity()))continue;
       var k=c.offer().kind();
       if(k==WorkDirector.Kind.ACQUIRE||k==WorkDirector.Kind.PICKUP||k==WorkDirector.Kind.HAUL&&c.offer().target().startsWith("take:"))
         w.scopes.computeIfAbsent(c.offer().identity(),x->new HashMap<>()).put("INFRASTRUCTURE:access",Math.min(demand-held,c.quantity()));
     }
   }
 }
 private static boolean inBase(Worker w,BlockPos p){
   var b=w.group.baseSite;
   return b!=null&&BaseSiteAdvisor.inDistrict(new VoxelTerrain.Cell(b.getX(),b.getY(),b.getZ()),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),8);
 }
 /** Keep the shared plaza and observed service approaches clear. No terrain is claimed by advice. */
 private static boolean baseAccess(Worker w,BlockPos p){return baseAccess(w,p,false);}
 private static boolean baseAccess(Worker w,BlockPos p,boolean plannedTable){
   var b=w.group.baseSite;
   if(b!=null&&BaseLayoutAdvisor.central(resourceCell(b),resourceCell(p)))return true;
   if(w.group.layout!=null&&w.group.layout.access().contains(resourceCell(p)))return true;
   if(w.group.baseTemplate!=null&&w.group.baseTemplate.aisle().contains(resourceCell(p))&&w.group.layoutStands.contains(resourceCell(p)))return true;
   if(!plannedTable&&w.group.traffic.getOrDefault(p,0)>=2)return true;
   for(var q:w.group.board.snapshot().values()){
     if(q.equals(p))return true;
     if(Math.abs(q.getY()-p.getY())<=1&&Math.abs(q.getX()-p.getX())+Math.abs(q.getZ()-p.getZ())==1)return true;
   }
   return false;
 }
 private static boolean committedTable(Worker w,BlockPos p){return w.group.facilityPlan.site("table").filter(p::equals).isPresent();}
 private static double facilityScore(Worker w,BlockPos p,String role){
   return facilityScore(w,p,role,null);
 }
 private static double facilityScore(Worker w,BlockPos p,String role,BlockPos replacing){
   boolean fixedTable=w.group.facilityPlan.site(role).filter(p::equals).isPresent();
   if(w.group.baseTemplate!=null&&w.group.baseTemplate.slots().entrySet().stream().anyMatch(e->!e.getKey().equals(role)&&e.getValue().equals(resourceCell(p))))return Double.NEGATIVE_INFINITY;
   if(w.group.baseSite==null||baseAccess(w,p,fixedTable)||!(fixedTable?plannedFacilityCandidate(w,p):placeable(w,p,false))||!(replacing==null?w.group.facilityPlan.allows(role,p):w.group.facilityPlan.allowsReplacement(role,replacing,p))||plannedMineCell(w,p))return Double.NEGATIVE_INFINITY;
   int faces=0;
   for(var d:Direction.Plane.HORIZONTAL)if(walkStand(w,p.relative(d))&&land(w,p.relative(d))&&!farmNear(w,p.relative(d),0))faces++;
   var sites=new HashMap<String,VoxelTerrain.Cell>();
   w.group.board.snapshot().forEach((k,v)->sites.put(k,resourceCell(v)));
   var site=new BaseLayoutAdvisor.Site(resourceCell(p),faces,Math.sqrt(p.distSqr(w.actor.blockPosition())),fixedTable?0:w.group.traffic.getOrDefault(p,0),true);
   var layout=w.group.layout;
   if(layout==null||!layout.connected().contains(resourceCell(p)))return Double.NEGATIVE_INFINITY;
   return BaseLayoutAdvisor.score(resourceCell(w.group.baseSite),site,role,sites,layout.access())
     +SettlementSpaceAdvisor.clustering(layout,role,resourceCell(p))+w.group.districts.facilityBias(role,resourceCell(p))
     +(w.group.baseTemplate!=null&&resourceCell(p).equals(w.group.baseTemplate.slots().get(role))?48:0);
 }
 /** L2: a bounded review across mission leases, not a new action or
  * recovery of an unresolved native effect. Only ordinary storage roles. */
 private boolean reviewPreparedStorageSite(Worker w,SettlementCommitments.Mission m){
   var g=w.group;var goal=m.goal();String role=goal.subject();long now=w.level.getGameTime();
   if(g.cx0||g.cx4||g.cx5||goal.purpose()!=Purpose.FACILITY||!WarehouseNetwork.CATEGORIES.contains(role)
      ||!g.facilitySiteRecovery.eligible(role)||w.task!=null||!live(w)||!currentObjective(w,goal)
      ||!g.profile.permits(goal)||!canBuild(w,role)||!preparedCarrier(w,goal)
      ||g.commitments.current(w.actor.getUUID()).filter(x->x.id().equals(m.id())).isEmpty())return false;
   var old=g.facilityPlan.site(role).orElse(null);
   if(old==null||g.layout==null||now-g.layoutAt>40||old.distSqr(w.actor.blockPosition())>9
      ||g.board.site(role).isPresent()||g.board.reserved(role,now)||g.facilityTasks.current(role).isPresent()
      ||workers.values().stream().anyMatch(peer->peer.group==g&&peer.task!=null&&role.equals(peer.buildRole))
      ||siteFenced(interactionSite(w,old))||!ledger.free(claim(w,old))
      ||!known(w,old)||!land(w,old)||!w.level.getBlockState(old).isAir()||!sight(w,old,true))return false;
   // Do not count a cooldown, task admission conflict or absent local scope
   // as a geometry denial. Require a current failure of an existing
   // storage-offer predicate at this specifically observed unbuilt site.
   String denial;
   if(!known(w,old.above(2)))return false;
   for(var d:Direction.Plane.HORIZONTAL)if(!known(w,old.relative(d)))return false;
   if(!chestClear(w,old))denial="CHEST_NEIGHBOR_CONDITION";
   else if(!w.level.getBlockState(old.above(2)).isAir())denial="CHEST_HEADROOM";
   else if(!Double.isFinite(facilityScore(w,old,role)))denial="FACILITY_SCORE_REJECTED";
   else return false;
   var actor=w.actor.getUUID();var generation=w.interactionGeneration;
   if(g.facilitySiteRecovery.observe(role,old,actor,generation,m.id(),now))
     report(w,"RG2B_SITE_DENIAL","group="+g.id+" role="+role+" site="+siteCsv(old)+" generation="+generation+" mission_ref="+m.id()+" reason="+denial+" absence_observed=true credit=0");
   var review=g.facilitySiteRecovery.beginReview(role,old,actor,generation,m.id(),now).orElse(null);
   if(review==null)return false;
   // No extra map discovery, path search, chunk loading or physical edits.
   // Only nearby, already observed layout candidates; actual reach required.
   var planned=new TreeMap<String,VoxelTerrain.Cell>();
   g.facilityPlan.snapshot().forEach((k,v)->{if(!k.equals(role))planned.put(k,resourceCell(v));});
   var real=facilityCells(g);var plots=farmCells(g);var center=resourceCell(g.baseSite);
   var candidates=g.layout.connected().stream().map(SettlementSession::pos)
     .filter(p->!p.equals(old)&&p.distSqr(w.actor.blockPosition())<=9&&inBase(w,p))
     .sorted(Comparator.comparingDouble((BlockPos p)->p.distSqr(w.actor.blockPosition())).thenComparingLong(BlockPos::asLong))
     .limit(12).toList();
   int expensive=0;
   for(var p:candidates){
     if(!g.facilityPlan.mayRetry(role,p,now)||!g.facilityPlan.allowsReplacement(role,old,p)
        ||siteFenced(interactionSite(w,p))||!ledger.free(claim(w,p))||!placeable(w,p)
        ||!chestClear(w,p)||!known(w,p.above(2))||!w.level.getBlockState(p.above(2)).isAir()
        ||g.facilityPlan.snapshot().entrySet().stream().anyMatch(e->!e.getKey().equals(role)&&WarehouseNetwork.storageRole(e.getKey())
          &&e.getValue().getY()==p.getY()&&Math.abs(e.getValue().getX()-p.getX())+Math.abs(e.getValue().getZ()-p.getZ())<=1)
        ||!Double.isFinite(facilityScore(w,p,role,old)))continue;
     if(expensive++>=3)break;
     var cell=resourceCell(p);
     if(!ProductionDistricts.admitsSlot(center,g.layoutStands,real,planned,plots,role,cell)
        ||!SettlementSpaceAdvisor.admits(g.layout,g.layoutStands,real,plots,role,cell))continue;
     var before=new TreeMap<String,VoxelTerrain.Cell>(real);planned.forEach(before::putIfAbsent);
     var after=new TreeMap<>(before);after.put(role,cell);
     var beforeLayout=SettlementSpaceAdvisor.layout(center,g.layoutStands,before,plots);
     var afterLayout=SettlementSpaceAdvisor.layout(center,g.layoutStands,after,plots);
     if(!afterLayout.service().containsKey(role)||!afterLayout.service().keySet().containsAll(beforeLayout.service().keySet())
        ||afterLayout.access().stream().map(SettlementSession::pos).anyMatch(q->!walkStand(w,q)||!land(w,q)))continue;
     // Compare-and-replace only the plan, not the board, inventory or
     // mission credit. Same server-thread decision, no accepted/inflight effect.
     if(!g.facilityPlan.relocateUnbuilt(role,old,p.immutable(),now,true,
        g.board.site(role).isPresent(),g.board.reserved(role,now),
        siteFenced(interactionSite(w,old))||!ledger.free(claim(w,old)),true))return false;
     g.facilitySiteRecovery.relocated(role);g.planDirty=true;g.preparationsDirty=true;
     report(w,"RG2B_SITE_RELOCATED","group="+g.id+" role="+role+" old="+siteCsv(old)+" new="+siteCsv(p)
       +" generation="+generation+" mission_ref="+m.id()+" witnesses="+review.missions().size()+" first="+review.first()+" last="+review.last()
       +" missions="+String.join(",",review.missions().stream().map(UUID::toString).toList())+" attempt="+review.attempt()+" physical_write=false credit=0");
     return true;
   }
   report(w,"RG2B_SITE_REVIEW_DEFERRED","group="+g.id+" role="+role+" site="+siteCsv(old)+" reason=no_admitted_alternative attempt="+review.attempt()+" physical_write=false credit=0");
   return false;
 }
 private static String siteCsv(BlockPos p){return p.getX()+","+p.getY()+","+p.getZ();}
 /** A registered/uncertain/leased facility must not be silently moved.
  * For an unbuilt non-table site, only current positive evidence of a
  * structural conflict justifies choosing another site. Never clear blocks
  * here, and never infer a conflict from missing visibility or a peer. */
 private String unbuiltFacilityConflict(Worker w,String role,BlockPos p){
   if(baseAccess(w,p,true))return "actual_access_conflict";
   if(!known(w,p.below())||!known(w,p.above()))return null;
   var floor=w.level.getBlockState(p.below());
   if(sight(w,p.below(),floor.isAir())&&(!floor.isFaceSturdy(w.level,p.below(),Direction.UP)
       ||!floor.getFluidState().isEmpty()||floor.is(Blocks.MAGMA_BLOCK)))return "observed_support_changed";
   var head=w.level.getBlockState(p.above());
   if(!head.isAir()&&sight(w,p.above(),false))return "observed_headroom_blocked";
   if(WarehouseNetwork.storageRole(role)){
     for(var d:Direction.Plane.HORIZONTAL){
       var q=p.relative(d);
       if(known(w,q)&&w.level.getBlockState(q).is(Blocks.CHEST)&&sight(w,q,false))return "observed_chest_spacing";
     }
   }
   return null;
 }
 private void planFacilitySlots(Worker w){
   var g=w.group;if(g.baseSite==null||g.layout==null||w.level.getGameTime()-g.facilityPlanAt<40)return;
   g.facilityPlanAt=w.level.getGameTime();
   for(var entry:g.board.snapshot().entrySet()){
     if(g.facilityPlan.assign(entry.getKey(),entry.getValue()))
       g.districts.establish(ProductionDistricts.facilityKind(entry.getKey()),resourceCell(entry.getValue()),w.level.getGameTime());
   }
   for(var old:g.facilityPlan.snapshot().entrySet()){
     String role=old.getKey();var p=old.getValue();
     if(role.equals("table")||g.board.site(role).isPresent()||g.board.reserved(role,w.level.getGameTime())
       ||!known(w,p)||!land(w,p)||!w.level.getBlockState(p).isAir()||!sight(w,p,true)||siteFenced(interactionSite(w,p)))continue;
     String conflict=unbuiltFacilityConflict(w,role,p);
     if(conflict!=null&&g.facilityPlan.releaseUnbuilt(role,p,w.level.getGameTime(),true,false,false)){
       g.planDirty=true;g.preparationsDirty=true;
       report(w,"L2_FACILITY_SITE_RELEASED","role="+role+" site="+p.toShortString()+" reason="+conflict+" physical_write=false");
     }
   }
   // At most one new slot per portfolio update. Plan even before an actor crafts the facility.
   var wanted=g.goals.stream().filter(x->x.purpose()==Purpose.FACILITY&&!g.board.site(x.subject()).isPresent()&&g.facilityPlan.site(x.subject()).isEmpty())
       .sorted(Comparator.comparingInt(Goal::priority).reversed().thenComparing(Goal::subject)).toList();
   if(wanted.isEmpty())return;
   var sites=facilitySites(w);
   var planned=new TreeMap<String,VoxelTerrain.Cell>();g.facilityPlan.snapshot().forEach((role,p)->planned.put(role,resourceCell(p)));
   var real=facilityCells(g);var plots=farmCells(g);
   for(var goal:wanted.stream().limit(2).toList()){
     String role=goal.subject();boolean storage=WarehouseNetwork.storageRole(role);
     long now=w.level.getGameTime();
     var nearbyInputs=g.resources.values().stream()
       .filter(x->now>=x.at()&&now-x.at()<=400&&inside(w,x.pos())
         &&(role.equals("table")||storage?x.state().is(BlockTags.LOGS):role.equals("furnace")&&MiningResources.mineral(x.state())!=null))
       .sorted(Comparator.comparingDouble(x->x.pos().distSqr(g.baseSite))).limit(16).map(x->resourceCell(x.pos())).toList();
     var roleSites=new ArrayList<>(sites);
     if(g.baseTemplate!=null&&g.baseTemplate.slots().containsKey(role)){
       var preferred=pos(g.baseTemplate.slots().get(role));
       if(preferred.distSqr(w.actor.blockPosition())<=100&&placeable(w,preferred,false)&&!roleSites.contains(preferred))roleSites.add(preferred);
     }
     var candidates=roleSites.stream().filter(p->g.facilityPlan.mayRetry(role,p,now)&&!siteFenced(interactionSite(w,p))).filter(p->!storage||chestClear(w,p)&&known(w,p.above(2))&&w.level.getBlockState(p.above(2)).isAir())
       .filter(p->!storage||g.facilityPlan.snapshot().entrySet().stream().noneMatch(e->WarehouseNetwork.storageRole(e.getKey())&&
         Math.abs(e.getValue().getY()-p.getY())==0&&Math.abs(e.getValue().getX()-p.getX())+Math.abs(e.getValue().getZ()-p.getZ())<=1))
       .filter(p->Double.isFinite(facilityScore(w,p,role)))
        .sorted(Comparator.comparingDouble((BlockPos p)->facilityScore(w,p,role)-Math.min(8,nearbyInputs.stream()
          .mapToDouble(c->ExpeditionHints.approachCost(resourceCell(p),c)).min().orElse(0)*0.25))
          .reversed().thenComparingLong(BlockPos::asLong))
        .filter(p->ProductionDistricts.admitsSlot(resourceCell(g.baseSite),g.layoutStands,real,planned,plots,role,resourceCell(p))).limit(4).toList();
     if(candidates.isEmpty()&&role.equals("table"))report(w,"COMMISSIONING_BLOCKED","condition=table_site observed_stands="+g.layoutStands.size()+" connected="+g.layout.connected().size()+" visible_candidates="+roleSites.size()+" credit=0");
     for(var p:candidates){
       if(g.facilityPlan.assign(role,p.immutable())){
         g.districts.establish(ProductionDistricts.facilityKind(role),resourceCell(p),w.level.getGameTime());
         report(w,"L2_FACILITY_SITE","role="+role+" site="+p.toShortString()+" source=portfolio_plan district="+ProductionDistricts.facilityKind(role)
           +" template_slot="+(g.baseTemplate!=null&&resourceCell(p).equals(g.baseTemplate.slots().get(role))));return;
       }
     }
   }
 }
 private List<BlockPos> facilitySites(Worker w){
   if(w.group.baseSite==null||w.group.layout==null)return List.of();
   var center=w.actor.blockPosition();var candidates=new ArrayList<BlockPos>();
   var mapped=w.group.layout.connected().stream().map(c->new BlockPos(c.x(),c.y(),c.z()))
     .filter(p->p.distSqr(center)<=100&&inBase(w,p)&&!baseAccess(w,p,w.group.facilityPlan.snapshot().containsValue(p)))
     .sorted(Comparator.<BlockPos>comparingDouble(p->p.distSqr(center)).thenComparingLong(BlockPos::asLong)).toList();
   for(var p:w.group.facilityPlan.snapshot().values())if(p.distSqr(center)<=100&&inBase(w,p)&&!baseAccess(w,p,true)&&plannedFacilityCandidate(w,p))candidates.add(p);
   if(w.group.board.site("table").isEmpty()&&w.group.facilityPlan.site("table").isEmpty()){
     for(var cell:CommissioningAdvisor.tableSites(resourceCell(w.group.baseSite),w.group.layoutStands).stream().limit(16).toList()){
       var p=pos(cell);
       if(p.distSqr(center)<=100&&inBase(w,p)&&!baseAccess(w,p)&&placeable(w,p,false)&&!candidates.contains(p))candidates.add(p.immutable());
     }
   }
   if(mapped.isEmpty())return List.copyOf(candidates);
   for(int i=0;i<Math.min(24,mapped.size());i++){
     var p=mapped.get(Math.floorMod(w.siteCursor++,mapped.size()));
     if(placeable(w,p,false)&&!candidates.contains(p))candidates.add(p.immutable());
   }
   return List.copyOf(candidates);
 }
 /** Candidate geometry is separate from immediate native collision checks.
  * The existing selected FACILITY action can move its own builder off the
  * effect cell. Other occupants, protection, and the final placement gate
  * retain their original meaning. */
 private static boolean plannedFacilityCandidate(Worker w,BlockPos p){
   return !plannedMineCell(w,p)&&!shelterReserved(w,p)&&!farmNear(w,p,1)
     &&land(w,p)&&sight(w,p,true)&&stand(w,p)
     &&w.level.getEntities(w.actor,new AABB(p)).isEmpty();
 }
 private static boolean placeable(Worker w,BlockPos p){return placeable(w,p,true);}
 private static boolean placeable(Worker w,BlockPos p,boolean requireReach){
   return !plannedMineCell(w,p)&&!shelterReserved(w,p)&&!farmNear(w,p,1)&&land(w,p)&&(requireReach?reach(w,p,true):sight(w,p,true))&&stand(w,p)&&!w.actor.getBoundingBox().intersects(new AABB(p))&&w.level.getEntities(w.actor,new AABB(p)).isEmpty();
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
 /** L3 requests a specific movement; L4 owns native progress. The retained handle
  * prevents a later pickup/retreat or replacement job from supplying this task's receipt. */
 private boolean startMove(Worker w,BlockPos target){
   // Exact stand requests and approach waypoints share the same native MoveSession.
   var request=new ReachAdvisor.Query(resourceCell(w.actor.blockPosition()),resourceCell(target),
       w.actor.getEyePosition().y-w.actor.getY(),3,Set.of(),List.of());
   if(MinecraftKnowledge.reach(ReachAdvisor.EXACT,request).orElseThrow().isEmpty()||!inside(w,target))return false;
   reportProcess(w,w.movementProcess);move.assign(w.actor,target);reportProcess(w,w.movementProcess);w.movementProcess=move.process(w.actor);
   w.movementDestination=w.movementProcess==null?null:target.immutable();
   var project=w.group.mineSite;
   if(w.movementProcess!=null&&project!=null){
     var route=project.completedStands();var process=w.movementProcess;var origin=resourceCell(w.actor.blockPosition());var journey=w.returnJourney;
     var trace=journey!=null?journey.mineTrace(project.id(),route,origin).orElse(null):
       route.size()>=2&&project.service().equals(origin)?new ContinuousRoute.StepTrace(MineSitePlan.MAX_SECTIONS+1):null;
     if(trace!=null)move.observeTraversal(w.actor,process,observed->{
       if(!live(w)||w.group.mineSite!=project||w.movementProcess!=process||w.returnJourney!=journey||!route.equals(project.completedStands())){trace.clear();return;}
       int n=observed.size();if(n<2)return;
       trace.observed(observed.get(n-2),observed.get(n-1));
       if(project.returnTraversed(trace.snapshot())){
         report(w,"MINE_RETURN_TRAVERSED","project="+project.id()+" move="+process.snapshot().id()+" stands="+route.size()+" from="+pos(route.get(route.size()-1)).toShortString()+" to="+pos(route.get(0)).toShortString()+" traversal_proven=true credit=0");
         trace.clear();
       }
     });
   }
   return w.movementProcess!=null;
 }
 private boolean travelTerrainAuthority(Worker w){
   return w.task!=null&&w.selected!=null&&w.support==null&&w.activeAidDependency==null&&w.aid==null&&w.relay==null
     &&!w.group.cx0&&w.actor.onGround()&&!w.actor.isInWater()&&processLive(w)
     &&productionTerrain(w)
     &&!ordinarySurvey(w.selected)&&!escapeTrip(w.selected)&&!mineTask(w.selected)&&!mineDistrictTrip(w.selected);
 }
 private boolean travelEditAuthority(Worker w,WorkDirector.Kind kind){
   return travelTerrainAuthority(w)&&w.intent.permits(kind,w.selected.offer().target(),MissionIntent.Relation.DEPENDENCY,Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN,MissionIntent.Effect.TERRAIN_MODIFICATION));
 }
 private boolean startCombatApproach(Worker w,Mob target){
   w.movementDestination=null;boolean accepted=move.assignApproach(w.actor,target);w.movementProcess=move.process(w.actor);
   return accepted&&w.movementProcess!=null;
 }
 private boolean startRetreat(Worker w){
   w.movementDestination=null;boolean accepted=move.assignRetreat(w.actor);w.movementProcess=move.process(w.actor);
   return accepted&&w.movementProcess!=null;
 }
 private boolean moving(Worker w){
   return w.movementProcess!=null&&w.movementProcess.running()&&move.ownsProcess(w.actor,w.movementProcess);
 }
 private String movementResult(Worker w){
   if(w.movementProcess==null)return "MOVEMENT_NOT_STARTED";
   var result=w.movementProcess.snapshot();
   if(result.state()==CapabilityProcess.State.OBSERVED&&result.detail().equals("ARRIVED")&&w.movementDestination!=null
       &&(!w.actor.onGround()||!w.actor.blockPosition().equals(w.movementDestination)))return "MOVEMENT_POSITION_CHANGED";
   return switch(result.state()){case RUNNING -> "MOVEMENT_HANDLE_LOST";case OBSERVED -> result.confirmed()>0?result.detail():"MOVEMENT_NO_CONFIRMED_EFFECT";case UNCONFIRMED -> "MOVEMENT_UNCONFIRMED "+result.detail();case BLOCKED,CANCELLED -> result.detail().equals("ARRIVED")?"MOVEMENT_NO_CONFIRMED_EFFECT":result.detail();};
 }
 private void startPickup(Worker w,String item,int count,java.util.function.Predicate<ItemEntity> limit){
   var task=w.task;reportProcess(w,w.pickupProcess);pickup.assignScoped(w.actor,item,count,limit);
   pickup.stationLimit(w.actor,p->live(w)&&w.task==task&&task!=null&&ledger.current(w.actor.getUUID()).filter(task::equals).isPresent()&&land(w,p)&&walkStand(w,p));reportProcess(w,w.pickupProcess);w.pickupProcess=pickup.process(w.actor);
 }
 private boolean pickingUp(Worker w){
   return w.pickupProcess!=null&&w.pickupProcess.running()&&pickup.ownsProcess(w.actor,w.pickupProcess);
 }
 private String pickupResult(Worker w){
   if(w.pickupProcess==null)return "PICKUP_NOT_STARTED";
   var result=w.pickupProcess.snapshot();
   return switch(result.state()){
     case RUNNING -> "PICKUP_HANDLE_LOST";
     case UNCONFIRMED -> "PICKUP_EFFECT_UNCONFIRMED "+result.detail();
     case OBSERVED -> result.confirmed()>0?result.detail():"PICKUP_NO_CONFIRMED_EFFECT";
     case CANCELLED,BLOCKED -> "PICKUP_"+result.state()+" "+result.detail();
   };
 }
 private void reportProcess(Worker w,CapabilityProcess process){
   if(process==null||process.running()||w.task==null)return;
   var r=process.snapshot();if(!w.reportedProcesses.add(r.id()))return;
   report(w,"L4_PROCESS_RESULT","id="+r.id()+" capability="+r.capability()+" state="+r.state()+" confirmed="+r.confirmed()+" reason="+r.detail());
 }
 private boolean approach(Worker w,BlockPos target){
   var origin=w.actor.blockPosition();w.routeFrom=null;w.routeTo=null;
   // Same task/target cannot loop through the same approach position indefinitely.
   if(!w.approachTried.containsKey(target)&&w.approachTried.size()>=8)return false;
   var tried=w.approachTried.computeIfAbsent(target.immutable(),k->new HashSet<>());
   if(tried.size()>=8)return false;
   // L0 returns geometric reach candidates, L4 observes and admits actual stands.
   var excluded=tried.stream().map(p->new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ())).collect(java.util.stream.Collectors.toSet());
   boolean facility=w.selected!=null&&w.selected.offer().kind()==WorkDirector.Kind.FACILITY&&Objects.equals(w.selected.pos(),target);
   if(facility)for(var p:facilityEffects(w)){excluded.add(p);excluded.add(p.offset(0,-1,0));}
   var from=new VoxelTerrain.Cell(origin.getX(),origin.getY(),origin.getZ());
   var destination=new VoxelTerrain.Cell(target.getX(),target.getY(),target.getZ());
   var query=new ReachAdvisor.Query(from,destination,w.actor.getEyePosition().y-w.actor.getY(),3.0,excluded,List.of());
   var directQuery=facility?new ReachAdvisor.Query(from,destination,query.eyeHeight(),3,excluded,List.copyOf(facilityEffects(w))):query;
   boolean mineral=w.selected!=null&&w.selected.offer().kind()==WorkDirector.Kind.ACQUIRE&&!mineTask(w.selected)&&!terrainTask(w.selected)
     &&known(w,target)&&MiningResources.mineral(w.level.getBlockState(target))!=null;
   boolean sideFirst=!facility&&w.treeWork!=null&&w.treeWork.preferSideAccess(from,destination)
     &&target.getY()+.5-(origin.getY()+query.eyeHeight())>query.reach();
   if(sideFirst&&approachSupportBase(w,target,origin,tried,query))return true;
   for(var candidate:MinecraftKnowledge.reach(facility?ReachAdvisor.PLACEMENT:ReachAdvisor.DIRECT,directQuery).orElseThrow()){
     var q=pos(candidate.station());
     if((!facility||facilityWaypoint(w,q))&&(!mineral||mineralPose(w,q,target))&&walkStand(w,q)&&walkSight(w,q)&&move.destinationAvailable(w.actor,q)&&MoveSession.supported(origin,q)){
       if(startMove(w,q)){tried.add(q.immutable());reportReach(w,candidate);return true;}
     }
   }
   if(!facility&&!sideFirst&&approachSupportBase(w,target,origin,tried,query))return true;
   // A production/placement/transfer target may be outside direct local
   // reach. Reuse the existing bounded district leg under the same lease,
   // only for a specific admitted destination, not ordinary frontier travel.
   if(w.task!=null&&w.selected!=null&&processLive(w)&&Objects.equals(w.selected.pos(),target)
       &&(Set.of(WorkDirector.Kind.PRODUCE,WorkDirector.Kind.FACILITY,WorkDirector.Kind.HAUL).contains(w.selected.offer().kind())||w.selected.offer().kind()==WorkDirector.Kind.ROAD&&w.selected.offer().target().startsWith("engineering:"))
       &&origin.distSqr(target)>36&&land(w,target)){
     var leg=facility?nextFacilityLeg(w,target,"district-trip:FACILITY:"+w.selected.offer().target()+":"+target.asLong()):nextDistrictLeg(w,target);
     if(leg!=null&&!leg.equals(origin)&&!tried.contains(leg)&&startMove(w,leg)){
       tried.add(leg.immutable());
       report(w,"L3_DEPENDENCY_APPROACH","target="+target.toShortString()+" leg="+leg.toShortString()+" same_task=true");
       return true;
     }
   }
   // A confirmed historical corridor may reach around a corner. Never repeat a no-op.
   if(known(w,target)&&(origin.distSqr(target)>16||!sight(w,target,w.level.getBlockState(target).isAir()))){
     var poses=facility?Set.copyOf(facilityPoses(w,target)):Set.<VoxelTerrain.Cell>of();
     var effects=facility?facilityEffects(w):Set.<VoxelTerrain.Cell>of();
     var path=w.group.travel.route(origin,p->facility?poses.contains(resourceCell(p)):p.distSqr(target)<=4,
       p->inside(w,p)&&(!facility||InteractionPoseAdvisor.clearOfEffects(resourceCell(p),effects)),w.level.getGameTime(),768);
     if(!path.isEmpty()){
       BlockPos leg=null;ReachAdvisor.Candidate chosen=null;
       // Preserve ordered corridor prefix; do not skip an unverified intermediate leg.
       for(var candidate:MinecraftKnowledge.reach(ReachAdvisor.HISTORY,new ReachAdvisor.Query(from,destination,query.eyeHeight(),3,Set.of(),
           path.stream().limit(5).map(SettlementSession::resourceCell).toList())).orElseThrow()){
         var q=pos(candidate.station());
         if((!facility||facilityWaypoint(w,q))&&walkStand(w,q)&&walkSight(w,q)&&move.destinationAvailable(w.actor,q)&&MoveSession.supported(origin,q)){
           if(!q.equals(origin)&&!tried.contains(q)){leg=q;chosen=candidate;}
         }else break;
       }
       if(leg!=null){if(startMove(w,leg)){tried.add(leg.immutable());w.routeFrom=origin.immutable();w.routeTo=path.get(0);reportReach(w,chosen);report(w,"TRAVEL_HINT_USED","waypoint="+leg.toShortString()+" target="+target.toShortString()+" remembered_route="+path.size());return true;}}
       else w.group.travel.failed(origin,path.get(0),w.level.getGameTime());
     }
   }
   var nearby=new ArrayList<VoxelTerrain.Cell>();
   for(int dx=-5;dx<=5;dx+=2)for(int dz=-5;dz<=5;dz+=2)for(int dy=-1;dy<=1;dy++)nearby.add(resourceCell(origin.offset(dx,dy,dz)));
   var local=MinecraftKnowledge.reach(ReachAdvisor.LOCAL,new ReachAdvisor.Query(from,destination,query.eyeHeight(),3,excluded,nearby)).orElseThrow();
   // L4 ranks this finite candidate set, then applies live stand/route admission.
   for(var candidate:local.stream().sorted(Comparator.comparingDouble(c->ReachAdvisor.distance(c.station(),destination))).toList()){
     var q=pos(candidate.station());
     if((!facility||facilityWaypoint(w,q))&&walkStand(w,q)&&move.destinationAvailable(w.actor,q)&&walkSight(w,q)&&MoveSession.supported(origin,q)&&startMove(w,q)){
       tried.add(q.immutable());reportReach(w,candidate);return true;
     }
   }
   report(w,"REACH_BLOCKED","target="+target.toShortString()+" reason=NO_ADMISSIBLE_OBSERVED_STATION tried="+tried.size());
   return false;
 }
 /** Same native-checked support-base search, usable before ordinary direct
  * approach when the worker is directly below a known remaining stem cell. */
 private boolean approachSupportBase(Worker w,BlockPos target,BlockPos origin,Set<BlockPos> tried,ReachAdvisor.Query query){
   if(supportAuthorized(w)&&w.support==null&&target.getY()>origin.getY()){
     int previews=0;
     for(var candidate:MinecraftKnowledge.reach(ReachAdvisor.SUPPORT_BASE,query).orElseThrow()){
       var q=pos(candidate.station());
       if(tried.contains(q)||w.supportTried.contains(q)||!walkStand(w,q)||!walkSight(w,q)||!move.destinationAvailable(w.actor,q)||!MoveSession.supported(origin,q))continue;
       if(previews++>=8)break;
       if(!TemporarySupportSession.feasibleBase(w.actor,w.level,q,target,p->supportLand(w,p),
          p->known(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true),item->supportRetention(w,item)))continue;
       if(startMove(w,q)){tried.add(q.immutable());reportReach(w,candidate);report(w,"SUPPORT_BASE_APPROACH","base="+q.toShortString()+" target="+target.toShortString());return true;}
     }
   }
   return false;
 }
 private void reportReach(Worker w,ReachAdvisor.Candidate c){
   report(w,"REACH_CANDIDATE","mechanism="+c.mechanism()+" station="+pos(c.station()).toShortString()+" target="+pos(c.target()).toShortString()+" estimated_distance="+c.travelCost()+" submitted_move_request=true");
 }
 private boolean supportAuthorized(Worker w){
   return !w.group.cx0&&w.intent!=null&&!w.intent.constraint().forbiddenEffects().contains(MissionIntent.Effect.TEMPORARY_TERRAIN)&&w.task!=null&&w.selected!=null&&w.selected.offer().kind()==WorkDirector.Kind.ACQUIRE
     &&w.activeAidDependency==null&&!mineTask(w.selected)&&processLive(w);
 }
 private static int supportRetention(Worker w,net.minecraft.world.item.Item material){
   var inv=w.actor.inventory().stage();var stack=new ItemStack(material);
   // All SupportMaterialAdvisor materials use the ordinaryReserve branches which
   // already include plannedKeep; do not repeat inventory and recipe evaluation.
   return ordinaryReserve(w,stack,inv);
 }
  /** Emergency/return material use must not be blocked by the furnace recipe reserve;
   * the actual placement still commits a physical debit/receipt and the deficit is recomputed. */
  private static int safetySupportRetention(Worker w,net.minecraft.world.item.Item material){
    var inv=w.actor.inventory().stage();var stack=new ItemStack(material);
    return ordinaryReserve(w,stack,inv,true);
  }
 private boolean supportLand(Worker w,BlockPos p){
   return baseLand(w,p)&&(!inBase(w,p)||!baseAccess(w,p)||TemporarySupportSession.reserved(w.level,p))&&!farmNear(w,p,1)&&ledger.free(claim(w,p))
     &&w.group.board.snapshot().values().stream().noneMatch(q->q.distSqr(p)<=4)
     &&w.group.facilityPlan.snapshot().values().stream().noneMatch(q->q.equals(p)||q.above().equals(p)||q.below().equals(p))
     &&!plannedMineCell(w,p);
 }
 /** Exact existing loose-drop acquisition as a local support dependency. No digging,
  * remote scavenging, general stock generation, or credit to the mining target. */
 private void releaseDependencyDrops(Worker w){
   for(var id:w.dependencyDrops)ledger.releaseDrop(w.task,dropClaim(w,id));
   w.dependencyDrops.clear();
 }
 private boolean prepareLooseSupport(Worker w,BlockPos target,String material,int missing){
   if(missing<1||missing>VerticalAccessAdvisor.MAX_COLUMN||w.supportPreparationAttempted||w.harvestProcess!=null&&!Objects.equals(w.activeResourcePos,target)
     ||!supportAuthorized(w)||!land(w,target))return false;
   var a=w.actor;var task=w.task;
   if(!SupportMaterialAdvisor.supported(material))return false;
   var item=BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(material));
   var trial=a.inventory().stage();
   int fits=missing-trial.addItem(new ItemStack(item,missing)).getCount();
   if(fits<missing)return false;
   var candidates=w.level.getEntitiesOfClass(ItemEntity.class,a.getBoundingBox().inflate(1.5),
     e->e.isAlive()&&!e.hasPickUpDelay()&&a.distanceToSqr(e)<=2.25&&a.hasLineOfSight(e)&&land(w,e.blockPosition())
       &&e.getItem().is(item)&&e.getItem().getComponentsPatch().isEmpty()&&PickupSession.unrestricted(e));
   var caps=new LinkedHashMap<UUID,Integer>();int remaining=missing;
   for(var e:candidates.stream().limit(8).toList()){
     if(remaining<=0)break;
     if(!ledger.free(dropClaim(w,e.getUUID())))continue;
     int n=Math.min(remaining,e.getItem().getCount());if(n>0){caps.put(e.getUUID(),n);remaining-=n;}
   }
   if(remaining>0)return false;
   for(var id:caps.keySet()){
     if(!ledger.reserveDrop(task,dropClaim(w,id))){releaseDependencyDrops(w);return false;}
     w.dependencyDrops.add(id);
   }
   w.supportPreparationAttempted=true;w.supportPrepTarget=target.immutable();w.supportPrepAt=w.level.getGameTime();
   w.supportPrepItem=material;w.supportPrepBefore=count(CraftBackend.plainStock(a.inventory().stage()),material);
   pickup.assignBudgeted(a,material,missing,caps,e->supportAuthorized(w)&&w.task==task&&land(w,target)
     &&land(w,e.blockPosition())&&a.distanceToSqr(e)<=2.25&&e.getItem().getComponentsPatch().isEmpty()&&ledger.ownsDrop(task,dropClaim(w,e.getUUID())));
   w.pickupProcess=pickup.process(a);
   if(w.pickupProcess==null){releaseDependencyDrops(w);return false;}
   w.phase="SUPPORT_PREPARE";report(w,"SUPPORT_PREPARE","target="+target.toShortString()+" item="+material+" requested="+missing+" source=observed_loose_drop");
   return true;
 }
 private boolean tryVertical(Worker w,BlockPos target){
   if(w.support!=null||!supportAuthorized(w)
     ||w.supportTried.size()>=4||w.supportTried.contains(w.actor.blockPosition())||!land(w,target)||!sight(w,target,false))return false;
   if(!freeHand(w))return false;
   var task=w.task;var actor=w.actor;
   var materialAdvice=TemporarySupportSession.advice(actor,w.level,actor.blockPosition(),target,
     p->supportLand(w,p),p->known(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true),item->supportRetention(w,item));
   if(materialAdvice.status()!=SupportMaterialAdvisor.Status.READY){
     if(materialAdvice.status()==SupportMaterialAdvisor.Status.MATERIAL_SHORTAGE)
       for(String material:SupportMaterialAdvisor.materials())
         if(prepareLooseSupport(w,target,material,materialAdvice.missing().getOrDefault(material,0)))return true;
     report(w,"REACH_SUPPORT_BLOCKED","target="+target.toShortString()+" status="+materialAdvice.status()+" required="+materialAdvice.required()+" missing="+materialAdvice.missing());
     w.supportTried.add(actor.blockPosition().immutable());
     return false;
   }
   var instance=TemporarySupportSession.start(actor,w.level,mine,target,
     p->supportLand(w,p),p->known(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true),
     ()->supportAuthorized(w)&&w.task==task&&w.level.getGameTime()-task.issued()<=2400&&land(w,target),
     ()->miningPolicy(w),item->supportRetention(w,item));
   w.supportTried.add(actor.blockPosition().immutable());
   if(instance.isEmpty())return false;
   reportProcess(w,w.movementProcess);move.stop(actor);reportProcess(w,w.movementProcess);w.movementProcess=null;
   w.activeResourcePos=target.immutable();w.support=instance.get();w.phase="SUPPORT_ASCEND";
   report(w,"SUPPORT_PLAN","support_id="+w.support.id()+" target="+target.toShortString()+" base="+w.support.base().toShortString()+" item="+w.support.materialKey()+" debit_budget="+w.support.plannedCount()+" cleanup_budget="+w.support.plannedCount());
   return true;
 }
 private String dropClaim(Worker w,UUID id){return w.level.dimension().location()+":drop:"+id;}
 // Stone-B reads the actual evaluated branch. No additional permission checks or task mutations.
 private void traceRecoveryDrop(Worker w,UUID drop,int observed,String observedItem,String reason){
   if(!StoneFlowTrace.enabled())return;
   try{
     StoneFlowTrace.emit(w.actor,"RECOVERY_DROP","task",w.task.id(),"mining_process",w.miningProcess.snapshot().id(),
       "drop",drop,"quantity",observed,"item",observedItem,"expected_item",w.selected.item(),"reason",reason,
       "admitted_quantity",reason.equals("RECOVERY_ADDED")?w.recovery.pending().getOrDefault(drop,0):0);
   }catch(RuntimeException ex){StoneFlowTrace.error("RECOVERY_DROP",ex);}
 }
 private void observeNewResourceDrops(Worker w){
   if(forestryLive(w)&&!mine.hasDropObservation(w.actor,w.miningProcess))w.group.forestryProjects.uncertain(w.forestryBinding);
   var observed=mine.observedDropQuantities(w.actor,w.miningProcess);
   if(StoneFlowTrace.enabled())try{
     StoneFlowTrace.emit(w.actor,"RECOVERY_SCAN","task",w.task.id(),"mining_process",w.miningProcess.snapshot().id(),
       "expected_item",w.selected.item(),"has_observation",mine.hasDropObservation(w.actor,w.miningProcess),"counts",observed,
       "task_role",mineTask(w.selected)?"MINE_PROJECT":terrainTask(w.selected)?"TERRAIN_STOCK":"ORDINARY_RESOURCE",
       "target",w.selected.offer().target());
   }catch(RuntimeException ex){StoneFlowTrace.error("RECOVERY_SCAN",ex);}
   for(var entry:observed.entrySet()){
     var id=entry.getKey();var entity=w.level.getEntity(id);
     if(!(entity instanceof ItemEntity e)||!e.isAlive()){
       if(forestryLive(w))w.group.forestryProjects.uncertain(w.forestryBinding);
       traceRecoveryDrop(w,id,entry.getValue(),null,"ENTITY_ABSENT");continue;
     }
     var observedItem=item(e.getItem());
     if(!observedItem.equals(w.selected.item())){traceRecoveryDrop(w,id,entry.getValue(),observedItem,"ITEM_MISMATCH");continue;}
     if(forestryLive(w))w.group.forestryProjects.drop(w.forestryBinding,id,entry.getValue(),false);
     if(!e.getItem().getComponentsPatch().isEmpty()){traceRecoveryDrop(w,id,entry.getValue(),observedItem,"COMPONENT_RESTRICTED");continue;}
     if(!baseLand(w,e.blockPosition())){traceRecoveryDrop(w,id,entry.getValue(),observedItem,"LAND_DENIED");continue;}
     if(!PickupSession.unrestricted(e)){traceRecoveryDrop(w,id,entry.getValue(),observedItem,"OWNER_RESTRICTED");continue;}
     if(!ledger.reserveDrop(w.task,dropClaim(w,id))){traceRecoveryDrop(w,id,entry.getValue(),observedItem,"RESERVATION_DENIED");continue;}
     if(w.recovery.add(id,entry.getValue())){
       w.resourceDrops.add(id);traceRecoveryDrop(w,id,entry.getValue(),observedItem,"RECOVERY_ADDED");
     }else traceRecoveryDrop(w,id,entry.getValue(),observedItem,"RECOVERY_NOT_ADDED");
   }
 }
 private void traceRecoveryCandidate(Worker w,UUID id,int pending,int cap,String reason,boolean resume){
   if(!StoneFlowTrace.enabled())return;
   try{
     if(StoneFlowTrace.stoneItem(w.selected.item()))
       StoneFlowTrace.emit(w.actor,"SLICE_CANDIDATE","task",w.task.id(),"item",w.selected.item(),
         "drop",id,"pending",pending,"cap",cap,"reason",reason,"resume",resume);
   }catch(RuntimeException ex){StoneFlowTrace.error("SLICE_CANDIDATE",ex);}
 }
 private void traceRecoverySlice(Worker w,Map<UUID,Integer> caps,boolean resume,CapabilityProcess process,boolean fromReturn){
   if(!StoneFlowTrace.enabled())return;
   try{
     if(StoneFlowTrace.stoneItem(w.selected.item()))
       StoneFlowTrace.emit(w.actor,"RECOVERY_SLICE","task",w.task.id(),"pickup_process",process==null?null:process.snapshot().id(),
         "item",w.selected.item(),"requested",w.resourceQuantity,"allowance",w.recovery.allowance(),"caps",caps,"resume",resume,
         "after_return",fromReturn,"retry_count",w.recoveryRetries,"phase",w.phase);
   }catch(RuntimeException ex){StoneFlowTrace.error("RECOVERY_SLICE",ex);}
 }
 private boolean beginRecoverySlice(Worker w,boolean resume){return beginRecoverySlice(w,resume,false);}
 private boolean beginRecoverySlice(Worker w,boolean resume,boolean fromReturn){
   var caps=new HashMap<UUID,Integer>();int total=0;
   for(var entry:(resume?w.recovery.freshPending():w.recovery.pending()).entrySet()){
     var id=entry.getKey();var entity=w.level.getEntity(id);
     int qty=0;String reason;
     if(!(entity instanceof ItemEntity e)||!e.isAlive())reason="ENTITY_ABSENT";
     else if(!item(e.getItem()).equals(w.selected.item()))reason="ITEM_MISMATCH";
     else if(!land(w,e.blockPosition()))reason="LAND_DENIED";
     else if(!PickupSession.unrestricted(e))reason="OWNER_RESTRICTED";
     else if(!ledger.ownsDrop(w.task,dropClaim(w,id)))reason="RESERVATION_LOST";
     else{
       qty=Math.min(entry.getValue(),e.getItem().getCount());if(qty>0){caps.put(id,qty);total+=qty;}
       reason=qty>0?"CAP_AVAILABLE":"NO_POSITIVE_QUANTITY";
     }
     traceRecoveryCandidate(w,id,entry.getValue(),Math.max(0,qty),reason,resume);
   }
   w.resourceQuantity=Math.min(w.recovery.allowance(),total);
   if(w.resourceQuantity<=0){traceRecoverySlice(w,caps,resume,null,fromReturn);return false;}
   var task=w.task;w.resumeHarvestAfterPickup=resume;
   reportProcess(w,w.pickupProcess);
   pickup.assignBudgeted(w.actor,w.selected.item(),w.resourceQuantity,caps,e->live(w)&&w.task==task&&(w.treeWork==null||processLive(w))&&ledger.ownsDrop(task,dropClaim(w,e.getUUID()))&&land(w,e.blockPosition()));
   pickup.stationLimit(w.actor,station->processLive(w)&&land(w,station)&&walkStand(w,station));
   reportProcess(w,w.pickupProcess);w.pickupProcess=pickup.process(w.actor);
   traceRecoverySlice(w,caps,resume,w.pickupProcess,fromReturn);
   if(w.pickupProcess==null){
     w.resumeHarvestAfterPickup=false;
     report(w,"RESOURCE_RECOVERY_ADMISSION_DENIED","requested="+w.resourceQuantity+" observed_entities="+caps.size());
     return false;
   }
   w.phase="PICKUP";report(w,"RESOURCE_RECOVERY_BEGIN","requested="+w.resourceQuantity+" observed_entities="+caps.size()+" previously_recovered="+w.recovery.recovered()+" resume="+resume);
   return true;
 }
 private void finishRecovered(Worker w,String reason){
   int actual=w.recovery.recovered();
   boolean geometry=w.selected!=null&&mineTask(w.selected)&&w.verifiedMineAdvance&&!reason.contains("UNKNOWN")&&!reason.contains("UNCONFIRMED");
   completeResource(w,actual>0||geometry,actual>0?"PARTIAL_CONFIRMED amount="+actual+" reason="+reason:geometry?"MINE_GEOMETRY_CONFIRMED resource_credit=0 reason="+reason:reason);
 }
 private void collectResourceDrops(Worker w){
   if(!beginRecoverySlice(w,false))finishRecovered(w,"BLOCK_REMOVED_NO_ATTRIBUTABLE_DROP");
 }
 private void completeResource(Worker w,boolean ok,String outcome){
   if(w.supportItem!=null&&!w.supportDebris.isEmpty()){
     var caps=new LinkedHashMap<UUID,Integer>();int count=0;
     for(var id:w.supportDebris){
       var entity=w.level.getEntity(id);
       if(entity instanceof ItemEntity e&&e.isAlive()&&item(e.getItem()).equals(w.supportItem)&&land(w,e.blockPosition())&&PickupSession.unrestricted(e)){
         int n=Math.min(w.supportDropCaps.getOrDefault(id,0),e.getItem().getCount());
         if(n>0&&ledger.reserveDrop(w.task,dropClaim(w,id))){caps.put(id,n);count+=n;}
       }
     }
     if(count>0){
       w.resourceOk=ok;w.resourceOutcome=outcome;
       var task=w.task;pickup.assignBudgeted(w.actor,w.supportItem,count,caps,e->live(w)&&w.task==task&&(w.treeWork==null||processLive(w))&&land(w,e.blockPosition())&&ledger.ownsDrop(task,dropClaim(w,e.getUUID())));
       pickup.stationLimit(w.actor,station->live(w)&&w.task==task&&(w.treeWork==null||processLive(w))&&land(w,station)&&walkStand(w,station));
       w.pickupProcess=pickup.process(w.actor);
       w.phase="SUPPORT_RECLAIM";return;
     }
   }
   finishResourceReturn(w,ok,outcome);
 }
 private boolean returnStand(Worker w,BlockPos p){
   return walkStand(w,p)&&!TemporarySupportSession.foreignColumn(w.level,p,w.actor.getUUID())
     &&!HumanProtection.protectedNear(w.level,p)&&!w.group.context.guarded(contextPos(p));
 }
 private boolean beginReturnMove(Worker w,BlockPos next,int hintSteps){
   var journey=w.returnJourney;var origin=w.actor.blockPosition();
   if(journey==null||!returnStand(w,next)||!walkSight(w,next)||!move.destinationAvailable(w.actor,next)||!MoveSession.supported(origin,next))return false;
   if(!journey.begin(resourceCell(origin),resourceCell(next),c->inside(w,next)))return false;
   if(!startMove(w,next)){journey.rejectPending();return false;}
   w.routeFrom=origin.immutable();w.routeTo=next.immutable();w.phase="RESOURCE_RETURN";
   report(w,"RESOURCE_RETURN_LEG","from="+origin.toShortString()+" to="+next.toShortString()+" leg="+journey.legs()+" hint_steps="+hintSteps);
   return true;
 }
 private boolean returnTerrainAuthority(Worker w,BlockPos next){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return w.returnJourney!=null&&w.task!=null&&w.selected!=null&&
     (w.selected.offer().kind()==WorkDirector.Kind.ACQUIRE||escapeTrip(w.selected))&&w.activeAidDependency==null&&w.facilityIntent==null&&w.support==null&&
     productionTerrain(w)&&m!=null&&(miningMission(m.goal())||m.goal().key().equals("INFRASTRUCTURE:escape"))&&processLive(w)&&
     !w.intent.constraint().forbiddenEffects().contains(MissionIntent.Effect.TEMPORARY_TERRAIN)&&
     w.actor.onGround()&&!w.returnJourney.arrived(resourceCell(w.actor.blockPosition()))&&
     w.returnJourney.available(resourceCell(next))&&land(w,next)&&land(w,next.below());
 }
 private boolean escapeAuthority(Worker w,BlockPos next){
   return w.returnClearanceCount<8&&returnTerrainAuthority(w,next);
 }
 private boolean gapGeometry(Worker w,BlockPos next,BlockState proposed,boolean returning){
   if(returning?(!returnTerrainAuthority(w,next)||!w.intent.permits(WorkDirector.Kind.ROAD,w.selected.offer().target(),MissionIntent.Relation.DEPENDENCY,Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN,MissionIntent.Effect.TERRAIN_MODIFICATION))||w.returnFillCount>=4):(!travelEditAuthority(w,WorkDirector.Kind.ROAD)||w.terrainEdits>=4))return false;
   var p=next.below();var floor=p.below();var from=w.actor.blockPosition();
   if(!known(w,p)||!known(w,floor)||!land(w,p)||!land(w,floor)||siteFenced(interactionSite(w,p))||
      plannedMineCell(w,p)||farmNear(w,p,1)||farmNear(w,next,1)||shelterReserved(w,p)||shelterReserved(w,next)||
      w.group.facilityPlan.snapshot().containsValue(p)||w.group.board.snapshot().containsValue(p))return false;
   var actual=w.level.getBlockState(p);var support=w.level.getBlockState(floor);
   if(!actual.isAir()&&!actual.equals(proposed)||!stableTerrainFloor(w,floor,support))return false;
   if(w.group.accessProject!=null&&w.group.accessProject.pending(resourceCell(p)).isPresent())return false;
   for(var d:Direction.values()){
     var q=p.relative(d);if(!known(w,q))return false;var st=w.level.getBlockState(q);
     if(!st.getFluidState().isEmpty()||st.getBlock() instanceof FallingBlock)return false;
   }
   var a=resourceCell(from);var b=resourceCell(next);
   var e=new HashMap<VoxelTerrain.Cell,TerrainStepAdvisor.CellState>();
   var body=new LinkedHashSet<BlockPos>();body.add(next);body.add(next.above());
   if(a.y()!=b.y())body.add((a.y()<b.y()?from:next).above(2));
   for(var q:body){
     if(!known(w,q)||!land(w,q)||!w.level.getBlockState(q).isAir())return false;
     e.put(resourceCell(q),TerrainStepAdvisor.CellState.AIR);
   }
   e.put(resourceCell(p),TerrainStepAdvisor.CellState.AIR);e.put(resourceCell(floor),TerrainStepAdvisor.CellState.STABLE);
   return TerrainStepAdvisor.step(a,b,e).kind()==TerrainStepAdvisor.Kind.FILL&&
     w.level.getEntities(w.actor,new AABB(p).inflate(.02)).isEmpty()&&!w.actor.getBoundingBox().intersects(new AABB(p));
 }
 private boolean fillReturnGap(Worker w,BlockPos next){return fillTerrainGap(w,next,true);}
 private boolean fillTerrainGap(Worker w,BlockPos next,boolean returning){
   if(returning?(!returnTerrainAuthority(w,next)||!w.intent.permits(WorkDirector.Kind.ROAD,w.selected.offer().target(),MissionIntent.Relation.DEPENDENCY,Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN,MissionIntent.Effect.TERRAIN_MODIFICATION))||w.returnFillCount>=4):(!travelEditAuthority(w,WorkDirector.Kind.ROAD)||w.terrainEdits>=4))return false;
   var p=next.below();if(!known(w,p)||!w.level.getBlockState(p).isAir()||!reach(w,p,true)||!ledger.free(claim(w,p)))return false;
   for(var key:SupportMaterialAdvisor.materials()){
     var item=BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(key));
     if(!(item instanceof net.minecraft.world.item.BlockItem bi))continue;
     var state=bi.getBlock().defaultBlockState();
     if(!TemporarySupportSession.material(state)||!gapGeometry(w,next,state,returning))continue;
     var before=w.actor.inventory().stage();var staged=w.actor.inventory().stage();boolean found=false;
      int retained=(returning||escapeTrip(w.selected))?safetySupportRetention(w,item):supportRetention(w,item);
      if(count(CraftBackend.plainStock(before),key)<=retained)continue;
     for(int i=0;i<staged.getContainerSize();i++){var st=staged.getItem(i);if(st.is(item)&&st.getComponentsPatch().isEmpty()){st.shrink(1);found=true;break;}}
     if(!found||!ledger.extend(w.task,claim(w,p)))continue;
     var task=w.task;var original=w.level.getBlockState(p);
     var rg4Before=TechChainTrace.capture(w.actor);
     var placed=new RestrictedActorPlacement(w.actor,w.level,p,state,original,w.level.getBlockState(p.below()),before,staged,
       ()->known(w,p)&&known(w,p.below())&&known(w,next)&&known(w,next.above()),
       ()->w.task==task&&(returning?returnTerrainAuthority(w,next):travelEditAuthority(w,WorkDirector.Kind.ROAD))&&land(w,p),
       ()->w.level.getBlockState(p).isAir()&&reach(w,p,true),()->gapGeometry(w,next,state,returning)).place();
     ledger.releaseExtra(task,claim(w,p));
     if(workers.get(w.actor.getUUID())!=w||w.task!=task){
       if(placed.status()==PlacementInteraction.NativeStatus.UNKNOWN||placed.status()==PlacementInteraction.NativeStatus.APPLIED)
         restrictedMutationFences.add(interactionSite(w,p));
       return true;
     }
     if(placed.status()==PlacementInteraction.NativeStatus.UNKNOWN){
       restrictedMutationFences.add(interactionSite(w,p));finish(w,false,returning?"RETURN_GAP_EFFECT_UNKNOWN return=BLOCKED":"TERRAIN_GAP_EFFECT_UNKNOWN");return true;
     }
     if(placed.status()!=PlacementInteraction.NativeStatus.APPLIED)return false;
     if(!processLive(w)||!w.level.getBlockState(p).equals(state)||!StorageExecution.same(staged,w.actor.inventory().stage())){
       restrictedMutationFences.add(interactionSite(w,p));finish(w,false,returning?"RETURN_GAP_RECEIPT_UNCONFIRMED return=BLOCKED":"TERRAIN_GAP_RECEIPT_UNCONFIRMED");return true;
     }
     if(TechChainTrace.enabled())TechChainTrace.emit(w.actor,"PLACE",rg4Before,"site",TechChainTrace.site(p),
       "item",key,"block_before",id(original),"block_after",id(w.level.getBlockState(p)),
       "placement_role",returning?"RETURN_GAP":"TERRAIN_GAP","task",task.id().toString(),
       "mission",String.valueOf(w.taskMission));
     if(returning)w.returnFillCount++;else w.terrainEdits++;
     w.group.roadHistory.add(resourceCell(p));
     var assetId=engineeringIdentity(w.group,"terrain-gap",p);var spec=new EngineeringAssets.CellSpec(resourceCell(p),EngineeringAssets.Requirement.BLOCK,id(state));
     w.group.engineering.record(new EngineeringAssets.Asset(assetId,EngineeringAssets.Kind.ROAD,resourceCell(p),w.level.getGameTime(),true,List.of(spec)));
     w.group.engineering.observe(assetId,spec,true,w.level.getGameTime());w.group.observedMap.observe(resourceCell(p),id(state),w.actor.getUUID(),w.level.getGameTime());w.group.planDirty=true;
     w.actor.present(ActionPresentation.PLACE,new ItemStack(item),p,12,true);
     report(w,returning?"RETURN_GAP_FILLED":"TERRAIN_GAP_FILLED","site="+p.toShortString()+" material="+key+" debit=1 traversal_proven=false");
     if(returning){w.returnJourney.repaired(resourceCell(next));if(beginReturnMove(w,next,1))return true;finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");return true;}
     if(beginTerrainStep(w,next))return true;
     finish(w,false,"TERRAIN_FILL_ROUTE_BLOCKED");return true;
   }
   return false;
 }
 private boolean observedTerrainCell(Worker w,BlockPos q,BlockState state){
   if(sight(w,q,state.isAir()))return true;
   long now=w.level.getGameTime();
   return w.group.observedMap.fact(resourceCell(q)).filter(f->now>=f.tick()&&now-f.tick()<=100&&f.block().equals(id(state))).isPresent();
 }
 private TerrainStepAdvisor.Advice terrainAdvice(Worker w,BlockPos next){
   var from=resourceCell(w.actor.blockPosition());var to=resourceCell(next);
   var evidence=new HashMap<VoxelTerrain.Cell,TerrainStepAdvisor.CellState>();
   var floor=to.offset(0,-1,0);var lower=floor.offset(0,-1,0);
   var cells=new LinkedHashSet<VoxelTerrain.Cell>();cells.add(to);cells.add(to.offset(0,1,0));cells.add(floor);cells.add(lower);
   if(from.y()!=to.y())cells.add((from.y()<to.y()?from:to).offset(0,2,0));
   for(var c:cells){
     var q=pos(c);if(!known(w,q)||!land(w,q))continue;
     var state=w.level.getBlockState(q);
     if(!observedTerrainCell(w,q,state))continue;
     var kind=state.isAir()?TerrainStepAdvisor.CellState.AIR:MiningResources.escapeRock(state)?TerrainStepAdvisor.CellState.HAND_BREAK_ROCK:
         MiningResources.excavation(state)&&canMine(w,state)?TerrainStepAdvisor.CellState.CLEARABLE:TerrainStepAdvisor.CellState.OTHER;
     if(c.equals(floor)||c.equals(lower))if(stableTerrainFloor(w,q,state))kind=TerrainStepAdvisor.CellState.STABLE;
     evidence.put(c,kind);
   }
   return TerrainStepAdvisor.step(from,to,evidence);
 }
 private static boolean stableTerrainFloor(Worker w,BlockPos p,BlockState state){
   return state.isFaceSturdy(w.level,p,Direction.UP)&&state.getFluidState().isEmpty()&&!(state.getBlock() instanceof FallingBlock)
     &&!state.hasBlockEntity()&&!state.is(Blocks.FARMLAND)&&!state.is(Blocks.MAGMA_BLOCK)&&!state.is(Blocks.CACTUS)
     &&!state.is(Blocks.CAMPFIRE)&&!state.is(Blocks.SOUL_CAMPFIRE);
 }
 private List<BlockPos> escapeObstacles(Worker w,BlockPos next){
   var advice=terrainAdvice(w,next);
   return advice.kind()==TerrainStepAdvisor.Kind.CLEAR?advice.cells().stream().map(SettlementSession::pos).toList():List.of();
 }
 private int cutCost(Worker w,BlockPos p,boolean emergency){
   if(!known(w,p))return Integer.MAX_VALUE;
   var state=w.level.getBlockState(p);String key=id(state);
   double hardness=state.getDestroySpeed(w.level,p);
   int best=Integer.MAX_VALUE;
   if(!state.requiresCorrectToolForDrops()){
     var estimate=MinecraftKnowledge.estimate(new MiningAdvisor.Evidence(key,hardness,1,true,true));
     if(estimate.status()==MiningAdvisor.Status.SUPPORTED)best=estimate.ticks();
   }
   for(int i=0;i<36;i++){
     var tool=w.actor.inventory().toolAt(i);
     if(tool.isEmpty()||!tool.isDamageableItem()||tool.isEnchanted()||!BuiltInRegistries.ITEM.getKey(tool.getItem()).getNamespace().equals("minecraft")
       ||state.requiresCorrectToolForDrops()&&!tool.isCorrectToolForDrops(state))continue;
     var estimate=MinecraftKnowledge.estimate(new MiningAdvisor.Evidence(key,hardness,Math.max(1,tool.getDestroySpeed(state)),true,true));
     if(estimate.status()==MiningAdvisor.Status.SUPPORTED)best=Math.min(best,estimate.ticks());
   }
   if(best==Integer.MAX_VALUE&&emergency&&MiningResources.escapeRock(state)){
     var estimate=MiningAdvisor.emptyHandGeometry(key,hardness);
     if(estimate.status()==MiningAdvisor.Status.SUPPORTED)best=estimate.ticks();
   }
   return best;
 }
 private List<TerrainRouteAdvisor.Step> terrainAlternatives(Worker w,BlockPos goal,boolean returning){
   var origin=w.actor.blockPosition();var from=resourceCell(origin);var dest=resourceCell(goal);
   var options=new ArrayList<TerrainRouteAdvisor.Step>();
   boolean hasFill=SupportMaterialAdvisor.stock(terrainFree(w,w.actor.inventory().stage()))>0;
   for(var d:Direction.Plane.HORIZONTAL)for(int dy:new int[]{0,1,-1}){
     var q=origin.relative(d).offset(0,dy,0);var cell=resourceCell(q);
     if(TerrainRouteAdvisor.distance(cell,dest,returning)>=TerrainRouteAdvisor.distance(from,dest,returning)
        ||returning&&dy<0||returning&&!w.returnJourney.available(cell)||!returning&&!w.terrainBudget.available(from,cell)
        ||!known(w,q)||!inside(w,q)||!move.destinationAvailable(w.actor,q))continue;
     // Ordinary walk needs no terrain-mutation authority, but native MoveSession still verifies edges.
     if(walkStand(w,q)&&walkSight(w,q)){
       options.add(new TerrainRouteAdvisor.Step(cell,new TerrainStepAdvisor.Advice(TerrainStepAdvisor.Kind.WALK,List.of()),0));continue;
     }
     var advice=terrainAdvice(w,q);
     int cost=switch(advice.kind()){
       case FILL -> hasFill||returning?25:Integer.MAX_VALUE;
       case CLEAR -> {
         long total=0;for(var cut:advice.cells())total+=cutCost(w,pos(cut),returning);
         yield (int)Math.min(Integer.MAX_VALUE,total+10);
       }
       default -> Integer.MAX_VALUE;
     };
     if(cost<Integer.MAX_VALUE)options.add(new TerrainRouteAdvisor.Step(cell,advice,cost));
   }
   return TerrainRouteAdvisor.rank(from,dest,returning,options,Set.of());
 }
 private boolean beginTerrainStep(Worker w,BlockPos next){
   if(!travelTerrainAuthority(w)||!returnStand(w,next)||!walkSight(w,next)||!move.destinationAvailable(w.actor,next)||!startMove(w,next))return false;
   w.terrainNext=next.immutable();w.phase="TERRAIN_STEP";return true;
 }
 private boolean startTerrainFallback(Worker w,BlockPos goal,String resume,boolean exact){
   if(goal==null||!travelTerrainAuthority(w)||w.terrainBudget.exhausted())return false;
   var origin=w.actor.blockPosition();
   for(var plan:terrainAlternatives(w,goal,false)){
     var next=pos(plan.next());
     if(!w.terrainBudget.begin(resourceCell(origin),plan.next()))continue;
     w.terrainGoal=goal.immutable();w.terrainResume=resume;w.terrainExact=exact;w.terrainNext=next;
     boolean started=switch(plan.advice().kind()){
       case WALK -> beginTerrainStep(w,next);
       case FILL -> fillTerrainGap(w,next,false);
       case CLEAR -> startTransitClearance(w,next);
       default -> false;
     };
     if(started){if(w.task!=null)report(w,"TERRAIN_TRANSIT_BEGIN","kind="+plan.advice().kind()+" stand="+next.toShortString()+" goal="+goal.toShortString()+" cost_ticks="+plan.effectTicks()+" attempt="+w.terrainBudget.attempts());return true;}
     if(w.terrainBudget.exhausted())break;
   }
   return false;
 }
 private boolean startTransitClearance(Worker w,BlockPos next){
   if(w.terrainEdits>=4||!travelEditAuthority(w,WorkDirector.Kind.ACQUIRE))return false;
   for(var p:escapeObstacles(w,next)){
     if(!ledger.free(claim(w,p))||!terrainCutSafe(w,p,next,false)||!canMine(w,w.level.getBlockState(p))||!freeHand(w)||!ledger.extend(w.task,claim(w,p)))continue;
     var task=w.task;
     if(!MiningAuthority.grant(w.actor,w.level,p,p)||!mine.assignExcavation(w.actor,p,miningPolicy(w),()->w.task==task&&terrainCutSafe(w,p,next,false))){
       MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));continue;
     }
     w.miningProcess=mine.process(w.actor);
     if(w.miningProcess==null){mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));continue;}
     w.terrainCut=p.immutable();w.terrainNext=next.immutable();w.terrainEdits++;w.phase="TERRAIN_CLEAR";
     report(w,"TERRAIN_CLEAR_BEGIN","site="+p.toShortString()+" next="+next.toShortString()+" stock_credit=0");return true;
   }
   return false;
 }
 private boolean clearanceTargetGeometry(Worker w,BlockPos p,BlockPos next){
   var from=w.actor.blockPosition();
   if(Math.abs(from.getX()-next.getX())+Math.abs(from.getZ()-next.getZ())!=1||Math.abs(from.getY()-next.getY())>1)return false;
   boolean body=p.equals(next)||p.equals(next.above())||from.getY()!=next.getY()&&p.equals((from.getY()<next.getY()?from:next).above(2));
   if(!body||!known(w,p)||!known(w,next.below()))return false;
   var state=w.level.getBlockState(p);var floor=next.below();var fs=w.level.getBlockState(floor);
   return (MiningResources.escapeRock(state)||MiningResources.excavation(state))
     &&(stableTerrainFloor(w,floor,fs)||fs.isAir()&&known(w,floor.below())&&stableTerrainFloor(w,floor.below(),w.level.getBlockState(floor.below())));
 }
 private boolean escapeCutSafe(Worker w,BlockPos p,BlockPos next){return terrainCutSafe(w,p,next,true);}
 private boolean terrainCutSafe(Worker w,BlockPos p,BlockPos next,boolean returning){
   if(!(returning?returnTerrainAuthority(w,next)&&w.intent.permits(WorkDirector.Kind.ACQUIRE,w.selected.offer().target(),MissionIntent.Relation.DEPENDENCY,Set.of(MissionIntent.Effect.TEMPORARY_TERRAIN,MissionIntent.Effect.TERRAIN_MODIFICATION)):travelEditAuthority(w,WorkDirector.Kind.ACQUIRE))||!clearanceTargetGeometry(w,p,next)||!known(w,p)||!reach(w,p,false)||!land(w,p)||siteFenced(interactionSite(w,p))
      ||p.equals(w.actor.blockPosition().below())||p.equals(next.below())||w.group.mineSupports.contains(resourceCell(p))||
      (plannedMineCell(w,p)&&!w.group.excavatedMineCells.contains(resourceCell(p)))||(!returning&&Objects.equals(w.selected.pos(),p))||
      inBase(w,p)||farmNear(w,p,1)||farmNear(w,p.above(),1)||shelterReserved(w,p)||shelterReserved(w,p.above())||
      w.group.roadHistory.contains(resourceCell(p))||baseAccess(w,p,true)||baseAccess(w,p.above(),true)||
      w.group.engineering.intact(EngineeringAssets.Kind.ROAD,resourceCell(p),w.level.getGameTime())||
      w.group.engineering.intact(EngineeringAssets.Kind.SHELTER,resourceCell(p),w.level.getGameTime())||
      w.group.engineering.intact(EngineeringAssets.Kind.LIGHT,resourceCell(p),w.level.getGameTime())||
      w.group.accessProject!=null&&w.group.accessProject.pending(resourceCell(p)).isPresent())return false;
   if(w.group.board.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4)||w.group.facilityPlan.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4))return false;
   if(move.cutConflicts(w.level,p)||workers.values().stream().anyMatch(x->x.level==w.level&&live(x)&&p.equals(x.actor.blockPosition().below())))return false;
   if(w.level.getEntities(w.actor,new AABB(p).inflate(.05,1,.05)).stream().anyMatch(e->e instanceof net.minecraft.world.entity.LivingEntity))return false;
   for(var d:Direction.values()){
     var q=p.relative(d);if(!known(w,q))return false;var st=w.level.getBlockState(q);
     if(!st.getFluidState().isEmpty()||st.getBlock() instanceof FallingBlock)return false;
   }
   return true;
 }
 private boolean startEscapeClearance(Worker w,BlockPos next){
   if(!escapeAuthority(w,next))return false;
   for(var p:escapeObstacles(w,next)){
     if(!ledger.free(claim(w,p))||!escapeCutSafe(w,p,next)||!freeHand(w)||!ledger.extend(w.task,claim(w,p)))continue;
     var task=w.task;
     var state=w.level.getBlockState(p);boolean hand=!canMine(w,state);
     if(hand&&!MiningResources.escapeRock(state)){ledger.releaseExtra(task,claim(w,p));continue;}
     if(!MiningAuthority.grant(w.actor,w.level,p,p)||!(hand?mine.assignEscapeGeometry(w.actor,p,()->w.task==task&&escapeCutSafe(w,p,next)):
          mine.assignExcavation(w.actor,p,miningPolicy(w),()->w.task==task&&escapeCutSafe(w,p,next)))){
       MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));continue;
     }
     w.miningProcess=mine.process(w.actor);
     if(w.miningProcess==null){mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));continue;}
     w.returnClearancePos=p.immutable();w.returnClearanceNext=next.immutable();w.returnClearanceCount++;w.phase="RESOURCE_ESCAPE_CLEAR";
     report(w,"ESCAPE_CLEARANCE_BEGIN","site="+p.toShortString()+" return_next="+next.toShortString()+" mode="+(hand?"empty_hand_no_loot":"normal_clearance")+" attempt="+w.returnClearanceCount);
     return true;
   }
   return false;
 }
 private boolean returnLeg(Worker w){
   var journey=w.returnJourney;var origin=w.actor.blockPosition();
   if(journey==null||journey.expected()!=null)return false;
   // The actual excavated corridor is a stronger return hint than an
   // arbitrary remembered edge. All normal return admission still applies.
   var project=w.group.mineSite;
   if(project!=null){var previous=project.nextReturnStand(resourceCell(origin));
     if(previous.isPresent()&&mineRouteUsable(w,project)&&beginReturnMove(w,pos(previous.get()),1))return true;
   }
   BlockPos blockedNext=null,gapNext=null;
   for(int retry=0;retry<4;retry++){
     var path=w.group.travel.route(origin,p->journey.arrived(resourceCell(p)),
        p->inside(w,p)&&(!p.equals(origin)?journey.available(resourceCell(p)):true),w.level.getGameTime(),768);
     if(path.isEmpty()||path.size()>ReturnJourney.MAX_LEGS-journey.legs())break;
     var next=path.get(0);
     if(beginReturnMove(w,next,path.size()))return true;
     if(gapNext==null&&returnTerrainAuthority(w,next)&&known(w,next.below())&&w.level.getBlockState(next.below()).isAir())gapNext=next;
     if(blockedNext==null&&escapeAuthority(w,next)&&escapeObstacles(w,next).stream().anyMatch(p->escapeCutSafe(w,p,next)))blockedNext=next;
     w.group.travel.failed(origin,next,w.level.getGameTime());
   }
   if(gapNext!=null&&fillReturnGap(w,gapNext)||blockedNext!=null&&startEscapeClearance(w,blockedNext))return true;
   // No usable remembered corridor. L0 ranks freshly sensed adjacent ascent steps.
   if(journey.legs()>=ReturnJourney.MAX_LEGS)return false;
   for(var plan:terrainAlternatives(w,w.home,true)){
     var next=pos(plan.next());
     if(plan.advice().kind()==TerrainStepAdvisor.Kind.WALK&&beginReturnMove(w,next,0))return true;
     if(!returnTerrainAuthority(w,next))continue;
     if(plan.advice().kind()==TerrainStepAdvisor.Kind.FILL){
       if(fillReturnGap(w,next))return true;
       w.distressGap=next.below().immutable();
     }
     if(plan.advice().kind()==TerrainStepAdvisor.Kind.CLEAR&&startEscapeClearance(w,next))return true;
   }
   if(gapNext!=null)w.distressGap=gapNext.below().immutable();
   return false;
 }
 private void finishResourceReturn(Worker w,boolean ok,String outcome){
   var at=w.actor.blockPosition();var anchor=w.home;
   var project=w.group.mineSite;
   if(ok&&w.task!=null&&mineTask(w.selected)&&processLive(w)&&project!=null&&project.completed()
       &&w.selected.offer().target().startsWith("mine-project:"+project.id()+":")&&w.group.mineralNeed>0)
     extendMineSite(w,project,w.level.getGameTime());
   if(w.returnJourney==null&&w.activeAidDependency==null&&w.support==null&&w.task!=null&&w.selected.offer().kind()==WorkDirector.Kind.ACQUIRE
     &&(w.batchRemoved>0||!supports(w,Blocks.STONE.defaultBlockState()))&&live(w)&&w.actor.onGround()&&ReturnJourney.needed(resourceCell(anchor),resourceCell(at))){
     w.returnJourney=new ReturnJourney(resourceCell(anchor),resourceCell(at));w.returnClearanceCount=0;w.returnFillCount=0;w.returnClearancePos=null;w.returnClearanceNext=null;w.resourceOk=ok;w.resourceOutcome=outcome;
     report(w,"RESOURCE_RETURN_BEGIN","anchor="+anchor.toShortString()+" depth="+(anchor.getY()-at.getY())+" recovered="+w.recovery.recovered());
     if(returnLeg(w))return;
     report(w,"RESOURCE_RETURN_RESULT","status=BLOCKED reason=NO_ADMISSIBLE_ROUTE legs=0");
     finish(w,ok,outcome+" return=BLOCKED");return;
   }
   finish(w,ok,outcome);
 }
 private static VoxelTerrain.Cell resourceCell(BlockPos p){return new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ());}
 private boolean processLive(Worker w){
   var m=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return w.task!=null&&live(w)&&ledger.current(w.actor.getUUID()).filter(w.task::equals).isPresent()
     &&m!=null&&m.id().equals(w.taskMission)&&w.intent!=null&&w.intent.mission().equals(m.id())&&w.intent.owns(w.task.id())&&currentObjective(w,m.goal())
     &&(!tableGoal(m.goal())||w.facilityIntent!=null&&w.group.facilityTasks.owns(w.facilityIntent.task(),w.actor.getUUID(),m.id(),w.facilityIntent.site()));
 }
 /** Apply the same surface/plot/facility protection to each step of a batch. */
 private boolean resourceSurfaceSafe(Worker w,BlockPos p){
   return resourceSurfaceDenial(w,p)==null;
 }
 private String resourceSurfaceDenial(Worker w,BlockPos p){
   var project=w.group.mineSite;
   if(project!=null&&project.descending()&&project.next().filter(resourceCell(p)::equals).isPresent()&&known(w,p)
       &&Set.of(EngineeringKnowledge.Surface.SOIL,EngineeringKnowledge.Surface.ROCK,EngineeringKnowledge.Surface.NATURAL_LEAVES).contains(mineSurface(w.level.getBlockState(p))))
     return plannedTerrainCutDenial(w,p,false);
   if(w.group.engineering.intact(EngineeringAssets.Kind.ROAD,resourceCell(p),w.level.getGameTime()))return "SURFACE_ROAD_ASSET";
   if(w.group.engineering.intact(EngineeringAssets.Kind.SHELTER,resourceCell(p),w.level.getGameTime()))return "SURFACE_SHELTER_ASSET";
   if(w.group.engineering.intact(EngineeringAssets.Kind.LIGHT,resourceCell(p),w.level.getGameTime()))return "SURFACE_LIGHT_ASSET";
   if(w.group.mineSupports.contains(resourceCell(p)))return "SURFACE_MINE_SUPPORT";
   if(project!=null&&!project.next().filter(resourceCell(p)::equals).isPresent()&&plannedMineCell(w,p))return "SURFACE_OTHER_PLANNED_MINE_CELL";
   if(w.group.excavatedMineCells.contains(resourceCell(p)))return "SURFACE_EXCAVATED_CELL";
   if(w.group.excavatedMineCells.contains(resourceCell(p.above()))&&
       (w.group.mineSite==null||!w.group.mineSite.next().filter(resourceCell(p)::equals).isPresent()))return "SURFACE_ABOVE_EXCAVATED_NOT_NEXT";
   if(shelterReserved(w,p))return "SURFACE_SHELTER_RESERVED";
   if(shelterReserved(w,p.above()))return "SURFACE_ABOVE_SHELTER_RESERVED";
   if(p.equals(w.actor.blockPosition().below()))return "SURFACE_OWN_FLOOR";
   if(w.group.traffic.containsKey(p.above()))return "SURFACE_ABOVE_TRAFFIC";
   if(farmNear(w,p,0))return "SURFACE_FARM_NEAR";
   if(farmNear(w,p.above(),0))return "SURFACE_ABOVE_FARM_NEAR";
   if(w.group.board.snapshot().values().stream().anyMatch(q->q.equals(p)||q.below().equals(p)))return "SURFACE_BOARD_NEAR";
   if(w.group.facilityPlan.snapshot().values().stream().anyMatch(q->q.equals(p)||q.below().equals(p)))return "SURFACE_FACILITY_NEAR";
   return baseAccess(w,p.above())?"SURFACE_ABOVE_BASE_ACCESS":null;
 }
 /** Project facts are a projection of the single existing settlement owner.
  * Do not submit a second native command or grant through this bridge. */
 private void beginForestryJournal(Worker w,BlockPos base,String item){
   if(w.forestryBinding!=null||!processLive(w))return;
   var state=w.stemStates.get(base);
   if(state==null||!known(w,base)||!sight(w,base,false)||!w.level.getBlockState(base).equals(state))return;
   var journal=w.group.forestryProjects;
   var attachment=journal.attach(w.actor.getUUID(),w.task.id(),w.taskMission,
      w.group.id.toString().replace("-",""),new ForestryWorkJournal.Target(resourceCell(base),claim(w,base),state.toString()),item,w.level.getGameTime());
   if(attachment.isEmpty()){report(w,"FORESTRY_PROJECT_ATTACH_DEFERRED","site="+base.toShortString()+" reason="+(journal.capacityReached()?"JOURNAL_CAPACITY":"STALE_OR_CONFLICTING_EVIDENCE"));return;}
   w.forestryBinding=attachment.get().binding();
   if(attachment.get().resumed()){
     for(var entry:journal.outstandingLogs(w.forestryBinding).entrySet()){
       var id=entry.getKey();
       if(w.level.getEntity(id) instanceof ItemEntity e&&e.isAlive()&&item(e.getItem()).equals(item)&&
         e.getItem().getComponentsPatch().isEmpty()&&baseLand(w,e.blockPosition())&&PickupSession.unrestricted(e)&&
         ledger.reserveDrop(w.task,dropClaim(w,id))){
         if(w.recovery.add(id,Math.min(entry.getValue(),e.getItem().getCount())))w.resourceDrops.add(id);
       }
     }
   }
   report(w,attachment.get().resumed()?"FORESTRY_PROJECT_REATTACHED":"FORESTRY_PROJECT_BEGIN","project="+w.forestryBinding.project()+" task="+w.task.id()+" mission="+w.taskMission+" site="+base.toShortString()+" inherited_drops="+w.recovery.pending().size());
 }
 private boolean forestryBound(Worker w){
   var b=w.forestryBinding;
   return b!=null&&w.task!=null&&b.actor().equals(w.actor.getUUID())&&b.task().equals(w.task.id())&&b.mission().equals(w.taskMission);
 }
 private boolean forestryLive(Worker w){return forestryBound(w)&&processLive(w);}
 /** Settlement only: consumes an already produced receipt, never issues an action.
  * The original task identity is retained until its project journal is closed. */
 private boolean forestryRemoval(Worker w,CapabilityProcess.Snapshot receipt,BlockPos cell,boolean clearance){
   if(!forestryBound(w)||receipt==null||cell==null)return false;
   if(!w.forestryRemovalReceipts.add(receipt.id()))return true;
   boolean air=known(w,cell)&&w.level.getBlockState(cell).isAir();
   boolean recorded=w.group.forestryProjects.removed(w.forestryBinding,receipt,resourceCell(cell),
      w.level.dimension().location()+":"+cell.toShortString(),air,clearance,w.level.getGameTime());
   if(!recorded)w.group.forestryProjects.uncertain(w.forestryBinding);
   else report(w,"FORESTRY_REMOVAL_SETTLED","project="+w.forestryBinding.project()+" receipt="+receipt.id()+" clearance="+clearance+" site="+cell.toShortString());
   return recorded;
 }
 private void forestryPickup(Worker w,boolean support){
   if(!forestryBound(w)||w.pickupProcess==null||w.pickupProcess.running())return;
   var receipt=w.pickupProcess.snapshot();var exact=w.pickupProcess.transferQuantities();
   if(!w.forestryPickupReceipts.add(receipt.id()))return;
   if(exact.values().stream().mapToLong(Integer::longValue).sum()!=receipt.confirmed())w.group.forestryProjects.uncertain(w.forestryBinding);
   else if(!exact.isEmpty()){
     if(!w.group.forestryProjects.pickup(w.forestryBinding,receipt,exact,support,w.level.getGameTime()))w.group.forestryProjects.uncertain(w.forestryBinding);
     else report(w,"FORESTRY_PICKUP_SETTLED","project="+w.forestryBinding.project()+" receipt="+receipt.id()+" support="+support+" quantity="+receipt.confirmed()+" native_state="+receipt.state()+" authority_current="+forestryLive(w));
   }
   if(receipt.state()==CapabilityProcess.State.UNCONFIRMED)w.group.forestryProjects.uncertain(w.forestryBinding);
 }
 /** The native pickup/mining tick precedes settlement.tick. Reconcile the old
  * task's observable receipts before halt() clears the handles, even when
  * the portfolio or player authority has just invalidated further work. */
 private void settleForestryBeforeClose(Worker w){
   if(!forestryBound(w))return;
   var journal=w.group.forestryProjects;var b=w.forestryBinding;
   if(w.phase.equals("PICKUP")||w.phase.equals("SUPPORT_RECLAIM")){
     if(w.pickupProcess!=null&&w.pickupProcess.running()&&pickup.ownsProcess(w.actor,w.pickupProcess))pickup.stop(w.actor);
     if(w.pickupProcess==null||w.pickupProcess.running())journal.uncertain(b);
     else forestryPickup(w,w.phase.equals("SUPPORT_RECLAIM"));
   }
   if(w.phase.equals("MINING")||w.phase.equals("TREE_CLEARANCE")){
     if(w.miningProcess==null){journal.uncertain(b);return;}
     var receipt=w.miningProcess.snapshot();
     if(receipt.state()==CapabilityProcess.State.UNCONFIRMED||receipt.state()==CapabilityProcess.State.RUNNING&&!mine.ownsProcess(w.actor,w.miningProcess)){
       journal.uncertain(b);return;
     }
     if(receipt.state()!=CapabilityProcess.State.OBSERVED||w.forestryRemovalReceipts.contains(receipt.id()))return;
     boolean clearance=w.phase.equals("TREE_CLEARANCE");
     var cell=clearance?w.clearancePos:w.activeResourcePos;
     if(cell==null){journal.uncertain(b);return;}
     if(forestryRemoval(w,receipt,cell,clearance)&&!clearance){
       if(w.treeWork!=null)w.treeWork.removed(resourceCell(cell));
       if(!mine.hasDropObservation(w.actor,w.miningProcess))journal.uncertain(b);
       else for(var entry:mine.observedDropQuantities(w.actor,w.miningProcess).entrySet()){
         var entity=w.level.getEntity(entry.getKey());
         if(!(entity instanceof ItemEntity e)||!e.isAlive()){journal.uncertain(b);continue;}
         if(w.selected!=null&&item(e.getItem()).equals(w.selected.item()))journal.drop(b,entry.getKey(),entry.getValue(),false);
       }
     }
     report(w,"FORESTRY_EFFECT_RECONCILED","project="+b.project()+" receipt="+receipt.id()+" phase="+w.phase+" authority_current="+forestryLive(w));
   }
 }
 private void forestrySupport(Worker w,TemporarySupportSession support){
   if(w.forestryBinding==null||support==null)return;
   var journal=w.group.forestryProjects;var b=w.forestryBinding;
   for(var p:support.confirmedPlaced())journal.supportPlaced(b,support.id()+":"+claim(w,p));
   for(var p:support.confirmedRemoved())journal.supportRemoved(b,support.id()+":"+claim(w,p));
   support.uncertainPosition().ifPresent(p->{journal.supportPlaced(b,support.id()+":"+claim(w,p));journal.uncertain(b);});
   support.debrisQuantities().forEach((id,n)->journal.drop(b,id,n,true));
   if(support.debrisUnknown())journal.uncertain(b);
 }
 private void closeForestryJournal(Worker w,boolean authorized,String reason){
   if(w.forestryBinding==null)return;
   var journal=w.group.forestryProjects;var b=w.forestryBinding;
   forestrySupport(w,w.support);
   if(w.treeWork!=null){
     var remaining=new ArrayList<ForestryWorkJournal.Target>();
     for(var cell:w.treeWork.remaining()){
       var p=pos(cell);var observed=w.stemStates.get(p);
       if(observed!=null)remaining.add(new ForestryWorkJournal.Target(cell,claim(w,p),observed.toString()));
     }
     journal.remember(b,remaining);
   }
   journal.stem(b,w.treeWork);
   if(reason.contains("UNKNOWN")||reason.contains("UNCONFIRMED")||reason.startsWith("EXCEPTION_"))journal.uncertain(b);
   var audit=journal.close(b,authorized,reason,w.level.getGameTime());
   report(w,"FORESTRY_PROJECT_RESULT","project="+audit.project()+" state="+audit.state()+" removed="+audit.logsRemoved()+
     " clearance="+audit.clearanceRemoved()+" collected="+audit.collected()+" drop_debts="+audit.unresolvedDrops()+
     " terrain_debts="+audit.terrainDebts()+" stem_verified="+audit.stemVerified()+" unknown="+audit.unknown()+" reason="+audit.reason());
   w.forestryBinding=null;w.forestryPickupReceipts.clear();w.forestryRemovalReceipts.clear();
 }
 private void refreshStem(Worker w){
   if(w.treeWork==null||!processLive(w))return;
   var tree=w.treeWork;
   for(int n=0;n<=TreeWorkEvidence.MAX_STEM&&!tree.topObserved();n++){
     var p=pos(tree.next());
     if(!known(w,p))break;
     var state=w.level.getBlockState(p);
     if(!sight(w,p,state.isAir()))break;
     if(!state.is(BlockTags.LOGS)){
       tree.observe(resourceCell(p),TreeWorkEvidence.Observation.NON_LOG);break;
     }
     if(!id(state).equals(w.selected.item())||!land(w,p)||!resourceSurfaceSafe(w,p))break;
     if(!tree.observe(resourceCell(p),TreeWorkEvidence.Observation.SAME_LOG))break;
     w.stemStates.put(p.immutable(),state);long observedAt=w.level.getGameTime();
     w.group.forest.canopy(resourceCell(p),id(state),observedAt);
     // The exact newly observed log is also a regular resource fact. A later
     // worker may reobserve it and resume the project through normal admission.
     publishResource(w,new Seen(p.immutable(),state,id(state),observedAt,w.actor.getUUID(),w.interactionGeneration));
   }
   w.stemLength=tree.observed();w.stemRemaining.clear();
   for(var cell:tree.remaining())w.stemRemaining.add(pos(cell));
   if(forestryLive(w)){
     var targets=new ArrayList<ForestryWorkJournal.Target>();
     for(var cell:tree.remaining()){
       var p=pos(cell);var observed=w.stemStates.get(p);
       if(observed!=null)targets.add(new ForestryWorkJournal.Target(cell,claim(w,p),observed.toString()));
     }
     w.group.forestryProjects.remember(w.forestryBinding,targets);
   }
 }
 private BlockPos firstObstruction(Worker w,BlockPos target){
   if(!clipKnown(w,Vec3.atCenterOf(target)))return null;
   var hit=w.level.clip(new ClipContext(w.actor.getEyePosition(),Vec3.atCenterOf(target),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,w.actor));
   return hit.getType()==HitResult.Type.BLOCK&&!hit.getBlockPos().equals(target)&&known(w,hit.getBlockPos())?hit.getBlockPos():null;
 }
 private boolean clearanceSafe(Worker w,BlockPos p,BlockPos target,BlockState expected,boolean inspect){
   if(!supportAuthorized(w)||w.treeWork==null||!known(w,target)
     ||!(inspect?w.treeWork.canInspect(resourceCell(target))&&expected.is(BlockTags.LEAVES)&&targets(w).owns(w.actor.getUUID(),w.task.id(),w.treeWork.base())
         :w.treeWork.remaining().contains(resourceCell(target))&&targets(w).owns(w.actor.getUUID(),w.task.id(),resourceCell(target)))||!land(w,target)||!resourceSurfaceSafe(w,target)
     ||!land(w,p)||siteFenced(interactionSite(w,p))||!resourceSurfaceSafe(w,p)||plannedMineCell(w,p)
     ||expected.is(Blocks.DIRT)&&inBase(w,p)||farmNear(w,p,1)||!MiningResources.clearance(expected)
     ||!w.level.getBlockState(p).equals(expected)||!reach(w,p,false)||!p.equals(firstObstruction(w,target)))return false;
   if(!EngineeringKnowledge.clear(new EngineeringKnowledge.CellEvidence(engineeringSurface(expected),true,true,false)).contains(EngineeringKnowledge.Need.CLEAR))return false;
   if(w.group.board.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4)
     ||w.group.facilityPlan.snapshot().values().stream().anyMatch(q->q.distSqr(p)<=4))return false;
   if(w.level.getEntities(w.actor,new AABB(p).inflate(0.05,1,0.05)).stream().anyMatch(e->e instanceof net.minecraft.world.entity.LivingEntity))return false;
   // Only remove a side/raised dirt protrusion at or above the actor feet.
   // Never excavate a floor, foundation, fluid boundary or overhead load.
   if(expected.is(Blocks.DIRT)){
     if(w.support!=null||p.getY()<w.actor.blockPosition().getY()||p.equals(w.actor.blockPosition())||!known(w,p.above())||!w.level.getBlockState(p.above()).isAir()||!sight(w,p.above(),true))return false;
     for(var d:Direction.values()){
       var q=p.relative(d);if(!known(w,q)||!w.level.getFluidState(q).isEmpty())return false;
     }
   }
   return true;
 }
 private boolean tryClearance(Worker w,BlockPos target,BlockState targetState,String resume){
   boolean inspect="INSPECT".equals(resume);
   if(w.treeWork==null||w.support!=null&&!w.support.readySafe()||!supportAuthorized(w)
       ||!(inspect?w.treeWork.canInspect(resourceCell(target)):targetState!=null&&targetState.is(BlockTags.LOGS)&&w.treeWork.remaining().contains(resourceCell(target))))return false;
   var p=firstObstruction(w,target);if(p==null||!known(w,p))return false;
   var state=w.level.getBlockState(p);
   if(!clearanceSafe(w,p,target,state,inspect)||!ledger.free(claim(w,p))
       ||!(inspect?w.treeWork.tryInspection(resourceCell(p),resourceCell(target)):w.treeWork.tryClearance(resourceCell(p),resourceCell(target))))return false;
   if(!ledger.extend(w.task,claim(w,p)))return false;
   var task=w.task;
   if(!freeHand(w)||!MiningAuthority.grant(w.actor,w.level,p,p)
       ||!mine.assignClearance(w.actor,p,miningPolicy(w),()->w.task==task&&clearanceSafe(w,p,target,state,inspect))){
     MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));return false;
   }
   w.miningProcess=mine.process(w.actor);
   if(w.miningProcess==null){mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());ledger.releaseExtra(task,claim(w,p));return false;}
   w.clearancePos=p.immutable();w.clearanceTarget=target.immutable();w.clearanceExpected=state;w.clearanceTargetExpected=targetState;w.clearanceResume=resume;w.phase="TREE_CLEARANCE";
   report(w,"TREE_CLEARANCE_BEGIN","obstacle="+p.toShortString()+" block="+id(state)+" target="+target.toShortString()+" inspect_unknown="+inspect+" resource_credit=0");
   return true;
 }
 private void resumeClearance(Worker w){
   var target=w.clearanceTarget;var expected=w.clearanceTargetExpected;var resume=w.clearanceResume;
   w.clearancePos=null;w.clearanceTarget=null;w.clearanceExpected=null;w.clearanceTargetExpected=null;w.clearanceResume=null;
   if(!processLive(w)||target==null||resume==null){finish(w,false,"CLEARANCE_AUTHORITY_LOST");return;}
   if(resume.equals("INSPECT")){
     refreshStem(w);
     if(continueResourceProcess(w,target))return;
     finishResource(w,null);return;
   }
   if(expected==null){finish(w,false,"CLEARANCE_TARGET_EVIDENCE_LOST");return;}
   if(!sight(w,target,false)){
     if(tryClearance(w,target,expected,resume))return;
     if(w.support==null&&approach(w,target)){
       w.clearanceTarget=target;w.clearanceTargetExpected=expected;w.clearanceResume=resume;w.phase="TREE_REPOSITION";return;
     }
     finishResource(w,"TREE_CLEARANCE_TARGET_NOT_VISIBLE");return;
   }
   if(!known(w,target)||!w.level.getBlockState(target).equals(expected)||!land(w,target)){
     finishResource(w,"TREE_CLEARANCE_TARGET_CHANGED");return;
   }
   if(resume.equals("START")){w.phase="START";return;}
   w.activeResourcePos=target;w.resourceExpected=expected;
   if(startResourceMining(w,target))return;
   if(w.support!=null){
     if(w.support.extendTo(target,q->known(w,q)&&w.level.getBlockState(q).isAir()&&sight(w,q,true))){w.phase="SUPPORT_ASCEND";return;}
     finishResource(w,"TREE_CLEARANCE_PLATFORM_REACH_BLOCKED");return;
   }
   if(tryVertical(w,target))return;
   if(approach(w,target)){w.phase="RESOURCE_APPROACH";return;}
   finishResource(w,"TREE_CLEARANCE_REACH_BLOCKED");
 }
 private boolean startResourceMining(Worker w,BlockPos p){
   if(!processLive(w)||plannedMineCell(w,p)||!land(w,p)||!resourceSurfaceSafe(w,p)||!reach(w,p,false)||w.resourceExpected==null||!w.level.getBlockState(p).equals(w.resourceExpected))return false;
   if(w.resourceExpected.is(BlockTags.LOGS)&&!targets(w).owns(w.actor.getUUID(),w.task.id(),resourceCell(p)))return false;
   if(MiningResources.mineral(w.resourceExpected)!=null&&!mineralCutSafe(w,p))return false;
   var task=w.task;
   if(!freeHand(w)||!MiningAuthority.grant(w.actor,w.level,p,p))return false;
   if(!mine.assignScoped(w.actor,p,miningPolicy(w),()->w.task==task&&processLive(w)&&w.activeResourcePos!=null&&w.activeResourcePos.equals(p)&&resourceSurfaceSafe(w,p)&&w.resourceExpected!=null
       &&(MiningResources.mineral(w.resourceExpected)==null||mineralCutSafe(w,p))
       &&(!w.resourceExpected.is(BlockTags.LOGS)||targets(w).owns(w.actor.getUUID(),task.id(),resourceCell(p))))){
     MiningAuthority.revoke(w.actor.getUUID());return false;
   }
   w.miningProcess=mine.process(w.actor);if(w.miningProcess==null)return false;
   w.phase="MINING";return true;
 }
 private boolean continueResourceProcess(Worker w,BlockPos last){
   if(w.harvestProcess==null||w.activeAidDependency!=null||!processLive(w)||w.batchRemoved>=(w.treeWork==null?SurvivalDevelopment.resourceLimit(w.stemLength):TreeWorkEvidence.MAX_STEM))return false;
   var itemId=net.minecraft.resources.ResourceLocation.tryParse(w.harvestProcess.item());
   if(itemId==null||!BuiltInRegistries.ITEM.containsKey(itemId)||!w.actor.inventory().stage().addItem(new ItemStack(BuiltInRegistries.ITEM.get(itemId))).isEmpty())return false;
   if(w.recovery.allowance()<=0)return false;
   if(w.support!=null&&!w.support.readySafe())return false;
   if(w.treeWork!=null)refreshStem(w);
   if(w.stemLength>0&&w.stemRemaining.isEmpty()){
     if(w.treeWork!=null&&w.treeWork.canInspect(w.treeWork.next())){
       var next=pos(w.treeWork.next());
       if(tryClearance(w,next,null,"INSPECT"))return true;
       if(w.support==null&&w.forestryInspectionMoves<2&&known(w,next)&&land(w,next)&&approach(w,next)){
         w.forestryInspectionMoves++;w.phase="TREE_INSPECT_APPROACH";
         report(w,"FORESTRY_INSPECT_APPROACH","target="+next.toShortString()+" attempt="+w.forestryInspectionMoves+" unknown_top=true");return true;
       }
     }
     return false;
   }
   var candidates=w.harvestProcess.candidates();
   if(w.stemLength>0)candidates=candidates.stream().filter(c->w.stemRemaining.contains(new BlockPos(c.x(),c.y(),c.z()))).toList();
   var reachableFirst=new ArrayList<VoxelTerrain.Cell>();var deferred=new ArrayList<VoxelTerrain.Cell>();
   for(var cell:candidates){
     var pos=new BlockPos(cell.x(),cell.y(),cell.z());
     if(known(w,pos)&&reach(w,pos,false))reachableFirst.add(cell);else deferred.add(cell);
   }
   reachableFirst.addAll(deferred);
   for(var c:reachableFirst){
     var p=new BlockPos(c.x(),c.y(),c.z());
     if(!land(w,p)||!ledger.free(claim(w,p))||!resourceSurfaceSafe(w,p)||plannedMineCell(w,p)||!targets(w).retryResource(resourceCell(p),w.level.getGameTime()))continue;
     boolean visible=sight(w,p,false);
     if(!visible){
       // Exact previously observed stem cell, not an inferred hidden log.
       if(w.treeWork!=null&&w.stemRemaining.contains(p)&&w.resourceExpected!=null&&w.resourceExpected.is(BlockTags.LOGS)
           &&targets(w).extend(w.actor.getUUID(),w.task.id(),c,w.level.getGameTime())
           &&w.harvestProcess.attempt(c)&&ledger.extend(w.task,claim(w,p))){
         // Same species state is re-read only after exposure; use prior observed
         // state when available, otherwise require the original known state.
         var expected=w.stemStates.get(p);
         if(tryClearance(w,p,expected,"CONTINUE"))return true;
         ledger.releaseExtra(w.task,claim(w,p));
       }
       continue;
     }
     var state=w.level.getBlockState(p);
     if(w.treeWork!=null&&!state.equals(w.stemStates.get(p)))continue;
     if(!canMine(w,state)||!Objects.equals(resource(w,p,state),w.harvestProcess.item()))continue;
     if(MiningResources.mineral(state)!=null&&!mineralReady(w,p))continue;
     boolean reachable=reach(w,p,false);
     boolean elevated=!reachable&&w.support!=null&&p.getY()>w.actor.blockPosition().getY();
     if(!reachable&&!elevated&&(w.support!=null||w.batchMoves>=2))continue;
     if(state.is(BlockTags.LOGS)&&!targets(w).extend(w.actor.getUUID(),w.task.id(),c,w.level.getGameTime()))continue;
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
   if(w.stemLength>0)report(w,"FOREST_STEM_RESULT","initial="+w.stemLength+" removed="+w.batchRemoved+" remaining_observed_targets="+w.stemRemaining.size()+" complete="+(w.treeWork!=null?w.treeWork.complete():w.stemRemaining.isEmpty())+" reason="+(failure==null?"batch_boundary":failure));
   if(w.support!=null&&w.support.state()==TemporarySupportSession.State.READY){
     if(w.support.beginDescent()){
       w.afterSupport=failure;w.phase="SUPPORT_DESCEND";return;
     }
     finish(w,false,"SUPPORT_DESCENT_UNAVAILABLE");return;
   }
   if(failure!=null&&w.batchRemoved==0)completeResource(w,false,failure);
   else {if(failure!=null)report(w,"RESOURCE_BATCH_PARTIAL","removed="+w.batchRemoved+" final_reason="+failure);collectResourceDrops(w);}
 }
 private void recordCombatTerminal(Worker w){
   if(w.task==null||w.selected==null||w.selected.offer().kind()!=WorkDirector.Kind.DEFEND||!w.phase.equals("COMBAT"))return;
   if(combat.busy(w.actor))combat.stop(w.actor);
   report(w,"COMBAT_REPORT",combat.evidenceStatus(w.actor)+" status="+combat.status(w.actor));
   var ranged=combat.rangedReport(w.actor);if(ranged!=null)report(w,"RANGED_REPORT",ranged);
 }
 private void finish(Worker w,boolean ok,String outcome){
   if(w.recoveryAfterReturn){
     w.recoveryAfterReturn=false;
     if(w.task!=null&&w.selected!=null&&w.actor.onGround()&&processLive(w)&&land(w,w.actor.blockPosition())&&walkStand(w,w.actor.blockPosition())&&beginRecoverySlice(w,false,true)){
       report(w,"RESOURCE_RECOVERY_RETRY","remaining_identities="+w.recovery.pending().size());return;
     }
   }
   boolean forestryAuthority=forestryLive(w);
   settleForestryBeforeClose(w);
   var finishedKind=w.selected==null?null:w.selected.offer().kind();
   if(w.terrainCut!=null&&w.miningProcess!=null&&w.miningProcess.snapshot().state()==CapabilityProcess.State.UNCONFIRMED)restrictedMutationFences.add(interactionSite(w,w.terrainCut));
   if(w.returnJourney!=null&&outcome.contains("return=BLOCKED")&&live(w)&&!outcome.contains("UNKNOWN")&&!outcome.contains("UNCONFIRMED")){
     w.group.distress.report(new TerrainDistress.Notice(w.actor.getUUID(),resourceCell(w.actor.blockPosition()),resourceCell(w.home),w.distressGap==null||w.distressGap.distSqr(w.actor.blockPosition())>5?null:resourceCell(w.distressGap),w.level.getGameTime()));
     w.group.planDirty=true;report(w,"TERRAIN_DISTRESS","at="+w.actor.blockPosition().toShortString()+" gap="+w.distressGap+" rescue_authorized=false");
   }
   if(outcome.contains("return=ARRIVED")){w.group.distress.clear(w.actor.getUUID());w.group.planDirty=true;}
   w.terrainBudget.reset();w.terrainEdits=0;w.terrainGoal=null;w.terrainNext=null;w.terrainCut=null;w.terrainResume=null;w.terrainExact=false;w.distressGap=null;
   accountEngineeringCost(w,ok,outcome);rememberTravelExperience(w,ok,outcome);w.experienceKey=null;
   if(w.returnClearancePos!=null&&w.phase.equals("RESOURCE_ESCAPE_CLEAR")&&w.miningProcess!=null&&w.miningProcess.snapshot().state()==CapabilityProcess.State.UNCONFIRMED)
     restrictedMutationFences.add(interactionSite(w,w.returnClearancePos));
   w.returnClearancePos=null;w.returnClearanceNext=null;
   if(w.selected!=null&&directedTrip(w.selected)&&!outcome.startsWith("PREEMPTED_BY_")&&!outcome.contains("AUTHORITY")&&!outcome.contains("UNKNOWN")&&!outcome.contains("UNCONFIRMED")){
     String lead=leadIdentity(w.selected);
     boolean deferred=w.directedWork.observe(lead,w.level.getGameTime(),w.verifiedApproach);
     if(deferred)report(w,"DIRECTED_LEAD_DEFERRED","lead="+lead+" ticks=200 reason="+outcome+" credit=0");
   }
   if(!ok&&finishedKind==WorkDirector.Kind.FACILITY&&w.selected.pos()!=null&&(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_")))
     restrictedMutationFences.add(interactionSite(w,w.selected.pos()));
   if(!ok&&finishedKind==WorkDirector.Kind.FACILITY&&w.buildRole!=null&&!w.buildRole.equals("table")&&
     Set.of("BASE_ACCESS_RESERVED","BASE_LAYOUT_CHANGED","BASE_SERVICE_DISCONNECTED","PLANNED_SERVICE_DISCONNECTED","CHEST_SPACING","SUPPORT_INVALID","PLACEMENT_STALE").contains(outcome)){
     var p=w.selected.pos();
     if(known(w,p)&&land(w,p)&&w.level.getBlockState(p).isAir()&&sight(w,p,true)&&!siteFenced(interactionSite(w,p))&&
        (Set.of("BASE_ACCESS_RESERVED","BASE_SERVICE_DISCONNECTED","PLANNED_SERVICE_DISCONNECTED").contains(outcome)||unbuiltFacilityConflict(w,w.buildRole,p)!=null)&&
        w.group.facilityPlan.releaseUnbuilt(w.buildRole,p,w.level.getGameTime(),true,w.group.board.site(w.buildRole).isPresent(),false)){
       w.group.planDirty=true;w.group.preparationsDirty=true;report(w,"L2_FACILITY_SITE_RELEASED","role="+w.buildRole+" site="+p.toShortString()+" reason="+outcome);
     }
   }
   if(w.phase.equals("TREE_CLEARANCE")&&w.clearancePos!=null&&w.miningProcess!=null&&w.miningProcess.snapshot().state()==CapabilityProcess.State.UNCONFIRMED)
     restrictedMutationFences.add(interactionSite(w,w.clearancePos));
   recordCombatTerminal(w);
   if(w.stemLength>0)report(w,"TREE_STEM_RESULT","site="+w.selected.pos().toShortString()+" observed_length="+w.stemLength
     +" removed="+(w.stemLength-w.stemRemaining.size())+" remaining="+w.stemRemaining.size()+" observed_stem_complete="+(w.treeWork!=null?w.treeWork.complete():w.stemRemaining.isEmpty())+" top_observed="+(w.treeWork!=null&&w.treeWork.topObserved()));
   if(w.returnJourney!=null&&w.phase.equals("RESOURCE_RETURN")&&!outcome.contains(" return="))
     report(w,"RESOURCE_RETURN_RESULT","status=INTERRUPTED reason="+outcome+" legs="+w.returnJourney.legs());
   researchEnd(w,ok,outcome);w.group.preparationsDirty=true;w.verifiedPlanAdvance=false;
   if(ok&&outcome.equals("HEAT_COLLECTED")&&w.localPlan!=null&&w.group.heat!=null){
     var heat=w.group.heat.work();var index=production.adviceView(w.level);
     var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     boolean bound=active!=null&&Objects.equals(heat.mission(),active.id())&&Objects.equals(w.taskMission,active.id())
       &&w.intent!=null&&w.intent.owns(w.task.id());
     boolean advanced=bound&&index!=null&&w.localPlan.heatCollected(index,heat,CraftBackend.plainStock(w.actor.inventory().stage()),w.level.getGameTime());
     w.verifiedPlanAdvance=advanced;
     report(w,advanced?"L3_HEAT_PLAN_ADVANCED":"L3_HEAT_PLAN_RECHECK","batch="+heat.id()+" native_output_confirmed=true");
     if(!advanced||w.localPlan.suffix().steps().isEmpty())w.localPlan=null;
   }
   if(!ok&&mineTask(w.selected)&&(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.contains("UNVERIFIED"))){
     restrictedMutationFences.add(interactionSite(w,w.selected.pos()));
     var project=w.group.mineSite;
     if(project!=null&&w.selected.offer().target().equals("mine-project:"+project.id()+":"+w.selected.pos().toShortString())){
       project.seal();w.group.mineProgressAt=w.level.getGameTime();
       report(w,"MINE_PROJECT_TERMINAL","project="+project.id()+" removed="+project.removed()+" geometry_progress="+project.progress()+" reason=uncertain route_unverified=true");
     }
   }
   if(!ok&&w.selected.offer().kind()==WorkDirector.Kind.ROAD&&(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))){
     var project=w.group.shelterProject!=null&&w.selected.offer().target().startsWith("engineering:"+w.group.shelterProject.id()+":")?w.group.shelterProject:w.group.accessProject;
     if(irrigation(w.selected)||project==w.group.shelterProject&&project!=null)restrictedMutationFences.add(interactionSite(w,w.selected.pos()));
     if(project!=null&&w.selected.offer().target().startsWith("engineering:"+project.id()+":")&&project.block(project.id(),resourceCell(w.selected.pos()),EngineeringProject.State.UNCONFIRMED)){
       w.group.planDirty=true;report(w,"ENGINEERING_UNCONFIRMED","project="+project.id()+" site="+w.selected.pos().toShortString());
     }
   }
   if(w.activePlanStep!=null&&w.localPlan!=null){
     var index=production.adviceView(w.level);var active=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     boolean loaded=ok&&outcome.equals("HEAT_LOADED_PENDING_OUTPUT")&&index!=null&&active!=null&&w.group.heat!=null
       &&w.localPlan.matches(active.id())&&w.intent!=null&&w.intent.mission().equals(active.id())&&w.intent.owns(w.task.id())
       &&w.localPlan.heatLoaded(index,w.activePlanStep,w.group.heat.work(),w.planBefore,CraftBackend.plainStock(w.actor.inventory().stage()),w.level.getGameTime());
     if(loaded)report(w,"L3_HEAT_PLAN_BOUND","batch="+w.group.heat.work().id()+" mission_ref="+active.id()+" output_credit=0");
     boolean advanced=ok&&!outcome.equals("HEAT_LOADED_PENDING_OUTPUT")&&index!=null&&active!=null
       &&w.localPlan.matches(active.id())&&w.intent!=null&&w.intent.mission().equals(active.id())&&w.intent.owns(w.task.id())
       &&w.localPlan.advance(index,w.activePlanStep,w.planBefore,CraftBackend.plainStock(w.actor.inventory().stage()),w.level.getGameTime());
     boolean partial=!advanced&&ok&&!outcome.equals("HEAT_LOADED_PENDING_OUTPUT")&&index!=null&&active!=null
       &&w.localPlan.matches(active.id())&&w.intent!=null&&w.intent.mission().equals(active.id())&&w.intent.owns(w.task.id())
       &&w.localPlan.partialAcquisition(index,w.activePlanStep,w.planBefore,CraftBackend.plainStock(w.actor.inventory().stage()),w.level.getGameTime());
     w.verifiedPlanAdvance|=advanced||partial;
     report(w,advanced?"L3_PLAN_ADVANCED":partial?"L3_PLAN_PARTIAL":"L3_PLAN_RECHECK","step="+w.activePlanStep.mode()+" item="+w.activePlanStep.item()+" remaining="+w.localPlan.suffix().steps().size()+" reason="+outcome);
     if(w.localPlan.suffix().steps().isEmpty()||outcome.equals("HEAT_LOADED_PENDING_OUTPUT")&&!loaded)w.localPlan=null;
     // A known failure/partial result requires fresh validation, not blind replay.
     // An uncertain effect is fenced below and cannot retain an executable plan.
   }
   w.activePlanStep=null;w.planBefore=Map.of();
   reportProcess(w,w.movementProcess);reportProcess(w,w.pickupProcess);reportProcess(w,w.miningProcess);
   if(!ok&&w.selected.offer().kind()==WorkDirector.Kind.ACQUIRE&&w.selected.pos()!=null&&
      (outcome.contains("APPROACH")||outcome.contains("UNREACHABLE")||outcome.contains("INVALIDATED")))targets(w).failed(resourceCell(w.activeResourcePos==null?w.selected.pos():w.activeResourcePos),w.level.getGameTime());

   if(w.activeAidDependency!=null)report(w,"AID_DEPENDENCY_RESULT","request="+w.activeAidDependency.request()+" mode="+w.activeAidDependency.step().mode()+" item="+w.activeAidDependency.step().item()+" outcome="+outcome+" confirmed="+ok);
   if(w.selected.offer().kind()==WorkDirector.Kind.SCOUT&&!outcome.startsWith("PREEMPTED_BY_")){
     if(ordinarySurvey(w.selected)&&w.selected.pos()!=null&&w.phase.equals("SURVEY_SAMPLE")&&w.surveyEvidence!=null&&w.surveyEvidence.samples()>w.surveyArrivalSamples
         &&(ok||outcome.equals("SURVEY_NO_NEW_EVIDENCE")||outcome.equals("SURVEY_MAP_ONLY"))&&processLive(w)){
       w.group.observedMap.surveyed(resourceCell(w.selected.pos()),w.level.getGameTime());
       report(w,"SHARED_SURVEY_PUBLISHED","group="+w.group.id+" sector="+ObservedWorldMap.surveySector(resourceCell(w.selected.pos()))+" focus="+w.surveyEvidence.focus()+" observations="+(w.surveyEvidence.samples()-w.surveyArrivalSamples));
     }
     if(ordinarySurvey(w.selected)&&w.selected.pos()!=null){
       boolean sampled=w.phase.equals("SURVEY_SAMPLE")&&w.surveyEvidence!=null&&w.surveyEvidence.samples()>w.surveyArrivalSamples;
       if(sampled&&(ok||outcome.equals("SURVEY_NO_NEW_EVIDENCE")||outcome.equals("SURVEY_MAP_ONLY"))&&processLive(w)){
         w.group.frontier.surveyed(w.selected.pos(),w.level.getGameTime());
         w.group.surveyRetry.sampled(resourceCell(w.selected.pos()));
       }
       else if(!ok){
         w.group.frontier.blocked(w.selected.pos(),w.level.getGameTime());
         w.group.surveyRetry.failed(resourceCell(w.selected.pos()),w.level.getGameTime());
       }
     }
   }
   if(!ok&&(outcome.contains("NO_REACHABLE_DROP")||outcome.contains("APPROACH_TIMEOUT")||outcome.contains("PICKUP_BLOCKED"))){
     if(w.selected.drop()!=null&&w.group.dropRetry.size()<256){
       w.group.dropRetry.put(w.selected.drop(),w.level.getGameTime()+400);
       report(w,"DROP_RETRY_DEFERRED","drop="+w.selected.drop()+" ticks=400 reason="+outcome);
     }
     for(var id:w.resourceDrops)if(w.group.dropRetry.size()<256)w.group.dropRetry.put(id,w.level.getGameTime()+200);
   }
   report(w,outcome.equals("HEAT_LOADED_PENDING_OUTPUT")?"HEAT_LOAD_EFFECT":ok?"EFFECT_OBSERVED":"TASK_BLOCKED",outcome+" kind="+w.selected.offer().kind()+" target="+w.selected.offer().target());
   if(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))captureRecovery(w,true);
    else if(!ok)captureRecovery(w,false);
    else if(w.actor.recoveryCheckpoint==null||w.actor.recoveryCheckpoint.cargo()!=RecoveryRecord.CargoState.UNKNOWN)w.actor.recoveryCheckpoint=null;
    if(w.facilityIntent!=null&&w.group.facilityTasks.current("table").filter(t->t.id().equals(w.facilityIntent.task())&&t.state()==FacilityCommitment.State.ACCEPTED).isEmpty())
      refreshTableIntent(w,count(CraftBackend.plainStock(w.actor.inventory().stage()),TablePlacementPort.ITEM));
    if(w.taskMission!=null&&w.intent!=null&&w.intent.mission().equals(w.taskMission)){
     var feedback=outcome.startsWith("PREEMPTED_BY_")?MissionIntent.Feedback.INTERRUPTED:
       outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_")?MissionIntent.Feedback.UNKNOWN:
       ok?MissionIntent.Feedback.OBSERVED:MissionIntent.Feedback.BLOCKED;
     if(w.intent.feedback(w.task.id(),feedback,outcome,w.level.getGameTime()))
       report(w,"L3_INTENT_FEEDBACK","intent="+w.intent.id()+" mission_ref="+w.taskMission+" lease="+w.task.id()+" feedback="+feedback+" state="+w.intent.state());
     else if(!outcome.equals("INTENT_BINDING_DENIED")){
       ok=false;outcome="INTENT_RECEIPT_UNCONFIRMED";captureRecovery(w,true);
       report(w,"L3_INTENT_RECEIPT_REJECTED","lease="+w.task.id()+" reason=STALE_OR_UNBOUND");
     }
     if(feedback!=MissionIntent.Feedback.OBSERVED){
       if(feedback==MissionIntent.Feedback.UNKNOWN||outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN"))w.localPlan=null;
       // Conditions from the old execution are not current observations.
       // Retained suffix is bounded and must be revalidated before any new offer.
       w.intent.replaceConditions("recipe_input:",Map.of(),Map.of(),w.level.getGameTime());
     }
   }
   if(ok&&w.sharedDiscoveryObserver!=null&&w.selected.item()!=null){
     int gain=Math.min(w.recovery.recovered(),Math.max(0,count(CraftBackend.plainStock(w.actor.inventory().stage()),w.selected.item())-w.beforeItem));
     if(gain>0)report(w,"SHARED_RESOURCE_RESULT","observer="+w.sharedDiscoveryObserver+" observed_at="+w.sharedDiscoveryAt+" item="+w.selected.item()+" recovered="+gain);
   }
   w.sharedDiscoveryObserver=null;
   if(w.forestryBinding!=null)closeForestryJournal(w,ok&&forestryAuthority,outcome);
   observeMission(w,ok,outcome);
   if(ok&&technology(w)&&ironPickReady(w)&&!w.actor.getMainHandItem().is(Items.IRON_PICKAXE))w.actor.inventory().equipIronPick(w.actor);
    cancelAid(w,outcome);cancelRelay(w,outcome);
   w.group.stock.release(w.stockClaim);w.stockClaim=null;w.withdrawAllowance=0;w.withdrawTarget=0;
   if(w.buildRole!=null){if(!ok||w.selected.offer().kind()==WorkDirector.Kind.FACILITY)w.group.board.release(w.buildRole,w.actor.getUUID());else if(w.group.commitments.current(w.actor.getUUID()).isPresent())w.group.board.reserve(w.buildRole,w.actor.getUUID(),w.level.getGameTime(),w.level.getGameTime()+300);w.buildRole=null;}
   if(!outcome.startsWith("PREEMPTED_BY_")){
     var kind=w.selected.offer().kind();
     w.cooldown.put(w.selected.offer().identity(),w.level.getGameTime()+(kind==WorkDirector.Kind.DEFEND||kind==WorkDirector.Kind.EVADE?5:outcome.equals("HEAT_WAITING_NATIVE")?20:ok?30:escapeTrip(w.selected)?400:180));
   }
   if(w.cooldown.size()>1024)w.cooldown.clear();
   if(!ok&&w.actor.visualAction()==ActionPresentation.EAT)w.actor.clearPresentation(ActionPresentation.EAT);halt(w);ledger.finish(w.task);w.task=null;w.selected=null;w.idleReason=IdleWorkAdvisor.Reason.DECISION_QUEUE;w.phase="IDLE";w.activeAidDependency=null;w.activeCraft=null;w.activeCraftMission=null;w.activeCraftEmergency=false;w.taskMission=null;w.food=null;w.foodSelection=null;w.foodAttempt=null;w.expected=null;w.approachTried.clear();w.supportTried.clear();w.supportPreparationAttempted=false;w.supportPrepTarget=null;w.resourceDrops.clear();w.recovery.reset();w.lastRecoveryRemoval=0;w.resumeHarvestAfterPickup=false;w.batchTried.clear();w.activeResourcePos=null;w.batchRemoved=0;w.stemRemaining.clear();w.stemLength=0;w.treeWork=null;w.forestryInspectionMoves=0;w.recoveryRetries=0;w.stemStates.clear();w.dependencyDrops.clear();w.clearancePos=null;w.clearanceTarget=null;w.clearanceExpected=null;w.clearanceTargetExpected=null;w.clearanceResume=null;w.harvestProcess=null;w.resourceExpected=null;w.batchMoves=0;w.surveyEvidence=null;w.surveyWaitAt=0;w.resourceQuantity=0;w.afterSupport=null;w.supportDebris.clear();w.supportDropCaps.clear();w.supportItem=null;w.resourceOutcome=null;w.resourceOk=false;w.returnJourney=null;w.animalApproaches=0;w.pairConfirmed=false;w.ready=0;w.routeFrom=null;w.routeTo=null;
   w.group.knowledge.invalidateTransfer(w.actor.getUUID(),w.interactionGeneration);
   if(ok&&finishedKind!=null&&Set.of(WorkDirector.Kind.PRODUCE,WorkDirector.Kind.FACILITY,WorkDirector.Kind.ACQUIRE,WorkDirector.Kind.ACQUIRE_FOOD,WorkDirector.Kind.PICKUP,WorkDirector.Kind.HAUL,WorkDirector.Kind.SEED_GATHER,WorkDirector.Kind.TILL,WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST,WorkDirector.Kind.EAT).contains(finishedKind))w.group.planDirty=true;
   if(live(w))observeAssets(w);
   if(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))revoke(w.actor,"NATIVE_EFFECT_UNCERTAIN:"+outcome);
 }
 private boolean freeHand(Worker w){
   var s=w.actor.getMainHandItem();if(s.isEmpty())return true;
   var inv=w.actor.inventory().stage();if(!inv.addItem(s.copy()).isEmpty())return false;
   w.actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);w.actor.inventory().commit(inv);return true;
 }
 private void advance(Worker w){
   var a=w.actor;var c=w.selected;long now=w.level.getGameTime();
   if(!ledger.current(a.getUUID()).filter(w.task::equals).isPresent()){revoke(a,"EXECUTION_LEDGER_LOST");return;}
   if(now-w.task.issued()>2400){finish(w,false,"TASK_TIMEOUT");return;}
   if(w.taskMission!=null&&!processLive(w)){finish(w,false,"INTENT_AUTHORITY_CHANGED");return;}
   if(w.activeAidDependency!=null&&!aidDependencyLive(w,w.activeAidDependency)){finish(w,false,"AID_REQUEST_CHANGED");return;}
    if(w.aid!=null){advanceAid(w);return;}
    if(w.relay!=null){advanceRelay(w);return;}
   if(w.phase.equals("TERRAIN_CLEAR")){
     if(w.miningProcess!=null&&w.miningProcess.running()&&mine.ownsProcess(a,w.miningProcess))return;
     var receipt=w.miningProcess==null?null:w.miningProcess.snapshot();var p=w.terrainCut;var next=w.terrainNext;
     reportProcess(w,w.miningProcess);MiningAuthority.revoke(a.getUUID());if(p!=null)ledger.releaseExtra(w.task,claim(w,p));w.terrainCut=null;
     if(receipt==null||receipt.state()==CapabilityProcess.State.UNCONFIRMED||receipt.state()==CapabilityProcess.State.RUNNING){
       if(p!=null)restrictedMutationFences.add(interactionSite(w,p));finish(w,false,"TERRAIN_CLEAR_EFFECT_UNKNOWN");return;
     }
     if(receipt.state()!=CapabilityProcess.State.OBSERVED||p==null||!known(w,p)||!w.level.getBlockState(p).isAir()){finish(w,false,"TERRAIN_CLEAR_BLOCKED");return;}
     w.group.observedMap.observe(resourceCell(p),"minecraft:air",a.getUUID(),now);report(w,"TERRAIN_CLEAR_OBSERVED","site="+p.toShortString()+" stock_credit=0");
     if(next!=null&&(beginTerrainStep(w,next)||startTransitClearance(w,next)||fillTerrainGap(w,next,false)))return;
     finish(w,false,"TERRAIN_CLEAR_ROUTE_BLOCKED");return;
   }
   if(w.phase.equals("TERRAIN_STEP")){
     if(moving(w))return;
     if(!movementResult(w).equals("ARRIVED")||!Objects.equals(a.blockPosition(),w.terrainNext)){finish(w,false,"TERRAIN_STEP_"+movementResult(w));return;}
     var goal=w.terrainGoal;var resume=w.terrainResume;boolean exact=w.terrainExact;
     report(w,"TERRAIN_STEP_OBSERVED","site="+w.terrainNext.toShortString()+" goal="+goal.toShortString()+" stock_credit=0");
     w.terrainGoal=null;w.terrainNext=null;w.terrainResume=null;w.terrainExact=false;
     if(exact&&!a.blockPosition().equals(goal)&&!startMove(w,goal)){finish(w,false,"TERRAIN_RESUME_ROUTE_BLOCKED");return;}
     w.phase=resume;return;
   }
   if(Set.of("APPROACH","EXPEDITION","SCOUT","RESOURCE_APPROACH","TREE_REPOSITION").contains(w.phase)&&!moving(w)&&w.movementDestination!=null
      &&Set.of("INSUFFICIENT_EVIDENCE","NOT_FOUND","BUDGET_EXHAUSTED","BLOCKED_RETRY_LIMIT","OUT_OF_RANGE","NO_PROGRESS").contains(movementResult(w))
      &&startTerrainFallback(w,w.movementDestination,w.phase,true))return;
   if(w.phase.equals("APPROACH")){
     if(moving(w))return;
     if(!movementResult(w).equals("ARRIVED")){
       String failure=movementResult(w);
       if(w.routeFrom!=null&&w.routeTo!=null)w.group.travel.failed(w.routeFrom,w.routeTo,now);
       if(mineTask(c)){finish(w,false,"MINE_SERVICE_APPROACH_"+failure);return;}
       // Within this L3 task, try another actual stand for recoverable route failures.
       // Threat, execution errors and invalid/expired authority do not permit blind retry.
       if(c.pos()!=null&&live(w)&&Set.of("INSUFFICIENT_EVIDENCE","NOT_FOUND","BUDGET_EXHAUSTED","BLOCKED_RETRY_LIMIT","OUT_OF_RANGE","NO_PROGRESS").contains(failure)){
         if(w.treeWork!=null&&tryClearance(w,c.pos(),w.stemStates.get(c.pos()),"START"))return;
         if((!w.group.cx0&&c.offer().kind()!=WorkDirector.Kind.ROAD&&tryVertical(w,c.pos()))||approach(w,c.offer().kind()==WorkDirector.Kind.TILL?c.pos().below():c.pos()))return;
       }
       finish(w,false,"APPROACH_"+failure);return;
     }
     w.routeFrom=null;w.routeTo=null;w.phase="START";
   }
   if(w.phase.equals("EXPEDITION")){
     if(moving(w))return;
     String result=movementResult(w);
     boolean arrived=result.equals("ARRIVED")&&a.blockPosition().equals(c.pos());
     boolean observed=false;
     if(arrived){
       var target=districtDestination(c);
       // Capture the historic observation pose before recheck can update it.
       var hint=expedition(c)&&target!=null?w.group.expeditionHints.at(resourceCell(target),now).orElse(null):null;
       if(expedition(c))observed=recheckExpedition(w,c);
       if(w.taskMission!=null&&w.directedOrigin!=null&&target!=null){
         var from=resourceCell(w.directedOrigin);var at=resourceCell(a.blockPosition());var dest=resourceCell(target);
         var goal=w.group.commitments.current(a.getUUID()).map(SettlementCommitments.Mission::goal).orElse(null);
         boolean facility=districtTrip(c)&&!mineDistrictTrip(c)&&goal!=null&&goal.purpose()==Purpose.FACILITY;
         var poses=facility?facilityPoses(w,target):List.<VoxelTerrain.Cell>of();
         double before=facility?InteractionPoseAdvisor.remaining(from,poses):ExpeditionHints.approachCost(from,dest);
         double after=facility?InteractionPoseAdvisor.remaining(at,poses):ExpeditionHints.approachCost(at,dest);
         if(mineDistrictTrip(c)&&w.group.mineSite!=null&&w.group.mineSite.id().equals(mineDistrictProject(c))){
           int startSteps=w.group.mineSite.serviceDistance(from),endSteps=w.group.mineSite.serviceDistance(at);
           if(startSteps>=0&&endSteps>=0){before=startSteps;after=endSteps;}
         }
         boolean serviceReady=false;
         if(facility&&placeable(w,target)&&Double.isFinite(facilityScore(w,target,goal.subject()))){
           boolean novel=w.missionBudget.condition(w.taskMission,"facility_service:"+target.asLong());serviceReady=novel;
           report(w,"FACILITY_SERVICE_READY","mission_ref="+w.taskMission+" role="+goal.subject()+" effect="+target.toShortString()+" stance="+a.blockPosition().toShortString()+" actual_reach=true novel="+novel+" credit=0");
         }
         double displacement=Math.sqrt(ExpeditionHints.distance2(from,at));
         w.verifiedApproach=w.missionBudget.approach(w.taskMission,leadIdentity(c),before,after,displacement)||serviceReady;
         report(w,"MISSION_APPROACH_EVIDENCE","mission_ref="+w.taskMission+" lead="+leadIdentity(c)+" before_proxy="+before+" after_proxy="+after+" displacement="+displacement+" new_best="+w.verifiedApproach+" observer_progress="+(hint!=null&&ExpeditionHints.observerProgress(from,at,hint))+" credit=0");
       }
     }
     if(observed&&w.taskMission!=null){
       var fields=c.offer().target().split(":");
       String condition="resource:"+fields[fields.length-2];
       report(w,"RESOURCE_LEAD_RECHECKED","mission_ref="+w.taskMission+" condition="+condition+" credit=0 budget_renewed=false");
     }
     // A failed route from one actor does not invalidate a resource for
     // other members. The existing actor-specific directed work records it.
     var continuationTarget=districtDestination(c);
     var continuationMission=w.group.commitments.current(a.getUUID()).orElse(null);
     boolean continuation=districtTrip(c)&&continuationMission!=null&&continuationMission.goal().purpose()==Purpose.CULTIVATE&&continuationTarget!=null&&w.group.farm.get(continuationTarget).map(pl->pl.stage()==FarmLedger.Stage.PLANTED).orElse(false);
     if(arrived&&continuation)report(w,"FARM_C3_CONTINUATION_REOBSERVED","group="+w.group.id+" mission="+continuationMission.id()+" anchor="+continuationTarget.toShortString()+" pos="+a.blockPosition().toShortString()+" waypoint="+c.pos().toShortString()+" observed_tick="+w.level.getGameTime());
     if(continuation)releaseFarmContinuation(w);
     report(w,districtTrip(c)?"DISTRICT_TRIP_RESULT":"EXPEDITION_RESULT","lead="+c.offer().target()+" result="+(arrived?"ARRIVED":result.equals("ARRIVED")?"POSITION_MISMATCH":result));
     finish(w,arrived,arrived?(districtTrip(c)?"DISTRICT_APPROACH":"EXPEDITION_APPROACH"):"EXPEDITION_"+(result.equals("ARRIVED")?"POSITION_MISMATCH":result));return;
   }
   if(w.phase.equals("SCOUT")){
     if(moving(w))return;
     if(!movementResult(w).equals("ARRIVED")){finish(w,false,movementResult(w));return;}
     if(c.offer().target().startsWith("base-return:")){
       boolean progress=w.group.baseSite!=null&&a.blockPosition().distSqr(w.group.baseSite)<w.baseReturnDistance;
       finish(w,progress,progress?"BASE_APPROACH_OBSERVED":"BASE_APPROACH_NO_PROGRESS");return;
     }
     if(w.surveyEvidence==null){finish(w,false,"SURVEY_STATE_LOST");return;}
     w.surveyWaitAt=now;w.surveyArrivalSamples=w.surveyEvidence.samples();w.surveyEvidence.beginArrival();w.phase="SURVEY_SAMPLE";return;
   }
   if(w.phase.equals("SURVEY_SAMPLE")){
     var evidence=w.surveyEvidence;
     if(evidence==null){finish(w,false,"SURVEY_STATE_LOST");return;}
     boolean independent=w.group.commitments.current(a.getUUID()).filter(m->m.goal().purpose()==Purpose.SURVEY&&m.id().equals(w.taskMission)).isPresent();
     int samples=evidence.samples()-w.surveyArrivalSamples;
     if(!evidence.samplingComplete(samples,now-w.surveyWaitAt,independent,w.surveyNewSectors))return;
     int gain=evidence.relevant();
     boolean gained=samples>0&&evidence.useful(independent,w.surveyNewSectors);
     report(w,"SURVEY_RESULT","focus="+evidence.focus()+" relevant="+gain+" new_facts="+evidence.total()+" map_gain="+w.surveyMapGain+" map_cells="+w.group.observedMap.size()+" actor_sector_entries="+w.surveyActorSectors+" distinct_new_sectors="+w.surveyNewSectors+" shared_sector_delta="+(w.group.observedMap.observedSectors()-w.surveySectorsBefore)+" samples="+evidence.samples()+" arrival_samples="+samples+" headings="+evidence.arrivalHeadings()+" independent="+independent+" site="+c.pos().toShortString());
     finish(w,gained,gained?"SURVEY_GAIN":w.surveyMapGain>0?"SURVEY_MAP_ONLY":"SURVEY_NO_NEW_EVIDENCE");return;
   }
   if(w.phase.equals("EVADE")){
     if(moving(w))return;finish(w,movementResult(w).equals("ARRIVED"),movementResult(w));return;
   }
   if(w.phase.equals("ANIMAL_APPROACH")){
     if(!(c.enemy() instanceof Animal target)||!animalTaskLive(w,target)){finish(w,false,"ANIMAL_APPROACH_CONTACT_LOST");return;}
     if(moving(w))return;
     if(!movementResult(w).equals("ARRIVED")){finish(w,false,"ANIMAL_APPROACH_"+movementResult(w));return;}
     w.phase="START";
   }
   if(w.phase.equals("COMBAT_APPROACH")){
     if(moving(w))return;
     if(c.enemy()==null||!c.enemy().isAlive()||!a.hasLineOfSight(c.enemy())){finish(w,false,"CONTACT_LOST");return;}
     if((a.isWithinMeleeAttackRange(c.enemy())||CombatSession.rangedReady(a,c.enemy()))&&startScopedCombat(w,c.enemy())){w.phase="COMBAT";return;}
     if(combat.status(a).contains("UNCONFIRMED")){finish(w,false,combat.status(a));return;}
     if(movementResult(w).equals("ARRIVED")&&now-w.task.issued()<240&&startCombatApproach(w,c.enemy()))return;
     if(startRetreat(w)){w.phase="EVADE";return;}finish(w,false,"COMBAT_APPROACH_FAILED");return;
   }
   if(w.phase.equals("COMBAT")){
     if(combat.busy(a))return;
     // Defeat/loss is not equivalent to kill attribution.
     String result=combat.status(a);
     finish(w,result.equals("TARGET_DEFEATED")||result.equals("RANGED_DAMAGE_OBSERVED")||result.endsWith("_RETREAT_ARRIVED"),"COMBAT_"+result);return;
   }
   if(w.phase.equals("SUPPORT_PREPARE")){
     if(!supportAuthorized(w)||w.supportPrepTarget==null||!land(w,w.supportPrepTarget)){
       finish(w,false,"SUPPORT_PREPARATION_AUTHORITY_LOST");return;
     }
     if(pickingUp(w)&&now-w.supportPrepAt<=40)return;
     if(pickingUp(w)){pickup.stop(a);finish(w,false,"SUPPORT_PREPARATION_TIMEOUT");return;}
     var receipt=w.pickupProcess==null?null:w.pickupProcess.snapshot();
     int gained=count(CraftBackend.plainStock(a.inventory().stage()),w.supportPrepItem)-w.supportPrepBefore;
     report(w,"SUPPORT_PREPARE_RESULT","item="+w.supportPrepItem+" observed_gain="+gained+" result="+pickupResult(w));
     reportProcess(w,w.pickupProcess);releaseDependencyDrops(w);w.pickupProcess=null;
     var target=w.supportPrepTarget;w.supportPrepTarget=null;
     if(receipt==null||receipt.state()!=CapabilityProcess.State.OBSERVED||gained<=0||gained!=receipt.confirmed()){
       finish(w,false,"SUPPORT_PREPARATION_UNCONFIRMED");return;
     }
     w.phase="START";
     if(tryVertical(w,target))return;
     // Re-evaluate the original acquisition, not the preparation as mission progress.
     if(approach(w,target)){w.phase=w.harvestProcess!=null?"RESOURCE_APPROACH":"APPROACH";return;}
     finishResource(w,"SUPPORT_PREPARATION_NO_ADMISSIBLE_REACH");return;
   }
   if(w.phase.equals("SUPPORT_ASCEND")||w.phase.equals("SUPPORT_DESCEND")){
     if(w.phase.equals("SUPPORT_ASCEND")&&w.harvestProcess!=null&&!processLive(w)){finish(w,false,"RESOURCE_PROCESS_AUTHORITY_LOST");return;}
     var support=w.support;if(support==null){finish(w,false,"SUPPORT_STATE_LOST");return;}
     var executing=w.task;support.tick();
     if(workers.get(a.getUUID())!=w||w.task!=executing||w.support!=support)return;
     forestrySupport(w,support);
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
         if(!startResourceMining(w,w.activeResourcePos)){
           if(tryClearance(w,w.activeResourcePos,w.resourceExpected,"CONTINUE"))return;
           finishResource(w,"NEXT_RESOURCE_UNREACHABLE");return;
         }
         return;
       }
       w.phase="START";
     }else if(w.phase.equals("SUPPORT_DESCEND")&&support.state()==TemporarySupportSession.State.DONE){
       report(w,"SUPPORT_RETURNED","support_id="+support.id()+" base="+support.base().toShortString()+" remaining=0");
       w.supportDebris.addAll(support.debris());w.supportDropCaps.putAll(support.debrisQuantities());w.supportItem=support.materialKey();w.support=null;
       if(w.afterSupport!=null&&w.batchRemoved==0)completeResource(w,false,w.afterSupport);
       else {if(w.afterSupport!=null)report(w,"RESOURCE_BATCH_PARTIAL","removed="+w.batchRemoved+" final_reason="+w.afterSupport);collectResourceDrops(w);}
       return;
     }else return;
   }
   if(w.phase.equals("RESOURCE_ESCAPE_CLEAR")){
     if(w.miningProcess!=null&&w.miningProcess.running()&&mine.ownsProcess(a,w.miningProcess))return;
     var receipt=w.miningProcess==null?null:w.miningProcess.snapshot();
     var p=w.returnClearancePos;var next=w.returnClearanceNext;
     reportProcess(w,w.miningProcess);MiningAuthority.revoke(a.getUUID());
     if(p!=null)ledger.releaseExtra(w.task,claim(w,p));
     w.returnClearancePos=null;w.returnClearanceNext=null;
     boolean removed=receipt!=null&&receipt.state()==CapabilityProcess.State.OBSERVED&&p!=null&&known(w,p)&&w.level.getBlockState(p).isAir();
     if(!removed){
       if(p!=null&&(receipt==null||receipt.state()==CapabilityProcess.State.UNCONFIRMED||receipt.state()==CapabilityProcess.State.RUNNING)){
         restrictedMutationFences.add(interactionSite(w,p));finish(w,false,"ESCAPE_EFFECT_UNKNOWN return=BLOCKED");return;
       }
       report(w,"ESCAPE_CLEARANCE_BLOCKED","site="+p+" credit=0");
       finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");return;
     }
     w.group.observedMap.observe(resourceCell(p),"minecraft:air",a.getUUID(),now);report(w,"ESCAPE_CLEARANCE_OBSERVED","site="+p.toShortString()+" stock_credit=0");
     if(next!=null){w.returnJourney.repaired(resourceCell(next));if(beginReturnMove(w,next,1)||startEscapeClearance(w,next)||fillReturnGap(w,next))return;}
     if(returnLeg(w))return;
     finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");return;
   }
   if(w.phase.equals("RESOURCE_RETURN")){
     if(moving(w))return;
     var journey=w.returnJourney;String result=movementResult(w);
     if(journey==null){finish(w,false,"RETURN_STATE_LOST");return;}
     if(!journey.observe(resourceCell(a.blockPosition()),result.equals("ARRIVED")&&a.onGround())){
       if(w.routeFrom!=null&&w.routeTo!=null)w.group.travel.failed(w.routeFrom,w.routeTo,now);
       report(w,"RESOURCE_RETURN_RESULT","status=BLOCKED reason="+result+" legs="+journey.legs());
       if(result.contains("UNCONFIRMED")||result.contains("UNKNOWN"))finish(w,false,result+" return=BLOCKED");
       else {
         journey.rejectPending();
         if(w.routeFrom!=null&&w.routeFrom.equals(a.blockPosition())&&(returnLeg(w)||w.routeTo!=null&&(fillReturnGap(w,w.routeTo)||startEscapeClearance(w,w.routeTo))))return;
         finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");
       }
       return;
     }
     if(journey.arrived(resourceCell(a.blockPosition()))){
       report(w,"RESOURCE_RETURN_RESULT","status=ARRIVED reason=ANCHOR_BAND legs="+journey.legs());
       finish(w,w.resourceOk,w.resourceOutcome+" return=ARRIVED");return;
     }
     if(returnLeg(w))return;
     report(w,"RESOURCE_RETURN_RESULT","status=BLOCKED reason=NO_ADMISSIBLE_ROUTE legs="+journey.legs());
     finish(w,w.resourceOk&&!escapeTrip(w.selected),w.resourceOutcome+" return=BLOCKED");return;
   }
   if(w.phase.equals("RESOURCE_APPROACH")){
     if(moving(w))return;
     if(!processLive(w)){finishResource(w,"RESOURCE_PROCESS_REVOKED");return;}
     if(movementResult(w).equals("ARRIVED")&&startResourceMining(w,w.activeResourcePos))return;
     if(tryClearance(w,w.activeResourcePos,w.resourceExpected,"CONTINUE"))return;
     if(w.batchMoves<2&&land(w,w.activeResourcePos)&&sight(w,w.activeResourcePos,false)){
       w.batchMoves++;
       if(tryVertical(w,w.activeResourcePos))return;
       if(approach(w,w.activeResourcePos))return;
     }
     finishResource(w,"NEXT_RESOURCE_APPROACH_FAILED");return;
   }
   if(w.phase.equals("TREE_INSPECT_APPROACH")){
     if(moving(w))return;
     if(!processLive(w)||w.treeWork==null){finishResource(w,"TREE_INSPECTION_AUTHORITY_LOST");return;}
     if(movementResult(w).equals("ARRIVED")&&continueResourceProcess(w,w.activeResourcePos))return;
     finishResource(w,"TREE_TOP_NOT_OBSERVED");return;
   }
   if(w.phase.equals("TREE_REPOSITION")){
     if(moving(w))return;
     if(!movementResult(w).equals("ARRIVED")){finishResource(w,"TREE_REPOSITION_BLOCKED");return;}
     resumeClearance(w);return;
   }
   if(w.phase.equals("TREE_CLEARANCE")){
     if(w.miningProcess!=null&&w.miningProcess.running()&&mine.ownsProcess(a,w.miningProcess))return;
     var receipt=w.miningProcess==null?null:w.miningProcess.snapshot();
     reportProcess(w,w.miningProcess);
     var p=w.clearancePos;
     if(receipt==null||receipt.state()==CapabilityProcess.State.UNCONFIRMED||receipt.state()==CapabilityProcess.State.RUNNING){
       if(p!=null)restrictedMutationFences.add(interactionSite(w,p));finish(w,false,"TREE_CLEARANCE_EFFECT_UNKNOWN");return;
     }
     if(receipt.state()!=CapabilityProcess.State.OBSERVED){
       finishResource(w,"TREE_CLEARANCE_BLOCKED");return;
     }
     if(p==null||!known(w,p)||!w.level.getBlockState(p).isAir()){
       if(p!=null)restrictedMutationFences.add(interactionSite(w,p));finish(w,false,"TREE_CLEARANCE_EFFECT_UNKNOWN");return;
     }
     MiningAuthority.revoke(a.getUUID());ledger.releaseExtra(w.task,claim(w,p));
     w.group.resources.remove(p);w.resources.remove(p);w.group.forest.invalidate(resourceCell(p));w.group.observedMap.observeDetailed(resourceCell(p),"minecraft:air",a.getUUID(),now);
     forestryRemoval(w,receipt,p,true);
     report(w,"TREE_CLEARANCE_OBSERVED","site="+p.toShortString()+" block="+id(w.clearanceExpected)+" resource_credit=0");
     // Optional dirt recovery uses only exact newly observed drop identities.
     if(w.clearanceExpected.is(Blocks.DIRT)){
       var caps=new LinkedHashMap<UUID,Integer>();
       for(var e:mine.observedDropQuantities(a,w.miningProcess).entrySet()){
         if(caps.size()>=4)break;
         if(w.level.getEntity(e.getKey()) instanceof ItemEntity drop&&drop.isAlive()&&drop.getItem().is(Items.DIRT)
            &&drop.getItem().getComponentsPatch().isEmpty()&&land(w,drop.blockPosition())&&PickupSession.unrestricted(drop)
            &&ledger.reserveDrop(w.task,dropClaim(w,e.getKey()))){caps.put(e.getKey(),Math.min(1,e.getValue()));w.dependencyDrops.add(e.getKey());}
       }
       if(!caps.isEmpty()){
         var task=w.task;pickup.assignBudgeted(a,"minecraft:dirt",1,caps,e->processLive(w)&&w.task==task&&land(w,e.blockPosition())&&ledger.ownsDrop(task,dropClaim(w,e.getUUID())));
         pickup.stationLimit(a,station->processLive(w)&&land(w,station)&&walkStand(w,station));
         w.pickupProcess=pickup.process(a);if(w.pickupProcess!=null){w.phase="TREE_CLEARANCE_PICKUP";return;}
       }
     }
     releaseDependencyDrops(w);resumeClearance(w);return;
   }
   if(w.phase.equals("TREE_CLEARANCE_PICKUP")){
     if(pickingUp(w))return;
     String receipt=pickupResult(w);reportProcess(w,w.pickupProcess);
     report(w,"TREE_CLEARANCE_PICKUP","result="+receipt+" resource_credit=0");
     if(receipt.contains("UNKNOWN")||receipt.contains("UNCONFIRMED")){finish(w,false,"TREE_CLEARANCE_PICKUP_UNCONFIRMED");return;}
     releaseDependencyDrops(w);resumeClearance(w);return;
   }
   if(w.phase.equals("MINING")){
     if(w.miningProcess!=null&&w.miningProcess.running()&&mine.ownsProcess(a,w.miningProcess))return;
     var miningReceipt=w.miningProcess==null?null:w.miningProcess.snapshot();
     String result=miningReceipt==null||miningReceipt.state()==CapabilityProcess.State.RUNNING?"MINING_HANDLE_LOST":miningReceipt.detail();
     reportProcess(w,w.miningProcess);
     if(!result.equals("BLOCK_REMOVED_LOOT_UNVERIFIED")||miningReceipt.state()!=CapabilityProcess.State.OBSERVED){
       if(result.contains("UNCONFIRMED")||result.contains("UNKNOWN")||result.contains("UNVERIFIED")){finish(w,false,"RESOURCE_EFFECT_UNKNOWN "+result);return;}
       finishResource(w,result);return;
     }
     var removed=w.activeResourcePos==null?c.pos():w.activeResourcePos;
     if(mineTask(c)){
       var project=w.group.mineSite;
       if(project==null||!c.offer().target().startsWith("mine-project:"+project.id()+":")||!project.observed(project.id(),resourceCell(removed),known(w,removed)&&w.level.getBlockState(removed).isAir())){
         if(project!=null)project.block();finish(w,false,"MINE_PROJECT_RECEIPT_UNCONFIRMED");return;
       }
       w.group.mineProgressAt=now;w.group.mineServiceRetryAt=now;w.group.excavatedMineCells.add(resourceCell(removed));w.verifiedMineAdvance=true;
       report(w,"MINE_CELL_REMOVED","project="+project.id()+" site="+removed.toShortString()+" progress="+project.progress()+"/"+project.cells().size()+" removed="+project.removed());
       if(resourceCell(removed).equals(project.service()))auditMineRoute(w,project);
       if(project.terminal())report(w,"MINE_PROJECT_TERMINAL","project="+project.id()+" removed="+project.removed()+" geometry_progress="+project.progress()+" route_unverified=true");
     }
     if(w.resourceExpected!=null&&w.resourceExpected.is(BlockTags.LOGS)){
       var ground=removed.below();
       boolean grounded=known(w,ground)&&known(w,removed)&&w.level.getBlockState(removed).isAir()
         &&(w.level.getBlockState(ground).is(Blocks.DIRT)||w.level.getBlockState(ground).is(Blocks.GRASS_BLOCK));
       w.group.forest.removed(resourceCell(removed),ForestMemory.sapling(c.item()),now,grounded);
       if(grounded){w.group.planDirty=true;report(w,"FOREST_STUMP","site="+removed.toShortString()+" item="+c.item());}
     }
     w.batchRemoved++;
     if(w.treeWork!=null)forestryRemoval(w,miningReceipt,removed,false);
     w.stemRemaining.remove(removed);if(w.treeWork!=null)w.treeWork.removed(resourceCell(removed));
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
     ledger.releaseExtra(w.task,claim(w,removed));
     w.resources.remove(removed);w.group.resources.remove(removed);w.group.expeditionHints.invalidate(resourceCell(removed));forget(w,WorldMemory.Kind.RESOURCE,removed);MiningAuthority.revoke(a.getUUID());
     var mission=w.group.commitments.current(a.getUUID()).orElse(null);
     if(mission!=null){
       var p=removed;w.resourceProcess.observedRemoval(mission.id(),c.item(),new VoxelTerrain.Cell(p.getX(),p.getY(),p.getZ()),now);
       probeContinuation(w);
     }
     observeNewResourceDrops(w);
     if(w.harvestProcess!=null&&w.resourceExpected!=null&&MiningResources.mineral(w.resourceExpected)!=null){
       // Do not spend another mining/approach cycle before securing the first
       // real mineral drop. A known but unrecovered removal has zero yield.
       if(w.recovery.shouldRecoverMineral(w.support!=null)&&beginRecoverySlice(w,true))return;
       finishResource(w,"MINERAL_RECOVERY_NOT_READY");return;
     }
     if(w.harvestProcess!=null&&w.recovery.shouldRecover(w.batchRemoved-w.lastRecoveryRemoval,w.support!=null)
       &&beginRecoverySlice(w,true))return;
     if(w.recovery.allowance()>0&&continueResourceProcess(w,removed))return;
     finishResource(w,null);return;
   }
   if(w.phase.equals("SUPPORT_RECLAIM")){
     if(pickingUp(w))return;
     String receipt=pickupResult(w);forestryPickup(w,true);report(w,"SUPPORT_RECLAIM_RESULT",receipt);
     if(receipt.contains("UNCONFIRMED")||receipt.contains("UNKNOWN"))finish(w,false,receipt);
     else finishResourceReturn(w,w.resourceOk,w.resourceOutcome+" support_reclaim="+receipt);
     return;
   }
   if(w.phase.equals("PICKUP")){
     if(pickingUp(w))return;
     String receipt=pickupResult(w);boolean ok=receipt.equals("COMPLETED")||receipt.startsWith("PARTIAL_CONFIRMED");
     if(c.offer().kind()==WorkDirector.Kind.ACQUIRE&&!receipt.contains("UNCONFIRMED")&&!receipt.contains("UNKNOWN")){
       int actual=w.pickupProcess==null||w.pickupProcess.running()?0:w.pickupProcess.snapshot().confirmed();
       forestryPickup(w,false);
       var exact=w.pickupProcess==null?Map.<UUID,Integer>of():w.pickupProcess.transferQuantities();
       if(w.pickupProcess==null||w.pickupProcess.running()||exact.values().stream().mapToInt(Integer::intValue).sum()!=actual){finish(w,false,"RESOURCE_PICKUP_EVIDENCE_UNCONFIRMED");return;}
       w.recovery.closeSliceExact(exact);w.lastRecoveryRemoval=w.batchRemoved;
       report(w,"RESOURCE_RECOVERY_RESULT","confirmed="+actual+" cumulative="+w.recovery.recovered()+" reason="+receipt);
       boolean resume=w.resumeHarvestAfterPickup;w.resumeHarvestAfterPickup=false;
       if(actual>0&&w.recovery.allowance()>0&&!w.recovery.pending().isEmpty()&&w.recoveryRetries<1&&processLive(w)){
         w.recoveryRetries++;
         if(beginRecoverySlice(w,resume)){report(w,"RESOURCE_RECOVERY_RETRY","remaining_identities="+w.recovery.pending().size());return;}
       }
       // Retain exact unresolved drop identities while the same tree is
       // making productive progress. Retry them only on the final recovery
       // from the new work position, not on every intermediate slice.
       if(resume&&ok&&w.recovery.allowance()>0&&processLive(w)){
         boolean earlierDeferred=w.recovery.pending().size()>w.recovery.freshPending().size();
         w.recovery.deferPending();
         if(continueResourceProcess(w,w.activeResourcePos)){
           report(w,"RESOURCE_RECOVERY_DEFERRED","remaining="+w.recovery.pending().size()+" reason=continue_same_work_slice");
           return;
         }
         // Work since an earlier partial slice may have changed the accessible
         // position. Make one final attempt at those exact remaining identities.
         if(earlierDeferred&&beginRecoverySlice(w,false))return;
       }
       if(actual==0&&receipt.contains("NO_REACHABLE_DROP")&&w.recoveryRetries<1&&!w.recoveryAfterReturn&&w.recovery.allowance()>0&&!w.recovery.pending().isEmpty()&&processLive(w)&&w.selected!=null){
         w.recoveryAfterReturn=true;w.recoveryRetries++;
         finishRecovered(w,receipt);return;
       }
       ledger.releaseDrops(w.task);w.recovery.discardPending();
       finishRecovered(w,receipt);
     }else finish(w,ok,receipt);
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
     if(w.foodAttempt==null||w.foodSelection==null){finish(w,false,"FOOD_BINDING_LOST");return;}
     var task=w.task;
     var receipt=nutritionCapability.finish(w.foodAttempt,w.foodSelection,a,w.level,task.id(),now,
       ()->live(w)&&w.task==task&&w.selected==c&&w.phase.equals("EAT")&&ledger.current(a.getUUID()).filter(task::equals).isPresent());
     String result=receipt.outcome()==CapabilityRegistry.Outcome.UNCONFIRMED?"CAPABILITY_UNCONFIRMED "+receipt.detail():receipt.detail();
     report(w,"L0_CAPABILITY_RESULT","id="+w.foodAttempt.descriptor().id()+" outcome="+receipt.outcome()+" detail="+receipt.detail());
     finish(w,receipt.outcome()==CapabilityRegistry.Outcome.OBSERVED,result);return;
   }
   switch(c.offer().kind()){
     case DEFEND -> {if(startScopedCombat(w,c.enemy()))w.phase="COMBAT";else if(combat.status(a).contains("UNCONFIRMED"))finish(w,false,combat.status(a));else if(!a.isWithinMeleeAttackRange(c.enemy())&&startCombatApproach(w,c.enemy()))w.phase="COMBAT_APPROACH";else if(startRetreat(w))w.phase="EVADE";else finish(w,false,"DEFENSE_UNAVAILABLE");}
     case EVADE -> {if(startRetreat(w))w.phase="EVADE";else finish(w,false,"RETREAT_UNAVAILABLE");}
     case EAT -> {
       w.foodSelection=nutritionCapability.choose(a,w.level,16).orElse(null);
       if(w.foodSelection==null){finish(w,false,"FOOD_STALE");return;}
       w.food=w.foodSelection.food();
       w.foodAttempt=nutritionCapability.bind(w.foodSelection,a.getUUID(),w.task.id(),Math.min(w.expires,now+w.food.duration()+40)).orElse(null);
       if(w.foodAttempt==null){finish(w,false,"FOOD_BINDING_DENIED");return;}
       w.ready=now+w.food.duration();w.phase="EAT";
       report(w,"L0_CAPABILITY_BOUND","id="+w.foodAttempt.descriptor().id()+" target="+w.foodAttempt.descriptor().target());
       a.present(ActionPresentation.EAT,w.food.expected(),null,w.food.duration(),false);
     }
     case SCOUT -> {
       if(escapeTrip(c)){
         if(!processLive(w)||!needsEscape(w)){finish(w,false,"ESCAPE_SCOPE_CHANGED");return;}
         w.returnJourney=new ReturnJourney(resourceCell(w.home),resourceCell(a.blockPosition()));w.returnFillCount=0;w.returnClearanceCount=0;w.resourceOk=true;w.resourceOutcome="ESCAPE";
         report(w,"ESCAPE_MISSION_BEGIN","anchor="+w.home.toShortString()+" depth="+(w.home.getY()-a.blockPosition().getY()));
         if(!returnLeg(w))finish(w,false,"ESCAPE return=BLOCKED");return;
       }
       if(directedTrip(c)){
         if(districtTrip(c)){
           var mission=w.group.commitments.current(a.getUUID()).orElse(null);
           if(mission==null||!districtDestinationLive(w,mission.goal(),c)){releaseFarmContinuation(w);finish(w,false,"DISTRICT_DESTINATION_CHANGED");return;}
         }
         var goal=w.group.commitments.current(a.getUUID()).map(SettlementCommitments.Mission::goal).orElse(null);
         boolean facility=districtTrip(c)&&!mineDistrictTrip(c)&&goal!=null&&goal.purpose()==Purpose.FACILITY;
         if(!processLive(w)||!expeditionStand(w,c.pos())||facility&&!facilityWaypoint(w,c.pos())){finish(w,false,"EXPEDITION_WAYPOINT_STALE");return;}
         if(w.taskMission==null||!w.leadContinuity.begin(w.taskMission,leadIdentity(c),c.pos().toShortString(),expedition(c))){
           finish(w,false,"DIRECTED_LEAD_BUDGET_EXHAUSTED");return;
         }
         if(facility)report(w,"FACILITY_POSE_DEPART","mission_ref="+w.taskMission+" effect="+districtDestination(c).toShortString()+" waypoint="+c.pos().toShortString());
         report(w,districtTrip(c)?"DISTRICT_TRIP_DEPART":"EXPEDITION_DEPART","lead="+c.offer().target()+" waypoint="+c.pos().toShortString());
         w.directedOrigin=a.blockPosition().immutable();
         if(startMove(w,c.pos()))w.phase="EXPEDITION";else finish(w,false,"EXPEDITION_NO_ROUTE");return;
       }
       if(c.offer().target().startsWith("base-return:"))w.baseReturnDistance=w.group.baseSite==null?0:a.blockPosition().distSqr(w.group.baseSite);
       else {w.surveyMapGain=0;w.surveyActorSectors=0;w.surveyNewSectors=0;w.surveySectorsBefore=w.group.observedMap.observedSectors();w.surveyEvidence=new SurveyEvidence(surveyFocus(w));}
       report(w,"TRAVEL_PURPOSE","focus="+(w.surveyEvidence==null?"base-return":w.surveyEvidence.focus())+" target="+c.pos().toShortString()+" class="+(ordinarySurvey(c)?"survey":expedition(c)?"resource_transit":districtTrip(c)?"district_transit":"base_return"));
       if(startMove(w,c.pos()))w.phase="SCOUT";else finish(w,false,"SCOUT_NO_ROUTE");
     }
     case PICKUP -> {startPickup(w,c.item(),c.quantity(),e->land(w,e.blockPosition())&&e.getUUID().equals(c.drop()));w.phase="PICKUP";}
     case ACQUIRE_FOOD -> {
       if(c.drop()!=null){startPickup(w,c.item(),1,e->land(w,e.blockPosition())&&e.getUUID().equals(c.drop()));w.phase="PICKUP";return;}
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FOOD_APPROACH_FAILED");return;}
       String result=harvestBerries(w,c.pos());finish(w,result.equals("RENEWAL_OBSERVED"),result);
     }
     case ACQUIRE -> {
       if(terrainTask(c)&&(!processLive(w)||!terrainSourceSafe(w,c.pos())||!Objects.equals(c.item(),MiningResources.terrain(w.level.getBlockState(c.pos()))))){
         finish(w,false,"TERRAIN_SOURCE_STALE");return;
       }
       if(mineTask(c)){
         var project=w.group.mineSite;
         if(!mineCandidateMatches(project,c)||!processLive(w)
           ||!mineCellSafe(w,c.pos(),pos(project.service()))){finish(w,false,"MINE_PROJECT_STALE");return;}
         var state=w.level.getBlockState(c.pos());String expected=mineOutput(state,project.descending());
         if(!Objects.equals(c.item(),expected)){finish(w,false,"MINE_PROJECT_RESOURCE_CHANGED");return;}
       }
       var seen=mineTask(c)||terrainTask(c)?new Seen(c.pos(),w.level.getBlockState(c.pos()),c.item(),now,a.getUUID(),w.interactionGeneration):currentResource(w,c.pos(),now);
       if(seen==null||!Objects.equals(seen.output(),c.item())||!mineTask(c)&&plannedMineCell(w,c.pos())||!land(w,c.pos())||!resourceSurfaceSafe(w,c.pos())
          ||!w.level.getBlockState(c.pos()).equals(seen.state())){finishResource(w,"RESOURCE_STALE");return;}
       boolean ordinaryMineral=!mineTask(c)&&!terrainTask(c)&&MiningResources.mineral(seen.state())!=null;
       if(ordinaryMineral&&!mineralCutSafe(w,c.pos())){finishResource(w,"MINERAL_RECOVERY_GROUND_CHANGED");return;}
       if(seen.state().is(BlockTags.LOGS)&&!mineTask(c)&&w.activeAidDependency==null&&processLive(w)&&w.treeWork==null){
         w.treeWork=new TreeWorkEvidence(resourceCell(c.pos()));w.stemStates.put(c.pos().immutable(),seen.state());beginForestryJournal(w,c.pos(),c.item());refreshStem(w);
       }
       if(!sight(w,c.pos(),false)&&w.treeWork!=null&&tryClearance(w,c.pos(),seen.state(),"START"))return;
       if(!w.level.getBlockState(c.pos()).equals(seen.state())||seen.state().is(BlockTags.LOGS)&&!Objects.equals(resource(w,c.pos(),seen.state()),c.item())){finishResource(w,"RESOURCE_STALE");return;}
       if(!reach(w,c.pos(),false)){
         if(mineTask(c)){
           var station=pos(w.group.mineSite.service());
           var attempted=w.approachTried.computeIfAbsent(c.pos(),k->new HashSet<>());
           if(!station.equals(a.blockPosition())&&!attempted.contains(station)&&expeditionStand(w,station)&&startMove(w,station)){
             attempted.add(station);w.phase="APPROACH";report(w,"MINE_SERVICE_APPROACH","site="+station.toShortString()+" target="+c.pos().toShortString());
           }else finish(w,false,"MINE_PROJECT_APPROACH_FAILED");
           return;
         }
         if(w.support!=null){finishResource(w,"SUPPORT_TARGET_UNREACHABLE");return;}
         if(w.approachTried.getOrDefault(c.pos(),Set.of()).size()>=2&&tryVertical(w,c.pos()))return;
         if(approach(w,c.pos()))w.phase="APPROACH";
         else if(!tryVertical(w,c.pos())&&!startTerrainFallback(w,c.pos(),"START",false))finish(w,false,"NO_RESOURCE_APPROACH");
         return;
       }
       if(seen.state().is(BlockTags.LOGS)&&!targets(w).owns(a.getUUID(),w.task.id(),resourceCell(c.pos()))){finishResource(w,"TREE_TARGET_CLAIM_LOST");return;}
       if(w.treeWork!=null&&w.forestryBinding==null)beginForestryJournal(w,c.pos(),c.item());
       if(!freeHand(w)||!MiningAuthority.grant(a,w.level,c.pos(),c.pos())){finishResource(w,"MINING_DENIED");return;}
       var task=w.task;var project=w.group.mineSite;
       java.util.function.BooleanSupplier minePermit=()->w.task==task&&processLive(w)&&w.group.mineSite==project&&mineCandidateMatches(project,c)
           &&mineCellSafe(w,c.pos(),pos(project.service()));
       boolean assigned=terrainTask(c)?mine.assignExcavation(a,c.pos(),miningPolicy(w),()->w.task==task&&processLive(w)&&terrainSourceSafe(w,c.pos())):
         mineTask(c)?(MiningResources.mineral(seen.state())!=null?mine.assignScoped(a,c.pos(),miningPolicy(w),minePermit):
           MiningResources.plannedRockOutput(seen.state())!=null?mine.assignPlannedMineRock(a,c.pos(),miningPolicy(w),minePermit):
           mine.assignExcavation(a,c.pos(),miningPolicy(w),minePermit)):
          w.treeWork!=null?mine.assignScoped(a,c.pos(),miningPolicy(w),()->w.task==task&&processLive(w)&&resourceSurfaceSafe(w,c.pos())&&targets(w).owns(a.getUUID(),task.id(),resourceCell(c.pos()))):
          ordinaryMineral?mine.assignScoped(a,c.pos(),miningPolicy(w),()->w.task==task&&processLive(w)&&mineralCutSafe(w,c.pos())):
          mine.assign(a,c.pos(),miningPolicy(w));
       if(!assigned){MiningAuthority.revoke(a.getUUID());finishResource(w,"MINING_DENIED");return;}
       w.miningProcess=mine.process(a);if(w.miningProcess==null){finishResource(w,"MINING_HANDLE_LOST");return;}
       w.activeResourcePos=c.pos();w.resourceExpected=seen.state();w.phase="MINING";
       if(!mineTask(c)&&!terrainTask(c)&&w.activeAidDependency==null&&processLive(w)&&(seen.state().is(BlockTags.LOGS)||MiningResources.mineral(seen.state())!=null)){
         int limit=ResourceProcessAdvisor.batchLimit(c.item(),w.group.mineralNeed);
         if(seen.state().is(BlockTags.LOGS)){
           if(w.treeWork!=null){
             refreshStem(w);limit=TreeWorkEvidence.MAX_STEM;
             report(w,"TREE_STEM_TARGET","site="+c.pos().toShortString()+" observed_length="+w.stemLength+" top_observed="+w.treeWork.topObserved());
           }
         }
         w.harvestProcess=new ResourceProcessAdvisor(resourceCell(c.pos()),c.item(),limit);w.harvestProcess.attempt(resourceCell(c.pos()));
         report(w,"RESOURCE_PROCESS_BEGIN","target="+c.pos().toShortString()+" item="+c.item()+" limit="+limit);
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
       if(heatLoad(c)||collectHeat(c)){
         if(heatLoad(c)&&(!Objects.equals(c.pos(),w.furnace)||!furnaceAvailable(w))){finish(w,false,"HEAT_SITE_DEFERRED");return;}
         if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FURNACE_APPROACH_FAILED");return;}
         if(w.group.uncertainHeatSites.contains(c.pos())||!furnaceAuthorized(w,c.pos())){finish(w,false,"FURNACE_AUTHORITY_LOST");return;}
         if(collectHeat(c)){
           var h=w.group.heat;var parent=w.group.commitments.current(a.getUUID()).orElse(null);
           if(parent==null||!parent.id().equals(w.taskMission)||!heatCandidateLive(w,c,parent)){finish(w,false,"HEAT_STALE");return;}
           String result=NativeHeat.inspectCollect(a,c.pos(),h.facility(),h.work(),now);
           if(result.equals("HEAT_COLLECTED")){a.present(ActionPresentation.SMELT,a.inventory().presentationStack(c.item()),c.pos(),14,true);w.group.planDirty=true;report(w,"HEAT_COLLECTED","batch="+h.work().id()+" item="+c.item()+" qty="+c.quantity());finish(w,true,result);w.group.heat=null;}
           else if(result.contains("UNKNOWN")||result.equals("HEAT_FACILITY_CHANGED")){if(result.contains("UNKNOWN"))w.group.uncertainHeatSites.add(c.pos().immutable());h.work().abandon();w.group.heat=null;deferHeatSite(w,h.site(),result);if(w.localPlan!=null&&w.localPlan.waitingHeat(h.work().id()))w.localPlan=null;
           report(w,"HEAT_ABANDONED","batch="+h.work().id()+" reason="+result);finish(w,false,result);}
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
         var site=heatSite(w,c.pos());
         if(!w.group.heatRetry.mayRetry(site,now)){finish(w,false,"HEAT_SITE_DEFERRED");return;}
         var work=new HeatWork(a.getUUID(),parent==null?null:parent.id(),spec,now);
         String result=NativeHeat.load(a,c.pos(),f,work);
         if(!result.equals("HEAT_LOADED")){
           if(result.equals("FURNACE_OCCUPIED"))deferHeatSite(w,site,result);
           if(result.contains("UNKNOWN"))w.group.uncertainHeatSites.add(c.pos().immutable());
           finish(w,false,result);return;
         }
         w.group.heatRetry.verifiedAvailable(site);
         w.group.heat=new Heating(c.pos().immutable(),f,work,site);
         if(technology(w)&&TechChainTrace.enabled()){w.techHeatBatch=work.id();w.techHeatSlots=TechChainTrace.furnace(f);}
         w.group.aidHeatRequest=dep==null?null:dep.request();
         a.present(ActionPresentation.SMELT,new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(spec.input()))),c.pos(),14,true);
         report(w,"HEAT_LOADED","batch="+w.group.heat.work().id()+" recipe="+spec.recipe()+" input="+spec.input()+" qty="+spec.quantity()+" fuel="+spec.fuel()+" native_wait=true");
         finish(w,true,"HEAT_LOADED_PENDING_OUTPUT");
         if(dep!=null)closeMission(w,SettlementCommitments.State.PAUSED,"native heat pending; no aid delivery credit");
         return;
       }
       boolean ruleCraft=c.offer().target().startsWith("rule:");
       var advice=w.activeCraft;var mid=w.activeCraftMission;
       // A mismatched recipe/station is not an executable craft or a reason to travel.
       if(ruleCraft&&(advice==null||mid==null&&!w.activeCraftEmergency
          ||advice.first().filter(step->ProductionContinuity.matchesCraftOffer(step,c.offer().target(),c.item(),c.pos()!=null)).isEmpty())){
         finish(w,false,"CRAFT_PLAN_STALE");return;
       }
       if(c.pos()!=null&&(!land(w,c.pos())||!CraftBackend.station(a,w.level,c.pos()))){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"STATION_APPROACH_FAILED");return;}
       if(ruleCraft){
         var task=w.task;var step=advice.first().orElseThrow();
         // The table has a transient native CraftingInput, not a persistent block inventory.
         // Keep the live lease across a bounded tick boundary; revalidate recipe, table,
         // actor, stock and mission at commit. No background thread touches the level.
         if(technology(w)&&c.pos()!=null){
           if(!w.phase.equals("TECH_CRAFT_PENDING")){
             w.phase="TECH_CRAFT_PENDING";w.ready=now+1;
             report(w,"TECH_TABLE_INTERACTION_PENDING","recipe="+step.reference()+" site="+c.pos().toShortString()+" lease="+task.id());
             return;
           }
           if(now<w.ready)return;
         }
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
       if(c.offer().target().startsWith("farm-clear:")){
         var mission=w.group.commitments.current(a.getUUID()).orElse(null);
         if(mission==null||mission.goal().purpose()!=Purpose.CULTIVATE||!mission.id().equals(w.taskMission)||hoeSlot(w)<0
            ||count(CraftBackend.plainStock(a.inventory().stage()),"minecraft:wheat_seeds")==0||!soilRejection(w,c.pos(),true,true).equals("CLEAR_GRASS")){
           finish(w,false,"FARM_CLEAR_STALE");return;
         }
       }
       String result=collectSeed(w,c.pos());finish(w,result.startsWith("SEED_OBSERVED")||result.startsWith("SEED_SOURCE_EXHAUSTED"),result);
     }
     case FEED_ANIMAL -> {
       if(!(c.enemy() instanceof Animal target)||!animalTaskLive(w,target)){finish(w,false,"ANIMAL_FEED_STALE");return;}
       if(a.distanceToSqr(target)>9){
         if(w.animalApproaches++<2&&approach(w,target.blockPosition())){w.phase="ANIMAL_APPROACH";return;}
         finish(w,false,"ANIMAL_APPROACH_FAILED");return;
       }
       String result=feedAnimal(w,c);finish(w,result.equals("ANIMAL_FEED_OBSERVED"),result);
     }
     case REPLANT -> {
       if(!reach(w,c.pos(),true)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"REPLANT_APPROACH_FAILED");return;}
       String result=replant(w,c);finish(w,result.equals("SAPLING_PLANTED"),result);
     }
     case TILL -> {
       if(!reach(w,c.pos().below(),false)||!waterNear(w,c.pos())&&!reach(w,c.pos(),true)){
         if(approach(w,c.pos().below()))w.phase="APPROACH";else finish(w,false,"SOIL_APPROACH_FAILED");return;
       }
       String result=till(w,c.pos());
       if(result.equals("SOIL_TILLED")&&!waterNear(w,c.pos())){
         // Both effects run within this same admitted cultivation action, without a random-tick gap.
         String planted=plant(w,c.pos());
         if(planted.equals("CROP_PLANTED")){report(w,"DRY_PLOT_STARTED","site="+c.pos().toShortString());finish(w,true,"DRY_PLOT_PLANTED");return;}
         finish(w,false,"DRY_SOW_"+planted);return;
       }
       finish(w,result.equals("SOIL_TILLED"),result);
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
       if(irrigation(c)){
         boolean filling=c.offer().target().startsWith("irrigate:fill:");
         if(!reach(w,c.pos(),true)){
           if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"IRRIGATION_APPROACH_FAILED");return;
         }
         var executing=w.task;String result=irrigate(w,c,filling);
         if(workers.get(w.actor.getUUID())==w&&w.task==executing)finish(w,result.equals("IRRIGATION_FILLED")||result.equals("IRRIGATION_PLACED"),result);
         return;
       }
       if(c.offer().kind()==WorkDirector.Kind.FACILITY&&w.actor.getBoundingBox().intersects(new AABB(c.pos()))){
         if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FACILITY_SELF_OCCUPIES_EFFECT");return;
       }
       if(!reach(w,c.pos(),c.offer().kind()!=WorkDirector.Kind.ROAD||accessGap(w,c)||w.group.shelterProject!=null&&c.offer().target().startsWith("engineering:"+w.group.shelterProject.id()+":"))){if(approach(w,c.pos()))w.phase="APPROACH";else if(!startTerrainFallback(w,c.pos(),"START",false))finish(w,false,"PLACEMENT_APPROACH_FAILED");return;}
       var executing=w.task;
       boolean traceFacility=technology(w)&&TechChainTrace.enabled()&&c.offer().kind()==WorkDirector.Kind.FACILITY;
       var physicalBefore=traceFacility?TechChainTrace.capture(a):null;
       String blockBefore=traceFacility?id(w.level.getBlockState(c.pos())):null;
       String result=projectLight(w,c)?lightBuild(w,c):c.offer().kind()==WorkDirector.Kind.ROAD&&w.group.shelterProject!=null&&c.offer().target().startsWith("engineering:"+w.group.shelterProject.id()+":")?shelterBuild(w,c):build(w,c);
       if(traceFacility&&result.equals("PLACED"))TechChainTrace.emit(a,"PLACE",physicalBefore,"site",TechChainTrace.site(c.pos()),
         "block_before",blockBefore,"block_after",id(w.level.getBlockState(c.pos())),"item",c.item());
       if(workers.get(w.actor.getUUID())==w&&w.task==executing)finish(w,result.equals("PLACED"),result);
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
 /** AR2-01 narrow bridge: legacy Mission/lease are references, not yet AR2-02 Task/Intent contracts. */
 private Optional<PlacementInteraction.Scope> tableScope(Worker w,Candidate c,WorkDirector.Ledger.Task expected,UUID missionId){
   if(expected==null||missionId==null||workers.get(w.actor.getUUID())!=w||w.task!=expected||w.selected!=c
      ||!Objects.equals(w.taskMission,missionId)||!processLive(w)||c.offer().kind()!=WorkDirector.Kind.FACILITY
      ||!"table".equals(w.buildRole)||!TablePlacementPort.ITEM.equals(c.item())||!land(w,c.pos())||!inBase(w,c.pos())||baseAccess(w,c.pos(),committedTable(w,c.pos()))
      ||!w.group.facilityPlan.site("table").filter(c.pos()::equals).isPresent()
      ||!w.group.board.mayBuild("table",w.actor.getUUID(),w.level.getGameTime()))return Optional.empty();
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission==null||!mission.id().equals(missionId)||mission.goal().purpose()!=Purpose.FACILITY||!"table".equals(mission.goal().subject()))return Optional.empty();
   var intent=w.facilityIntent;
   if(intent==null||!intent.mission().equals(missionId)||!w.group.facilityTasks.owns(intent.task(),w.actor.getUUID(),missionId,interactionSite(w,c.pos())))return Optional.empty();
   return Optional.of(new PlacementInteraction.Scope(interactionSession,w.level.dimension().location().toString(),
       w.actor.getUUID(),w.interactionGeneration,w.interactionEpoch,Optional.ofNullable(w.group.sponsor),intent.task(),missionId,intent.id(),expected.id()));
 }
 private PlacementInteraction.Site interactionSite(Worker w,BlockPos p){
   return new PlacementInteraction.Site(w.level.dimension().location().toString(),p.getX(),p.getY(),p.getZ());
 }
 private void markTableUncertain(Worker w,FacilityIntent intent,UUID operation,String reason){
   if(w.group.facilityTasks.uncertain(intent.task(),intent.mission(),operation)){
     recoveryFences.computeIfAbsent(intent.site(),k->new HashSet<>()).add(w.group.id);
     archiveGroup(w);
     SkyLynMod.LOG.info("SKYLYN_WORK tick="+w.level.getGameTime()+" actor="+w.actor.getUUID()+" task="+operation+" mission="+intent.mission()+" event=ORG_TASK_UNCERTAIN pos="+w.actor.blockPosition().toShortString()+" org_task="+intent.task()+" operation="+operation+" reason="+reason);
   }
 }
 private PlacementInteraction.Receipt placeTableThroughPort(Worker w,Candidate c){
   var task=w.task;var mission=w.taskMission;var current=tableScope(w,c,task,mission);
   if(current.isEmpty())return null;
   var scope=current.get();
   var port=new TablePlacementPort(w.actor,w.level,c.pos(),scope,()->tableScope(w,c,task,mission),
       ()->placeable(w,c.pos())&&!baseAccess(w,c.pos(),committedTable(w,c.pos()))&&reach(w,c.pos(),true));
   var before=port.observe();
   if(before.isEmpty())return null;
   var proposal=new PlacementInteraction.Proposal(task.id(),PlacementInteraction.VERSION,port.profile().rules(),before.get(),TablePlacementPort.ITEM);
   report(w,"HOST_PLACE_PROPOSED","operation="+proposal.operation()+" contract="+PlacementInteraction.VERSION+" adapter="+port.profile().adapterVersion()
       +" session="+scope.session()+" world="+scope.world()+" generation="+scope.generation()+" epoch="+scope.authorityEpoch()+" sponsor="+scope.sponsor().map(UUID::toString).orElse("unknown")
       +" org_task="+scope.organizationTask()+" mission_ref="+scope.mission()+" intent_ref="+scope.intent()+" lease_ref="+scope.lease()+" rules="+proposal.rules()+" site="+c.pos().toShortString()
       +" before_tick="+before.get().tick()+" before_block="+before.get().block()+" before_item="+before.get().available());
   var receipt=placementInteraction.execute(proposal,port);
   SkyLynMod.LOG.info("SKYLYN_WORK tick="+w.level.getGameTime()+" actor="+scope.actor()+" task="+scope.lease()+" mission="+scope.mission()
       +" event=HOST_PLACE_RECEIPT pos="+w.actor.blockPosition().toShortString()+" operation="+receipt.operation()+" org_task="+scope.organizationTask()+" intent_ref="+scope.intent()+" admission="+receipt.admission()+" native="+receipt.nativeStatus()
       +" effect="+receipt.effect()+" attribution="+receipt.attribution()+" reason="+receipt.reason()
       +" after_tick="+receipt.after().map(PlacementInteraction.Observation::tick).orElse(-1L)
       +" after_block="+receipt.after().map(PlacementInteraction.Observation::block).orElse("unknown")
       +" after_item="+receipt.after().map(PlacementInteraction.Observation::available).orElse(-1));
   return receipt;
 }
 private boolean restrictedScope(Worker w,Candidate c,WorkDirector.Ledger.Task task){
   return workers.get(w.actor.getUUID())==w&&w.selected==c&&w.task==task&&processLive(w);
 }
 private String shelterBuild(Worker w,Candidate c){
   var project=w.group.shelterProject;var p=c.pos();var task=w.task;var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(project==null||mission==null||!mission.goal().key().equals("INFRASTRUCTURE:shelter")||!c.offer().target().startsWith("engineering:"+project.id()+":")||!restrictedScope(w,c,task)||siteFenced(interactionSite(w,p)))return "SHELTER_STALE";
   var work=project.pending(resourceCell(p)).orElse(null);
   if(work==null||!work.material().equals(c.item())||!w.level.getBlockState(p).isAir()||!reach(w,p,true)||!shelterGeometry(w,p))return "SHELTER_STALE";
   var before=w.actor.inventory().stage();var staged=w.actor.inventory().stage();boolean found=false;
   for(int j=0;j<staged.getContainerSize();j++){var st=staged.getItem(j);if(item(st).equals(work.material())&&st.getComponentsPatch().isEmpty()){st.shrink(1);found=true;break;}}
   if(!found)return "SHELTER_INPUT_MISSING";
   var key=net.minecraft.resources.ResourceLocation.tryParse(work.result());
   if(key==null||!BuiltInRegistries.BLOCK.containsKey(key)||!SurvivalEngineering.isShelterMaterial(work.material()))return "SHELTER_MATERIAL_INVALID";
   var result=new RestrictedActorPlacement(w.actor,w.level,p,BuiltInRegistries.BLOCK.get(key).defaultBlockState(),w.level.getBlockState(p),w.level.getBlockState(p.below()),before,staged,
      ()->known(w,p)&&known(w,p.below()),()->restrictedScope(w,c,task)&&land(w,p),
      ()->w.level.getBlockState(p).isAir()&&reach(w,p,true),()->shelterGeometry(w,p)).place();
   if(result.status()==PlacementInteraction.NativeStatus.UNKNOWN){
     restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "SHELTER_EFFECT_UNKNOWN";
   }
   if(result.status()!=PlacementInteraction.NativeStatus.APPLIED)return "SHELTER_DENIED_"+result.reason();
   int debit=count(CraftBackend.plainStock(before),c.item())-count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item());
   if(!restrictedScope(w,c,task)||!project.observed(project.id(),resourceCell(p),work.expected(),id(w.level.getBlockState(p)),debit)){
     restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "SHELTER_RECEIPT_UNCONFIRMED";
   }
   w.group.shelterProgressAt=w.level.getGameTime();w.group.planDirty=true;w.group.observedMap.stand(resourceCell(p),w.level.getGameTime(),false);
   w.actor.present(ActionPresentation.PLACE,new ItemStack(BuiltInRegistries.BLOCK.get(key).asItem()),p,12,true);
   rememberProject(w,project,EngineeringAssets.Kind.SHELTER);
   report(w,"SHELTER_BLOCK_OBSERVED","project="+project.id()+" site="+p.toShortString()+" debit="+debit+" remaining="+project.pending().size());
   if(project.accepted())report(w,"SHELTER_CONSTRUCTION_OBSERVED","project="+project.id()+" cells="+project.entries().size()+" access_unverified=true");
   return "PLACED";
 }
 /** L4 placement. Shared table uses AR2-01 port; other mechanisms retain legacy behavior. */
 private boolean accessGap(Worker w,Candidate c){
   var project=w.group.accessProject;
   return project!=null&&c.offer().kind()==WorkDirector.Kind.ROAD&&c.offer().target().startsWith("engineering:"+project.id()+":")
     &&project.pending(resourceCell(c.pos())).filter(work->work.expected().equals("minecraft:air")).isPresent();
 }
 private String build(Worker w,Candidate c){
   var p=c.pos();var l=w.level;boolean road=c.offer().kind()==WorkDirector.Kind.ROAD;
   if(siteFenced(interactionSite(w,p)))return "PLACEMENT_UNKNOWN_SITE_FENCED";
   if(!live(w)||!land(w,p)||!reach(w,p,!road||accessGap(w,c))||c.offer().kind()==WorkDirector.Kind.FACILITY&&!inBase(w,p))return "PLACEMENT_DENIED";
   EngineeringProject project=road?w.group.accessProject:null;
   EngineeringProject.Work roadWork=project==null?null:project.pending(resourceCell(p)).orElse(null);
   if(road){
     var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     if(project==null||roadWork==null||mission==null||mission.goal().purpose()!=Purpose.INFRASTRUCTURE||!mission.id().equals(w.taskMission)
       ||!c.offer().target().startsWith("engineering:"+project.id()+":")||!roadWork.material().equals(c.item())||!roadSite(w,p,roadWork,true))return "ROAD_STALE";
   }
   else if(!placeable(w,p))return "PLACEMENT_STALE";
   var block=road?BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(roadWork.result())):c.item().equals("minecraft:torch")?Blocks.TORCH:c.item().equals("minecraft:chest")?Blocks.CHEST:c.item().equals("minecraft:furnace")?Blocks.FURNACE:Blocks.CRAFTING_TABLE;
   if(!road&&baseAccess(w,p,c.offer().kind()==WorkDirector.Kind.FACILITY&&w.buildRole!=null&&w.group.facilityPlan.site(w.buildRole).filter(p::equals).isPresent()))return "BASE_ACCESS_RESERVED";
   if(c.offer().kind()!=WorkDirector.Kind.FACILITY&&w.group.facilityPlan.snapshot().containsValue(p))return "PLANNED_FACILITY_RESERVED";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     if(w.group.board.snapshot().containsValue(p)||w.buildRole==null||!w.group.facilityPlan.site(w.buildRole).filter(p::equals).isPresent())return "FACILITY_SITE_OCCUPIED_OR_UNPLANNED";
     updateLayout(w,true);
     if(w.buildRole==null||!Double.isFinite(facilityScore(w,p,w.buildRole)))return "BASE_LAYOUT_CHANGED";
     var g=w.group;var sites=facilityCells(g);var plots=farmCells(g);
     if(!SettlementSpaceAdvisor.admits(g.layout,g.layoutStands,sites,plots,w.buildRole,resourceCell(p)))return "BASE_SERVICE_DISCONNECTED";
     var proposed=new TreeMap<>(intendedFacilityCells(g));proposed.put(w.buildRole,resourceCell(p));
     var next=SettlementSpaceAdvisor.layout(g.layout.center(),g.layoutStands,proposed,plots);
     var plannedBefore=new TreeMap<>(proposed);plannedBefore.remove(w.buildRole);
     var beforePlan=SettlementSpaceAdvisor.layout(g.layout.center(),g.layoutStands,plannedBefore,plots);
     if(!next.service().containsKey(w.buildRole)||!next.service().keySet().containsAll(beforePlan.service().keySet()))return "PLANNED_SERVICE_DISCONNECTED";
     // Verify actual stand conditions on the observed service route; this does not prove a native route exists.
     for(var cell:next.access()){
       var q=new BlockPos(cell.x(),cell.y(),cell.z());
       if(!walkStand(w,q)){
         if(known(w,q)&&sight(w,q,w.level.getBlockState(q).isAir()))g.observedMap.stand(cell,l.getGameTime(),false);
         return "BASE_SERVICE_STALE";
       }
       if(!land(w,q))return "BASE_SERVICE_OUTSIDE_AUTHORITY";
     }
   }
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
     if(mission==null||mission.goal().purpose()!=Purpose.FACILITY||!Objects.equals(mission.goal().subject(),w.buildRole)||!currentObjective(w,mission.goal()))return "FACILITY_DEMAND_CHANGED";
   }
   if(block==Blocks.CHEST&&!chestClear(w,p))return "CHEST_SPACING";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY&&(w.buildRole==null||!w.group.board.reserve(w.buildRole,w.actor.getUUID(),l.getGameTime(),l.getGameTime()+300)))return "FACILITY_ALREADY_AVAILABLE";
   var state=block.defaultBlockState();if(!state.canSurvive(l,p))return "SUPPORT_INVALID";
   ItemStack shown;PlacementInteraction.Receipt tableReceipt=null;FacilityIntent tableIntent=null;
   if(c.offer().kind()==WorkDirector.Kind.FACILITY&&block==Blocks.CRAFTING_TABLE){
     var task=w.task;var mission=w.taskMission;tableIntent=w.facilityIntent;
     var receipt=placeTableThroughPort(w,c);
     if(receipt==null)return "PLACEMENT_PORT_PRECONDITION";
     if(!receipt.confirmed()){
       if(receipt.effect()==PlacementInteraction.Effect.UNKNOWN&&tableIntent!=null)markTableUncertain(w,tableIntent,receipt.operation(),"HOST_EFFECT_UNKNOWN");
       return receipt.effect()==PlacementInteraction.Effect.UNKNOWN?"PLACEMENT_PORT_EFFECT_UNKNOWN":"PLACEMENT_PORT_DENIED_"+receipt.reason();
     }
     tableReceipt=receipt;
     // The observed Host effect remains real even if a callback revoked the mission.
     // Only the current organizational owner may accept/register it.
     if(tableScope(w,c,task,mission).isEmpty()){
       if(tableIntent!=null)markTableUncertain(w,tableIntent,receipt.operation(),"AUTHORITY_CHANGED");
       return "PLACEMENT_OBSERVED_AUTHORITY_CHANGED";
     }
     shown=new ItemStack(Items.CRAFTING_TABLE);
   }else{
   var before=w.actor.inventory().stage();var staged=w.actor.inventory().stage();boolean found=false;shown=ItemStack.EMPTY;
   for(int i=0;i<staged.getContainerSize();i++){var s=staged.getItem(i);if(!s.isEmpty()&&s.getComponentsPatch().isEmpty()&&item(s).equals(c.item())){shown=s.copyWithCount(1);s.shrink(1);found=true;break;}}
   if(!found)return "INPUT_MISSING";
   if(!StorageExecution.same(before,w.actor.inventory().stage()))return "PLACEMENT_INPUT_STALE";
   if(road){
     var task=w.task;
     var applied=new RestrictedActorPlacement(w.actor,l,p,state,l.getBlockState(p),l.getBlockState(p.below()),before,staged,
       ()->known(w,p)&&known(w,p.below())&&known(w,p.above()),
       ()->restrictedScope(w,c,task)&&land(w,p)&&land(w,p.above()),
       ()->roadSite(w,p,roadWork,true),
       ()->roadGeometry(w,p,roadWork)).place();
     if(applied.status()==PlacementInteraction.NativeStatus.UNKNOWN){
       restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "ROAD_EFFECT_UNKNOWN";
     }
     if(applied.status()!=PlacementInteraction.NativeStatus.APPLIED)return "ROAD_DENIED_"+applied.reason();
     int debit=count(CraftBackend.plainStock(before),c.item())-count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item());
     if(!restrictedScope(w,c,task)||w.group.accessProject!=project||!project.observed(project.id(),resourceCell(p),roadWork.expected(),id(l.getBlockState(p)),debit)){
       restrictedMutationFences.add(interactionSite(w,p));project.block(project.id(),resourceCell(p),EngineeringProject.State.UNCONFIRMED);return "ENGINEERING_RECEIPT_UNCONFIRMED";
     }
     w.group.planDirty=true;w.group.roadHistory.add(resourceCell(p));rememberProject(w,project,EngineeringAssets.Kind.ROAD);w.actor.present(ActionPresentation.PLACE,shown,p,12,true);
     if(roadWork.expected().equals("minecraft:air")){
       report(w,"ACCESS_REPAIR_OBSERVED","site="+p.toShortString()+" debit="+debit+" traversal_proven=false");
       for(var notice:w.group.distress.current(w.level.getGameTime()))if(resourceCell(p).equals(notice.gap())){
         var peer=workers.get(notice.actor());
         if(peer!=null&&peer.group==w.group&&live(peer)){peer.cooldown.remove("SCOUT:escape-return:"+peer.actor.getUUID());peer.nextDecision=w.level.getGameTime();
           report(w,"RESCUE_ACCESS_REPAIRED","recipient="+peer.actor.getUUID()+" site="+p.toShortString()+" recipient_arrived=false");}
       }
     }
     report(w,"ENGINEERING_PLACED","project="+project.id()+" site="+p.toShortString()+" material="+c.item()+" remaining="+project.pending().size());return "PLACED";
   }
   w.actor.inventory().commit(staged);
   if(!StorageExecution.same(staged,w.actor.inventory().stage()))return "PLACEMENT_UNCONFIRMED_INPUT";
   if(!l.setBlock(p,state,Block.UPDATE_ALL)||!l.getBlockState(p).is(block))return "PLACEMENT_UNCONFIRMED_INPUT_CONSUMED";
   }
   w.actor.present(ActionPresentation.PLACE,shown,p,12,true);
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){if(!w.group.board.confirm(w.buildRole,w.actor.getUUID(),p.immutable(),l.getGameTime())){
     if(tableIntent!=null&&tableReceipt!=null)markTableUncertain(w,tableIntent,tableReceipt.operation(),"REGISTRATION_UNCONFIRMED");
     return "FACILITY_REGISTRATION_UNCONFIRMED";
   }
   if(tableIntent!=null&&tableReceipt!=null){
     if(!w.group.facilityTasks.accept(tableIntent.task(),w.actor.getUUID(),tableIntent.mission(),tableReceipt,true)){
       markTableUncertain(w,tableIntent,tableReceipt.operation(),"ORG_ACCEPTANCE_UNKNOWN");return "ORG_TASK_ACCEPTANCE_UNKNOWN";
     }
     archiveGroup(w);report(w,"ORG_TASK_ACCEPTED","org_task="+tableIntent.task()+" mission_ref="+tableIntent.mission()+" operation="+tableReceipt.operation());
   }
   remember(w,WorldMemory.Kind.FACILITY,p,w.buildRole);w.group.planDirty=true;report(w,"FACILITY_SHARED","group="+w.group.id+" role="+w.buildRole+" site="+p.toShortString());}
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     w.group.observedMap.stand(resourceCell(p),l.getGameTime(),false);updateLayout(w,true);
   }
   if(block==Blocks.CRAFTING_TABLE){
     w.station=p.immutable();
     if(c.offer().kind()==WorkDirector.Kind.FACILITY)report(w,"HOST_PLACE_REGISTERED","operation="+w.task.id()+" org_task="+tableIntent.task()+" intent_ref="+tableIntent.id()+" site="+p.toShortString()+" role="+w.buildRole);
   }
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
 private static boolean irrigation(Candidate c){return c.offer().kind()==WorkDirector.Kind.ROAD&&c.offer().target().startsWith("irrigate:");}
 private static boolean waterSource(Worker w,BlockPos p){
   return known(w,p)&&w.level.getBlockState(p).is(Blocks.WATER)&&w.level.getFluidState(p).isSource();
 }
 private boolean containedWaterCell(Worker w,BlockPos p,boolean fill){
   if(!land(w,p)||!land(w,p.below())||!known(w,p.above())||w.level.dimensionType().ultraWarm()||siteFenced(interactionSite(w,p))||shelterReserved(w,p)||plannedMineCell(w,p)||baseAccess(w,p)||farmNear(w,p,0))return false;
   if(!w.level.getBlockState(p.below()).isFaceSturdy(w.level,p.below(),Direction.UP)||!w.level.getBlockState(p.above()).isAir())return false;
   if(fill?!waterSource(w,p):!w.level.getBlockState(p).isAir())return false;
   // All affected neighboring cells must be loaded and legal. The destination
   // is an existing one-cell depression; no uncontrolled water flow.
   for(var d:Direction.Plane.HORIZONTAL){
     var q=p.relative(d);
     if(!land(w,q)||shelterReserved(w,q)||plannedMineCell(w,q))return false;
     if(!w.level.getBlockState(q).isFaceSturdy(w.level,q,d.getOpposite()))return false;
   }
   if(fill){
     if(w.group.farm.snapshot().stream().anyMatch(plot->Math.abs(plot.cell().getX()-p.getX())<=4&&Math.abs(plot.cell().getZ()-p.getZ())<=4&&Math.abs(plot.cell().getY()-p.getY())<=2))return false;
     if(w.group.irrigationSites.contains(p))return false;
   }
   return !w.actor.getBoundingBox().intersects(new AABB(p))&&w.level.getEntities(w.actor,new AABB(p)).isEmpty();
 }
 private boolean irrigationWalls(Worker w,BlockPos p){
   if(!known(w,p.below())||!w.level.getBlockState(p.below()).isFaceSturdy(w.level,p.below(),Direction.UP))return false;
   for(var d:Direction.Plane.HORIZONTAL)if(!land(w,p.relative(d))||!w.level.getBlockState(p.relative(d)).isFaceSturdy(w.level,p.relative(d),d.getOpposite()))return false;
   return true;
 }
 private boolean irrigationValue(Worker w,BlockPos p){
   if(!containedWaterCell(w,p,false)||!inBase(w,p)||!sight(w,p,true))return false;
   int soil=0;
   for(var d:Direction.Plane.HORIZONTAL){
     var q=p.relative(d);var crop=q.above();
     if(land(w,q)&&land(w,crop)&&known(w,crop.above())&&w.level.getBlockState(crop).isAir()&&w.level.getBlockState(crop.above()).isAir()
        &&(w.level.getBlockState(q).is(Blocks.DIRT)||w.level.getBlockState(q).is(Blocks.GRASS_BLOCK))&&!baseAccess(w,crop)&&!shelterReserved(w,crop)&&!plannedMineCell(w,crop)
        &&!w.group.facilityPlan.snapshot().containsValue(crop)&&!waterNear(w,crop))soil++;
   }
   return soil>=2;
 }
 private void clearIrrigationOpportunity(Worker w,String reason){
   if(w.group.irrigationWindow!=null){
     report(w,"IRRIGATION_OPPORTUNITY_CLOSED","opportunity="+w.group.irrigationWindow.id()+" reason="+reason);
     if(!reason.equals("native_source_confirmed")&&w.group.irrigationRetry.size()<64)w.group.irrigationRetry.put(w.group.irrigationWindow.target(),w.level.getGameTime()+1200);
   }
   w.group.irrigationBasin=null;w.group.irrigationWindow=null;
 }
 private boolean irrigationOpportunityLive(Worker w){
   var window=w.group.irrigationWindow;
   return window!=null&&window.live(w.level.getGameTime())&&window.target().equals(w.group.irrigationBasin)&&w.group.bucketReady;
 }
 private void irrigationOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   if(w.group.irrigationWindow!=null&&(!irrigationOpportunityLive(w)||w.group.farm.snapshot().size()>=w.group.desiredPlots))clearIrrigationOpportunity(w,"expired_or_no_demand");
   if(!w.group.bucketReady||w.group.farm.snapshot().size()>=w.group.desiredPlots||w.group.cx0||!w.group.profile.permits(new Goal(Purpose.CULTIVATE,"food",1,79,false,1)))return;
   boolean filled=count(stock,"minecraft:water_bucket")>0;
   if(!filled&&count(stock,"minecraft:bucket")<1)return;
   if(w.group.irrigationSites.size()>=8||workers.values().stream().anyMatch(x->x!=w&&x.group==w.group&&live(x)&&x.selected!=null&&irrigation(x.selected)))return;
   // Existing hydrated plots should be used rather than repeatedly moving water.
   if(out.stream().anyMatch(c->Set.of(WorkDirector.Kind.TILL,WorkDirector.Kind.PLANT,WorkDirector.Kind.HARVEST).contains(c.offer().kind())))return;
   w.group.irrigationRetry.entrySet().removeIf(e->e.getValue()<=w.level.getGameTime());
   var origin=w.actor.blockPosition();BlockPos basin=null;
   var committed=w.group.irrigationBasin;
   if(committed!=null){
     if(!known(w,committed)||!sight(w,committed,w.level.getBlockState(committed).isAir()))return;
     if(irrigationValue(w,committed))basin=committed;
     else clearIrrigationOpportunity(w,"observed_destination_invalid");
   }
   for(int i=0;basin==null&&i<24;i++){
     var offset=SOIL_OFFSETS.get(Math.floorMod(w.irrigationCursor++,SOIL_OFFSETS.size()));
     var q=origin.offset(offset);
     if(!w.group.irrigationRetry.containsKey(q)&&irrigationValue(w,q)&&sight(w,q,true)){basin=q.immutable();break;}
   }
   if(basin==null)return;
   if(w.group.irrigationWindow==null){
     w.group.irrigationBasin=basin;
     w.group.irrigationWindow=OpportunityWindow.open(basin,w.level.getGameTime(),600);
     report(w,"IRRIGATION_OPPORTUNITY_OPEN","opportunity="+w.group.irrigationWindow.id()+" site="+basin.toShortString()+" expires="+w.group.irrigationWindow.expires()+" owned=false");
   }
   if(filled){
     int before=out.size();offer(out,w,WorkDirector.Kind.ROAD,"irrigate:place:"+w.group.irrigationWindow.id()+":"+basin.toShortString(),basin,"minecraft:water_bucket",1,104,Math.sqrt(basin.distSqr(origin))/6,null,null,true);
     if(out.size()>before)w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),x->new HashMap<>()).put("CULTIVATE:food",1);
   }else{
     for(var q:w.group.water.keySet().stream().filter(q->q.distSqr(origin)<=100).sorted(Comparator.comparingDouble(q->q.distSqr(origin))).limit(12).toList()){
       if(!containedWaterCell(w,q,true)||!sight(w,q,true))continue;
       int before=out.size();offer(out,w,WorkDirector.Kind.ROAD,"irrigate:fill:"+w.group.irrigationWindow.id()+":"+q.toShortString(),q,"minecraft:bucket",1,102,Math.sqrt(q.distSqr(origin))/6,null,null,true);
       if(out.size()>before)w.scopes.computeIfAbsent(out.get(out.size()-1).offer().identity(),x->new HashMap<>()).put("CULTIVATE:food",1);
       break;
     }
   }
 }
 private String irrigate(Worker w,Candidate c,boolean fill){
   var p=c.pos();var task=w.task;var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(mission==null||mission.goal().purpose()!=Purpose.CULTIVATE||!restrictedScope(w,c,task)||!irrigationOpportunityLive(w)||!containedWaterCell(w,p,fill)||!reach(w,p,true))return "IRRIGATION_STALE";
   if(!c.offer().target().startsWith("irrigate:"+(fill?"fill:":"place:")+w.group.irrigationWindow.id()+":"))return "IRRIGATION_OPPORTUNITY_CHANGED";
   if(fill){
     if(w.group.irrigationBasin==null||!irrigationValue(w,w.group.irrigationBasin))return "IRRIGATION_BASIN_STALE";
   }else if(!irrigationValue(w,p)||!p.equals(w.group.irrigationBasin))return "IRRIGATION_BASIN_STALE";
   var before=w.actor.inventory().stage();var staged=w.actor.inventory().stage();
   var input=fill?Items.BUCKET:Items.WATER_BUCKET;var output=fill?Items.WATER_BUCKET:Items.BUCKET;
   boolean found=false;
   for(int j=0;j<staged.getContainerSize();j++){var st=staged.getItem(j);if(st.is(input)&&st.getComponentsPatch().isEmpty()){st.shrink(1);found=true;break;}}
   if(!found||!staged.addItem(new ItemStack(output)).isEmpty()||!StorageExecution.same(before,w.actor.inventory().stage()))return "IRRIGATION_INVENTORY_BLOCKED";
   var original=w.level.getBlockState(p);
   try{
     if(fill){
       // Vanilla source-specific BucketPickup, explicitly no player proxy.
       if(!(original.getBlock() instanceof net.minecraft.world.level.block.BucketPickup pickup))return "IRRIGATION_UNSUPPORTED_SOURCE";
       var actual=pickup.pickupBlock(null,w.level,p,original);
       if(!actual.is(Items.WATER_BUCKET)||actual.getCount()!=1||!actual.getComponentsPatch().isEmpty()||!w.level.getBlockState(p).isAir()||
          !restrictedScope(w,c,task)||!StorageExecution.same(before,w.actor.inventory().stage())){
         restrictedMutationFences.add(interactionSite(w,p));return "IRRIGATION_PICKUP_EFFECT_UNKNOWN";
       }
       w.actor.inventory().commit(staged);
       if(!StorageExecution.same(staged,w.actor.inventory().stage())){restrictedMutationFences.add(interactionSite(w,p));return "IRRIGATION_PICKUP_EFFECT_UNKNOWN";}
       w.group.water.remove(p);
     }else{
       var result=new RestrictedActorPlacement(w.actor,w.level,p,Blocks.WATER.defaultBlockState(),original,w.level.getBlockState(p.below()),before,staged,
         ()->known(w,p)&&known(w,p.below()),()->restrictedScope(w,c,task)&&land(w,p),
         ()->irrigationValue(w,p)&&reach(w,p,true),
         ()->land(w,p)&&!w.level.dimensionType().ultraWarm()&&irrigationWalls(w,p)).place();
       if(result.status()==PlacementInteraction.NativeStatus.UNKNOWN){restrictedMutationFences.add(interactionSite(w,p));return "IRRIGATION_PLACE_EFFECT_UNKNOWN";}
       if(result.status()!=PlacementInteraction.NativeStatus.APPLIED)return "IRRIGATION_PLACE_DENIED_"+result.reason();
       if(!restrictedScope(w,c,task)||!waterSource(w,p)){restrictedMutationFences.add(interactionSite(w,p));return "IRRIGATION_PLACE_EFFECT_UNKNOWN";}
       w.group.water.put(p.immutable(),w.level.getGameTime());w.group.irrigationSites.add(p.immutable());clearIrrigationOpportunity(w,"native_source_confirmed");
     }
   }catch(RuntimeException ex){restrictedMutationFences.add(interactionSite(w,p));return "IRRIGATION_EFFECT_UNKNOWN_"+ex.getClass().getSimpleName();}
   w.group.planDirty=true;w.actor.present(ActionPresentation.PLACE,new ItemStack(output),p,12,true);
   report(w,fill?"IRRIGATION_FILLED":"IRRIGATION_PLACED","site="+p.toShortString()+" input="+BuiltInRegistries.ITEM.getKey(input)+" output="+BuiltInRegistries.ITEM.getKey(output)+" native_source="+waterSource(w,p));
   return fill?"IRRIGATION_FILLED":"IRRIGATION_PLACED";
 }
 private static boolean waterNear(Worker w,BlockPos crop){
   return waterNear(w,crop,q->known(w,q)&&w.level.getBlockState(q).is(Blocks.WATER));
 }
 private static boolean waterNear(Worker w,BlockPos crop,java.util.function.Predicate<BlockPos> actualWater){
   var soil=crop.below();for(var q:w.group.water.keySet()){
     if(Math.abs(q.getX()-soil.getX())<=4&&Math.abs(q.getZ()-soil.getZ())<=4&&q.getY()>=soil.getY()&&q.getY()<=soil.getY()+1&&actualWater.test(q))return true;
   }return false;
 }
 private static boolean dryPilot(Worker w){
   var g=w.group;long now=w.level.getGameTime();
   if(g.profile!=DelegationProfile.FULL||g.cx0||g.bucketReady||!g.farm.snapshot().isEmpty()||g.desiredPlots==0)return false;
   boolean freshWater=g.water.entrySet().stream().anyMatch(e->now>=e.getValue()&&now-e.getValue()<=1200);
   return SurvivalDevelopment.dryPilot(true,g.bucketReady,freshWater,g.farm.snapshot().size(),g.desiredPlots,
     count(CraftBackend.plainStock(w.actor.inventory().stage()),"minecraft:wheat_seeds")>0,hoeSlot(w)>=0,true);
 }
 private static boolean soilSuitable(Worker w,BlockPos crop){return soilRejection(w,crop,true,false).equals("READY");}
 private static String soilRejection(Worker w,BlockPos crop,boolean requireReach,boolean clearGrass){
   return soilRejection(w,crop,requireReach,clearGrass,p->waterNear(w,p),dryPilot(w));
 }
 private static String soilRejection(Worker w,BlockPos crop,boolean requireReach,boolean clearGrass,java.util.function.Predicate<BlockPos> hydration,boolean dryPilot){
   var soil=crop.below();var l=w.level;
   if(!land(w,crop)||!land(w,soil)||!known(w,crop.above()))return "LAND";
   var cover=l.getBlockState(crop);
   boolean grass=clearGrass&&cover.is(Blocks.SHORT_GRASS);
   if(!cover.isAir()&&!grass||!l.getBlockState(crop.above()).isAir())return "COVER";
   var state=l.getBlockState(soil);
   if(!(state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT)))return "SOIL";
   // Dry wheat can grow slowly. Only a single, clear pilot is admitted,
   // with a real seed/hoe and immediate planting in the same action.
   boolean wet=hydration.test(crop);
   if(!wet&&(!dryPilot||!cover.isAir()))return "WATER_REQUIRED";
   if(!wet&&requireReach&&!reach(w,crop,true))return "DRY_PLANT_REACH";
   if(Math.max(l.getBrightness(LightLayer.SKY,crop),l.getBrightness(LightLayer.BLOCK,crop))<9)return "LIGHT";
   var target=grass?crop:soil;
   if(requireReach?!reach(w,target,false):!sight(w,target,false))return "SIGHT";
   // A single historical footstep is not a road. Keep all existing central,
   // repeated traffic, registered service-path and facility protections.
   if(shelterReserved(w,crop)||baseAccess(w,crop)||plannedMineCell(w,crop)||w.group.facilityPlan.snapshot().containsValue(crop)||w.group.farm.owns(crop)||!l.getEntities(w.actor,new AABB(crop)).isEmpty()||w.actor.getBoundingBox().intersects(new AABB(crop)))return "OCCUPIED_OR_ACCESS";
   if(w.group.board.snapshot().values().stream().anyMatch(p->p.distSqr(crop)<=4))return "FACILITY";
   int faces=0;for(var d:Direction.Plane.HORIZONTAL)if(walkStand(w,crop.relative(d))&&!farmNear(w,crop.relative(d),0))faces++;
   return faces>0?(grass?"CLEAR_GRASS":"READY"):"NO_STAND";
 }
 private FarmLedger.Stage refreshPlot(Worker w,FarmLedger.Plot<BlockPos> plot){
   var l=w.level;var a=w.actor;long now=l.getGameTime();
     var p=plot.cell();if(!known(w,p)||!known(w,p.below())||p.distSqr(a.blockPosition())>100)return null;
     if(HumanProtection.protectedNear(l,p)||HumanProtection.protectedNear(l,p.below())){
       w.group.farm.invalidate(p);forget(w,WorldMemory.Kind.FARM,p);w.group.planDirty=true;report(w,"PLOT_INVALID","site="+p.toShortString()+" reason=protected");return null;
     }
     var state=l.getBlockState(p);boolean visible=sight(w,p,state.isAir());
     if(!visible)return null;
     if(!l.getBlockState(p.below()).is(Blocks.FARMLAND)||!state.isAir()&&!state.is(Blocks.WHEAT)){
       w.group.farm.invalidate(p);forget(w,WorldMemory.Kind.FARM,p);w.group.planDirty=true;report(w,"PLOT_INVALID","site="+p.toShortString()+" reason=changed");return null;
     }
     var stage=state.isAir()?FarmLedger.Stage.TILLED:state.getBlock() instanceof CropBlock crop&&crop.isMaxAge(state)?FarmLedger.Stage.MATURE:FarmLedger.Stage.PLANTED;
     if(!w.group.farm.observe(p,stage,now)||!w.group.farm.owns(p)){w.group.planDirty=true;return null;}
     if(stage!=plot.stage()){
       w.group.planDirty=true;
       if(stage==FarmLedger.Stage.MATURE)report(w,"PLOT_MATURE_OBSERVED","site="+p.toShortString()+" harvests="+plot.harvests());
     }
   return stage;
 }
 private void observeFarm(Worker w){
   var plots=w.group.farm.snapshot();if(plots.isEmpty())return;
   for(int i=0;i<Math.min(8,plots.size());i++)refreshPlot(w,plots.get(Math.floorMod(w.farmObserveCursor++,plots.size())));
 }
 private static void reportHintProbe(Worker w,BlockPos crop,Map<BlockPos,BlockPos> hintSoils,Map<BlockPos,Long> hintObserved,Set<BlockPos> hintProbes,long now,String rejection){
   if(!hintProbes.contains(crop))return;
   report(w,"FARM_C2_HINT_PROBE","group="+w.group.id+" soil="+hintSoils.get(crop).toShortString()+" crop_site="+crop.toShortString()+" observed_tick="+hintObserved.get(crop)+" probe_tick="+now+" added_by_hint=true actual_rejection="+rejection);
 }
 private void farmOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   var l=w.level;var a=w.actor;long now=l.getGameTime();
   w.observedFarmSoils.entrySet().removeIf(e->now-e.getValue()>400);
   boolean seed=count(stock,"minecraft:wheat_seeds")>0;
   for(var plot:w.group.farm.snapshot()){
     var p=plot.cell();var stage=refreshPlot(w,plot);
     if(stage==null)continue;
     if(stage==FarmLedger.Stage.TILLED&&seed)offer(out,w,WorkDirector.Kind.PLANT,p.toShortString(),p,"minecraft:wheat_seeds",1,100,Math.sqrt(a.blockPosition().distSqr(p))/6,null,null,true);
     if(stage==FarmLedger.Stage.MATURE)offer(out,w,WorkDirector.Kind.HARVEST,p.toShortString(),p,"minecraft:wheat",1,116,Math.sqrt(a.blockPosition().distSqr(p))/6,null,null,true);
   }
   if(w.group.farm.planted()>=w.group.desiredPlots||w.group.farm.snapshot().size()>=w.group.desiredPlots)return;
   if(!seed||hoeSlot(w)<0){
     if(now-w.lastFarmDiagnostic>=200){w.lastFarmDiagnostic=now;report(w,"FARM_BLOCKED","seed="+seed+" hoe="+(hoeSlot(w)>=0)+" water_evidence="+w.group.water.size());}
     return;
   }
   var soils=new ArrayList<FoodSecurityAdvisor.Soil>();var cells=new HashMap<String,BlockPos>();
   var origin=a.blockPosition();var probes=new LinkedHashSet<BlockPos>();
   var rejects=new TreeMap<String,Integer>();var grassSites=new ArrayList<BlockPos>();
   var probeExamples=new TreeMap<String,BlockPos>();
   int soilCursorBefore=w.soilCursor,shoreCursorBefore=w.shoreCursor;
   var localOrder=new ArrayList<BlockPos>();
   for(int i=0;i<Math.min(32,SOIL_OFFSETS.size());i++){
     var lp=origin.offset(SOIL_OFFSETS.get(Math.floorMod(w.soilCursor++,SOIL_OFFSETS.size())));
     if(probes.add(lp))localOrder.add(lp);
   }
   var localProbes=new HashSet<BlockPos>(probes);
   // One read-only planning pass; neither memo is retained or used at execution.
   var actualWater=FarmProbeAdvisor.<BlockPos>decisionMemo(q->known(w,q)&&l.getBlockState(q).is(Blocks.WATER));
   var hydration=FarmProbeAdvisor.<BlockPos>decisionMemo(crop->waterNear(w,crop,actualWater));
   boolean dryPilot=dryPilot(w);
   var waters=w.group.water.keySet().stream().filter(q->q.distSqr(origin)<=196&&actualWater.test(q))
     .sorted(Comparator.comparingDouble(q->q.distSqr(origin))).limit(4).toList();
   for(int i=0;i<24&&!waters.isEmpty();i++){
     int cursor=Math.floorMod(w.shoreCursor++,waters.size()*SHORE_OFFSETS.size());
     var q=waters.get(cursor%waters.size());var off=SHORE_OFFSETS.get(cursor/waters.size());
     var candidate=q.offset(off.x(),off.y(),off.z());
     if(candidate.distSqr(origin)<=100)probes.add(candidate);
   }
   var hintProbes=new HashSet<BlockPos>();var hintSoils=new HashMap<BlockPos,BlockPos>();var hintObserved=new HashMap<BlockPos,Long>();
   if(w.group.farm.snapshot().size()<2){
     var candidates=new ArrayList<BlockPos>();
     for(var entry:w.observedFarmSoils.entrySet()){
       var soil=entry.getKey();var observed=entry.getValue();
       if(observed==null||now-observed<0||now-observed>400)continue;
       var crop=soil.above();
       if(!known(w,soil)||!known(w,crop)||crop.distSqr(origin)>100||probes.contains(crop))continue;
       candidates.add(crop);
     }
     Comparator<BlockPos> order=Comparator.comparingDouble((BlockPos p)->p.distSqr(origin)).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ);
     var hints=FarmProbeAdvisor.selectHints(candidates,crop->{
       // No dry, obstructed or stale soil hint may displace a rotating local probe.
       if(!known(w,crop.above())||!l.getBlockState(crop.above()).isAir())return false;
       var cover=l.getBlockState(crop);var soil=l.getBlockState(crop.below());
       return (cover.isAir()||cover.is(Blocks.SHORT_GRASS))&&(soil.is(Blocks.GRASS_BLOCK)||soil.is(Blocks.DIRT))&&hydration.test(crop);
     },order,w.soilCursor,localOrder.size());
     if(!hints.isEmpty()){
       int start=Math.floorMod(w.soilCursor,localOrder.size());
       for(int i=0;i<hints.size();i++){
         var p=localOrder.get((start+i)%localOrder.size());
         probes.remove(p);localProbes.remove(p);
       }
       for(var crop:hints){
         var soil=crop.below();
         probes.add(crop);hintProbes.add(crop);hintSoils.put(crop,soil);hintObserved.put(crop,w.observedFarmSoils.get(soil));
       }
     }
   }
   int localProbeCount=localProbes.size(),probeCount=probes.size();
   for(var p:probes){
     String rejection=soilRejection(w,p,false,true,hydration,dryPilot);
     if(rejection.equals("CLEAR_GRASS")){
       if(ledger.free(claim(w,p))&&!w.cooldown.containsKey("SEED_GATHER:farm-clear:"+p.toShortString()))grassSites.add(p);
       reportHintProbe(w,p,hintSoils,hintObserved,hintProbes,now,rejection);
       continue;
     }
     if(!rejection.equals("READY")){rejects.merge(rejection,1,Integer::sum);probeExamples.putIfAbsent(rejection,p.immutable());reportHintProbe(w,p,hintSoils,hintObserved,hintProbes,now,rejection);continue;}
     if(!ledger.free(claim(w,p))||w.cooldown.containsKey("TILL:"+p.toShortString())){rejects.merge("RESERVED_OR_COOLDOWN",1,Integer::sum);probeExamples.putIfAbsent("RESERVED_OR_COOLDOWN",p.immutable());reportHintProbe(w,p,hintSoils,hintObserved,hintProbes,now,"RESERVED_OR_COOLDOWN");continue;}
     int near=0;for(var d:Direction.Plane.HORIZONTAL)if(w.group.farm.owns(p.relative(d)))near++;
     var key=p.toShortString();cells.put(key,p);soils.add(new FoodSecurityAdvisor.Soil(key,true,hydration.test(p),true,true,false,false,false,near,Math.sqrt(p.distSqr(origin))));
     reportHintProbe(w,p,hintSoils,hintObserved,hintProbes,now,"READY");
   }
   if(soils.isEmpty()){
     for(var p:grassSites.stream().sorted(Comparator.comparingDouble(q->q.distSqr(origin))).limit(2).toList())
       offer(out,w,WorkDirector.Kind.SEED_GATHER,"farm-clear:"+p.toShortString(),p,"minecraft:wheat_seeds",1,101,Math.sqrt(p.distSqr(origin))/6,null,null,true);
     if(now-w.lastFarmDiagnostic>=200){
       w.lastFarmDiagnostic=now;report(w,"FARM_BLOCKED","seed=true hoe=true water_evidence="+w.group.water.size()+" soil_candidates=0 grass_candidates="+grassSites.size()+" rejects="+rejects+" soil_cursor="+soilCursorBefore+" shore_cursor="+shoreCursorBefore+" waters="+waters.size()+" local_probes="+localProbeCount+" shore_probes="+(probeCount-localProbeCount)+" probes="+probeCount);
     }
     if(now-w.group.lastFarmProbeSample>=1200){
       w.group.lastFarmProbeSample=now;
       var examples=new ArrayList<String>();
       for(var e:probeExamples.entrySet()){
         if(examples.size()>=6)break;
         BlockPos q=e.getValue();
         examples.add(e.getKey()+"@"+q.getX()+","+q.getY()+","+q.getZ()+(hintProbes.contains(q)?"/hint":localProbes.contains(q)?"/local":"/shore")+"/selected=true");
       }
       report(w,"FARM_PROBE_SAMPLE","origin="+origin.toShortString()+" soil_cursor="+soilCursorBefore+" shore_cursor="+shoreCursorBefore+" waters="+waters.size()+" local_probes="+localProbeCount+" shore_probes="+(probeCount-localProbeCount)+" probes="+probeCount+" rejects="+rejects+" examples="+(examples.isEmpty()?"none":String.join(";",examples)));
     }
   }
   var ranked=FoodSecurityAdvisor.rank(soils,dryPilot);
   if(w.group.baseSite!=null){
     var plots=farmCells(w.group);var base=resourceCell(w.group.baseSite);
     ranked=ranked.stream().sorted(Comparator.<FoodSecurityAdvisor.Soil>comparingInt(soil->soil.observedWater()?0:1).thenComparingDouble(soil->soil.distance()-Math.min(4,soil.nearbyPlots())*2
       -SettlementSpaceAdvisor.farmCluster(resourceCell(cells.get(soil.id())),plots,base)-w.group.districts.farmBias(resourceCell(cells.get(soil.id())))).thenComparing(FoodSecurityAdvisor.Soil::id)).toList();
   }
   if(!soils.isEmpty()){
     var coordinates=new ArrayList<String>();
     for(var soil:ranked.stream().limit(3).toList()){var q=cells.get(soil.id());coordinates.add(q==null?soil.id():q.toShortString());}
     report(w,"FARM_SOIL_AVAILABLE","count="+soils.size()+" coords="+String.join(";",coordinates));
   }
   for(var soil:ranked.stream().limit(4).toList()){
     var p=cells.get(soil.id());int offerBefore=out.size();offer(out,w,WorkDirector.Kind.TILL,soil.id(),p,"minecraft:wooden_hoe",1,90,soil.distance()/6,null,null,true);
     if(out.size()>offerBefore&&hintProbes.contains(p))report(w,"FARM_C2_HINT_OFFERED","group="+w.group.id+" crop_site="+p.toShortString()+" observed_tick="+hintObserved.get(p)+" offer_tick="+now+" offer_kind=TILL");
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
   w.resources.remove(p);w.group.resources.remove(p);w.group.seeds.remove(p);w.group.expeditionHints.invalidate(resourceCell(p));a.present(ActionPresentation.HARVEST,qty>0?new ItemStack(Items.WHEAT_SEEDS):ItemStack.EMPTY,p,12,true);
   report(w,"SEED_YIELD","site="+p.toShortString()+" quantity="+qty+" group_held_before="+w.group.heldSeeds+" shared_before="+w.group.sharedSeeds);
   w.group.planDirty=true;
   return qty>0?"SEED_OBSERVED quantity="+qty:"SEED_SOURCE_EXHAUSTED quantity=0";
 }
 /** Native nonlethal feed primitive. No capture, taming, ownership inference or forced offspring.
  * Nearby human presence, names, leads and protected land conservatively exclude interaction. */
 private static boolean animalSupported(Animal a){
   return a.getClass()==Cow.class||a.getClass()==Sheep.class||a.getClass()==Pig.class||a.getClass()==Chicken.class;
 }
 private boolean animalVisible(Worker w,Animal a){
   return animalSupported(a)&&a.isAlive()&&!a.isRemoved()&&!a.hasCustomName()&&!a.isLeashed()&&!a.isPassenger()
     &&a.level()==w.level&&w.actor.distanceToSqr(a)<=64&&land(w,a.blockPosition())&&w.actor.hasLineOfSight(a)
     &&w.level.players().stream().noneMatch(p->!p.isSpectator()&&p.distanceToSqr(a)<144);
 }
 private List<Animal> observedAnimals(Worker w){
   var result=new ArrayList<Animal>();int inspected=0;
   for(var a:w.level.getEntitiesOfClass(Animal.class,w.actor.getBoundingBox().inflate(8),Animal::isAlive)){
     if(inspected++>=32)return List.of();if(animalVisible(w,a))result.add(a);
   }
   return result;
 }
 private List<HusbandryAdvisor.Pair> animalPairs(List<Animal> animals){
   return HusbandryAdvisor.pairs(animals.stream().map(a->new HusbandryAdvisor.Animal(a.getUUID(),
     BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString(),!a.isBaby()&&a.canFallInLove(),!a.isBaby()&&a.isInLove(),a.getX(),a.getY(),a.getZ())).toList());
 }
 private int feedFloor(Worker w,ItemStack st,net.minecraft.world.SimpleContainer inv){
   // Preserve wheat for current bread demand, seeds for crop establishment, and all normal personal reserves.
   int floor=reserve(w,st,inv);
   if(st.is(Items.WHEAT_SEEDS))floor=Math.max(floor,CultivationSupplyAdvisor.target(w.group.desiredPlots,w.group.farm.planted()));
   if(st.is(Items.WHEAT)&&w.group.foodNeed>0)floor=Math.max(floor,3);
   return floor;
 }
 private boolean feedAllowed(Worker w,Animal target,Animal mate,ItemStack st,net.minecraft.world.SimpleContainer inv,int feeds){
   if(st.isEmpty()||!st.getComponentsPatch().isEmpty()||!target.isFood(st)||!mate.isFood(st)||w.group.foodNeed>0&&nutrition(w,item(st))>0)return false;
   return BreedingPlan.budget(w.actor.hunger,heldNutrition(w,inv),
     count(CraftBackend.plainStock(inv),item(st)),feedFloor(w,st,inv),nutrition(w,item(st)),feeds);
 }
 private void animalOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   if(!w.group.profile.permits(new Goal(Purpose.HUSBANDRY,"local_breeding",1,64,false,1)))return;
   var animals=observedAnimals(w);long now=w.level.getGameTime();
   w.group.livestock.values().removeIf(x->now-x.observedAt()>200);
   for(var a:animals){
     var species=BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString();
     var seen=new AnimalSighting(species,a.isBaby(),now);
     if(!w.group.livestock.containsKey(a.getUUID())&&w.group.livestock.size()>=64)continue;
     var old=w.group.livestock.put(a.getUUID(),seen);
     if(old==null||old.juvenile()!=seen.juvenile())report(w,"ANIMAL_SIGHTING","animal="+a.getUUID()+" species="+species+" juvenile="+seen.juvenile()+" observation_only=true");
   }
   if(animals.size()<2||w.actor.hunger<16)return;
   var inv=w.actor.inventory().stage();if(heldNutrition(w,inv)<8)return;
   var byId=new HashMap<UUID,Animal>();for(var a:animals)byId.put(a.getUUID(),a);
   var pairs=animalPairs(animals);int offered=0;
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   if(w.breedingPlan!=null&&(mission==null||!w.breedingPlan.live(mission.id(),now))){
     report(w,"ANIMAL_PAIR_ABANDONED","first="+w.breedingPlan.first()+" second="+w.breedingPlan.second()+" reason=expired_or_mission_changed");w.breedingPlan=null;
   }
   for(var pair:pairs){
     var target=byId.get(pair.target());var mate=byId.get(pair.mate());
     if(w.breedingPlan!=null&&(!pair.completing()||!w.breedingPlan.second().equals(pair.target())||!w.breedingPlan.first().equals(pair.mate())))continue;
     for(int i=0;i<inv.getContainerSize();i++){
       var st=inv.getItem(i);if(!feedAllowed(w,target,mate,st,inv,pair.completing()?1:2))continue;
       if(w.breedingPlan!=null&&!w.breedingPlan.feed().equals(item(st)))continue;
       var key=w.level.dimension().location()+":animal:"+target.getUUID();
       if(ledger.free(key)){
         out.add(new Candidate(new WorkDirector.Offer(WorkDirector.Kind.FEED_ANIMAL,target.getUUID()+":"+pair.mate(),w.breedingPlan!=null?135:pair.completing()?112:76,Math.sqrt(w.actor.distanceToSqr(target))/3,true,true),null,item(st),1,target,null,key));
         w.group.livestockSeen=now;w.group.planDirty=true;offered++;
       }
       break;
     }
     if(offered>=4)break;
   }
 }
 private boolean animalTaskLive(Worker w,Animal target){
   var mission=w.group.commitments.current(w.actor.getUUID()).orElse(null);
   return live(w)&&mission!=null&&mission.goal().purpose()==Purpose.HUSBANDRY&&mission.id().equals(w.taskMission)
     &&w.group.profile.permits(mission.goal())
     &&(w.breedingPlan==null||w.breedingPlan.live(mission.id(),w.level.getGameTime()))
     &&animalVisible(w,target)&&target.canFallInLove()&&!target.isInLove()&&!target.isBaby();
 }
 private String feedAnimal(Worker w,Candidate c){
   var a=w.actor;long now=w.level.getGameTime();w.pairConfirmed=false;
   if(!(c.enemy() instanceof Animal target)||!animalTaskLive(w,target)||a.distanceToSqr(target)>9)return "ANIMAL_FEED_STALE";
   var animals=observedAnimals(w);
   var pair=animalPairs(animals).stream().filter(p->p.target().equals(target.getUUID())&&(p.target()+":"+p.mate()).equals(c.offer().target())).findFirst().orElse(null);
   if(pair==null)return "ANIMAL_PAIR_CHANGED";
   var mate=animals.stream().filter(x->x.getUUID().equals(pair.mate())).findFirst().orElse(null);
   if(mate==null)return "ANIMAL_PAIR_CHANGED";
   var plan=w.breedingPlan;
   if(plan!=null&&(!pair.completing()||!plan.matches(w.taskMission,now,target.getUUID(),mate.getUUID(),c.item())))return "ANIMAL_PAIR_CHANGED";
   var before=a.inventory().stage();var next=a.inventory().stage();ItemStack shown=ItemStack.EMPTY;
   for(int i=0;i<next.getContainerSize();i++){
     var st=next.getItem(i);
     if(!item(st).equals(c.item())||!feedAllowed(w,target,mate,st,before,pair.completing()?1:2))continue;
     shown=st.copyWithCount(1);st.shrink(1);break;
   }
   if(shown.isEmpty()||!StorageExecution.same(before,a.inventory().stage()))return "ANIMAL_FEED_INPUT_STALE";
   a.inventory().commit(next);
   if(!StorageExecution.same(next,a.inventory().stage()))return "ANIMAL_FEED_UNCONFIRMED";
   target.setInLove(null); // native breeding AI remains responsible for offspring
   if(!target.isInLove())return "ANIMAL_FEED_UNCONFIRMED";
   w.group.planDirty=true;
   report(w,"ANIMAL_FEED","animal="+target.getUUID()+" species="+BuiltInRegistries.ENTITY_TYPE.getKey(target.getType())+" item="+c.item()+" offspring_unverified=true");
   if(pair.completing()&&mate.isInLove()&&animalVisible(w,mate)&&target.distanceToSqr(mate)<=16){
     w.pairConfirmed=true;w.breedingPlan=null;
     report(w,"ANIMAL_PAIR_READY","first="+mate.getUUID()+" second="+target.getUUID()+" same_mission_first_feed="+(plan!=null)+" offspring_unverified=true");
   }else if(!pair.completing()){
     w.breedingPlan=new BreedingPlan(w.taskMission,target.getUUID(),mate.getUUID(),c.item(),now+200);
     report(w,"ANIMAL_PAIR_STARTED","first="+target.getUUID()+" second="+mate.getUUID()+" expires="+(now+200));
   }
   return "ANIMAL_FEED_OBSERVED";
 }
 private boolean renewalSite(Worker w,BlockPos p,String key,boolean near){
   if(!w.group.forest.pending(resourceCell(p),key,w.level.getGameTime())||baseAccess(w,p)||inBase(w,p)||farmNear(w,p,1)
     ||!land(w,p)||!land(w,p.below())||!placeable(w,p,near))return false;
   for(int dy=1;dy<=5;dy++){
     var q=p.above(dy);if(!known(w,q)||w.level.getBlockState(q).is(BlockTags.LOGS))return false;
   }
   var id=net.minecraft.resources.ResourceLocation.tryParse(key);
   if(id==null||!BuiltInRegistries.ITEM.containsKey(id))return false;
   var item=BuiltInRegistries.ITEM.get(id);
   return item instanceof net.minecraft.world.item.BlockItem b&&b.getBlock() instanceof SaplingBlock
     &&b.getBlock().defaultBlockState().canSurvive(w.level,p)
     &&Math.max(w.level.getBrightness(LightLayer.SKY,p),w.level.getBrightness(LightLayer.BLOCK,p))>=9;
 }
 private void forestOffers(Worker w,List<Candidate> out,Map<String,Integer> stock){
   long now=w.level.getGameTime();
   var plantings=w.group.forest.plantedSites(now);
   for(int i=0;i<Math.min(4,plantings.size());i++){
     var planted=plantings.get(Math.floorMod(w.forestObserveCursor++,plantings.size()));
     var p=pos(planted.cell());if(p.distSqr(w.actor.blockPosition())>100||!known(w,p)||!sight(w,p,w.level.getBlockState(p).isAir()))continue;
     var current=w.level.getBlockState(p);
     if(current.is(BlockTags.LOGS)&&naturalLog(w,p)&&w.group.forest.observeRegrowth(planted.cell(),id(current),now))
       report(w,"FOREST_REGROWTH_OBSERVED","site="+p.toShortString()+" log="+id(current));
     else if(current.isAir()&&w.group.forest.observeLoss(planted.cell(),now))report(w,"FOREST_PLANT_LOST","site="+p.toShortString());
   }
   var stumps=w.group.forest.opportunities(now);
   for(int i=0;i<Math.min(8,stumps.size());i++){
     var stump=stumps.get(Math.floorMod(w.forestRenewalCursor++,stumps.size()));
     var c=stump.cell();var p=new BlockPos(c.x(),c.y(),c.z());
     if(p.distSqr(w.actor.blockPosition())>100||count(stock,stump.sapling())<1)continue;
     if(renewalSite(w,p,stump.sapling(),false))offer(out,w,WorkDirector.Kind.REPLANT,p.toShortString(),p,stump.sapling(),1,78,Math.sqrt(p.distSqr(w.actor.blockPosition()))/6,null,null,true);
   }
 }
 private String replant(Worker w,Candidate c){
   var p=c.pos();var a=w.actor;var l=w.level;
   var mission=w.group.commitments.current(a.getUUID()).orElse(null);
   if(!live(w)||mission==null||mission.goal().purpose()!=Purpose.REFOREST||!mission.id().equals(w.taskMission)||!renewalSite(w,p,c.item(),true))return "REPLANT_STALE";
   var initial=a.inventory().stage();var staged=a.inventory().stage();ItemStack shown=ItemStack.EMPTY;
   for(int i=0;i<staged.getContainerSize();i++){var st=staged.getItem(i);if(!st.isEmpty()&&st.getComponentsPatch().isEmpty()&&item(st).equals(c.item())){shown=st.copyWithCount(1);st.shrink(1);break;}}
   if(shown.isEmpty()||!StorageExecution.same(initial,a.inventory().stage()))return "REPLANT_INPUT_STALE";
   var state=((net.minecraft.world.item.BlockItem)shown.getItem()).getBlock().defaultBlockState();
   a.inventory().commit(staged);
   if(!StorageExecution.same(staged,a.inventory().stage())||!l.setBlock(p,state,Block.UPDATE_ALL)||!l.getBlockState(p).is(state.getBlock()))return "REPLANT_EFFECT_UNCONFIRMED";
   w.group.forest.planted(resourceCell(p),c.item(),l.getGameTime());w.group.observedMap.stand(resourceCell(p),l.getGameTime(),false);w.group.planDirty=true;
   a.present(ActionPresentation.PLACE,shown,p,12,true);report(w,"FOREST_REPLANTED","site="+p.toShortString()+" item="+c.item());return "SAPLING_PLANTED";
 }
 private String till(Worker w,BlockPos p){
   var a=w.actor;var l=w.level;if(!live(w)||w.group.farm.snapshot().size()>=w.group.desiredPlots||!soilSuitable(w,p)||count(CraftBackend.plainStock(a.inventory().stage()),"minecraft:wheat_seeds")==0)return "SOIL_STALE";
   if(w.group.layout!=null&&inBase(w,p)){
     updateLayout(w,true);var g=w.group;var plots=new HashSet<>(farmCells(g));plots.add(resourceCell(p));
     var intended=intendedFacilityCells(g);
     var before=SettlementSpaceAdvisor.layout(g.layout.center(),g.layoutStands,intended,farmCells(g));
     var next=SettlementSpaceAdvisor.layout(g.layout.center(),g.layoutStands,intended,plots);
     if(before.access().contains(resourceCell(p))||!next.service().keySet().containsAll(before.service().keySet()))return "FARM_SERVICE_BLOCKED";
   }
   int slot=hoeSlot(w);if(slot<0)return "HOE_MISSING";var tool=a.inventory().toolAt(slot);var expected=tool.copy();int damage=tool.getDamageValue()+1;
   if(damage>=tool.getMaxDamage())expected.shrink(1);else expected.setDamageValue(damage);
   var soil=p.below();var state=Blocks.FARMLAND.defaultBlockState();if(!state.canSurvive(l,soil)||!a.inventory().sameTool(slot,tool))return "SOIL_STALE";
   a.inventory().wearTool(slot,tool);
   if(!ItemStack.matches(expected,a.inventory().toolAt(slot))||!l.setBlock(soil,state,Block.UPDATE_ALL)||!l.getBlockState(soil).is(Blocks.FARMLAND))return "TILL_UNCONFIRMED";
   if(!w.group.farm.prepare(p.immutable(),l.getGameTime(),true))return "PLOT_REGISTRATION_UNCONFIRMED";
   remember(w,WorldMemory.Kind.FARM,p,"TILLED");
   if(w.group.districts.base(ProductionDistricts.Kind.FARM).isEmpty()&&w.group.districts.establish(ProductionDistricts.Kind.FARM,resourceCell(p),l.getGameTime()))
     report(w,"L2_DISTRICT","kind=FARM anchor="+p.toShortString()+" source=registered_plot");
   updateLayout(w,true);
   w.group.planDirty=true;a.present(ActionPresentation.PLACE,tool,p.below(),12,true);report(w,"PLOT_TILLED","site="+p.toShortString());return "SOIL_TILLED";
 }
 private String plant(Worker w,BlockPos p){
   var a=w.actor;var l=w.level;
   if(!live(w)||!land(w,p)||!land(w,p.below())||!reach(w,p,true)||!l.getBlockState(p.below()).is(Blocks.FARMLAND)||!l.getBlockState(p).isAir()||Math.max(l.getBrightness(LightLayer.SKY,p),l.getBrightness(LightLayer.BLOCK,p))<9||w.group.farm.get(p).filter(x->x.stage()==FarmLedger.Stage.TILLED).isEmpty())return "PLOT_STALE";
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
  private static void provisionalStock(Worker w,TaskAdmission admission,WarehouseLedger.Claim claim){
    admission.onRollback(()->{
      w.group.stock.release(claim);
      if(Objects.equals(w.stockClaim,claim))w.stockClaim=null;
    });
    w.stockClaim=claim;
  }
  private boolean startAid(Worker w,Candidate c,SettlementCommitments.Mission m,long now,TaskAdmission admission){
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
    admission.onRollback(()->req.release(claim));
    if(source!=null){
      var reserved=w.group.stock.reserve(source.store(),c.item(),w.actor.getUUID(),m.id(),c.quantity(),now,now+1200,STOCK_AGE).orElse(null);
      if(reserved==null)return false;
      provisionalStock(w,admission,reserved);
    }
    var aid=new PlayerAid(req,claim,m.id(),source,baseline,source==null);
    admission.onRollback(()->{if(w.aid==aid)w.aid=null;});
    w.aid=aid;w.group.planDirty=true;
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
    if(moving(w))return;
    if(w.phase.equals("AID_APPROACH")&&!movementResult(w).equals("ARRIVED")){finish(w,false,"AID_ROUTE_FAILED");return;}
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
    for(var p:w.group.relayAdvice){
      var from=byStore(w,p.source());var to=byStore(w,p.destination());
      if(from==null||to==null||!w.group.relayLocks.available(w.actor.getUUID(),from.store(),to.store(),now)||!warehouseLive(w,from)||!warehouseLive(w,to)||playerUsing(w,from)||playerUsing(w,to)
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
  private boolean startRelay(Worker w,Candidate c,SettlementCommitments.Mission m,long now,TaskAdmission admission){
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
    admission.onRollback(()->w.group.relayLocks.release(lease));
    var stock=w.group.stock.reserve(from.store(),c.item(),w.actor.getUUID(),m.id(),c.quantity(),now,now+1200,STOCK_AGE).orElse(null);
    if(stock==null)return false;
    provisionalStock(w,admission,stock);
    int baseline=count(CraftBackend.plainStock(w.actor.inventory().stage()),c.item());
    var relay=new Relay(from,to,new HaulTicket(w.actor.getUUID(),from.store(),to.store(),c.item(),c.quantity(),now+1200),lease,m.id(),baseline);
    admission.onRollback(()->{if(w.relay==relay)w.relay=null;});
    w.relay=relay;
    report(w,"RELAY_RESERVED","haul="+w.relay.ticket().id()+" source="+from.store()+" destination="+to.store()+" item="+c.item()+" qty="+c.quantity());
    w.group.planDirty=true;return true;
  }
  private boolean relayLive(Worker w){
    var r=w.relay;long now=w.level.getGameTime();
    return r!=null&&processLive(w)&&w.group.relayLocks.valid(r.lease(),now)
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
    if(moving(w))return;
    if(w.phase.equals("RELAY_APPROACH")&&!movementResult(w).equals("ARRIVED")){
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
    wh.observed().clear();wh.observed().putAll(actual);w.group.stock.observe(wh.store(),actual,now,w.actor.getUUID(),w.interactionGeneration);
    return actual;
  }
  private String transfer(Worker w,Candidate c){
   boolean take=c.offer().target().startsWith("take:");String type=c.offer().target().split(":",take?3:2)[take?1:0];var dest=w.warehouses.get(type);
   if(dest==null||w.group.relayLocks.locked(dest.store(),w.level.getGameTime())||playerUsing(w,dest)||!dest.pos().equals(c.pos())||!warehouseLive(w,dest)||StorageExecution.visible(w.actor,w.level,c.pos()).orElse(null)!=dest.identity())return "WAREHOUSE_STALE";
   var before=w.actor.inventory().stage();var local=w.actor.inventory().stage();var chestBefore=StorageExecution.snapshot(dest.identity());var chest=StorageExecution.snapshot(dest.identity());
   var localStock=CraftBackend.plainStock(local);
   int total=localStock.getOrDefault(c.item(),0);int sourceBefore=CraftBackend.plainStock(chestBefore).getOrDefault(c.item(),0);long now=w.level.getGameTime();
   var stableDeposit=take?Optional.<WarehouseLedger.Dependency>empty():stableDonorNeed(w,c.item(),dest.category(),dest.store());
   var stableWithdrawal=w.group.stock.dependencyFor(w.stockClaim);
   if(take){
     if(stableWithdrawal.isPresent()&&(dependencyMission(w)==null||!processLive(w)))return "DEPENDENCY_AUTHORITY_CHANGED";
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
   var receipt=take?w.receiptOffers.get(c.offer().identity()):null;
   int receiptLimit=receipt==null?Integer.MAX_VALUE:processLive(w)&&receipt.original().store().equals(dest.store())&&receipt.original().category().equals(dest.category())&&receipt.original().item().equals(c.item())?
     materialReceiptLimit(w,receipt,localStock,w.stockClaim.quantity(),now):0;
   if(receiptLimit<=0)return "MATERIAL_RECEIPT_CHANGED";
   var src=take?chest:local;var dst=take?local:chest;
   for(int i=0;i<src.getContainerSize();i++){
     var s=src.getItem(i);if(s.isEmpty()||!item(s).equals(c.item())||!s.getComponentsPatch().isEmpty())continue;
     if(!take&&!Objects.equals(category(w,s),dest.category()))return "WAREHOUSE_CATEGORY_CHANGED";
     int demand=reserve(w,s,local,localStock);int n=Math.min(s.getCount(),take?Math.min(w.stockClaim.quantity(),Math.min(c.quantity(),SettlementPolicy.withdrawalNeed(total,demand,w.withdrawTarget))):excess(total,demand,c.quantity()));n=Math.min(n,receiptLimit);if(n==0)return "NO_SURPLUS";
     var shown=s.copyWithCount(1);var remainder=dst.addItem(s.copyWithCount(n));int moved=n-remainder.getCount();if(moved<=0){observeWarehouse(w,dest,chestBefore,now);return "WAREHOUSE_FULL";}
     s.shrink(moved);
     if(!warehouseLive(w,dest)||!StorageExecution.same(before,w.actor.inventory().stage())||!StorageExecution.same(chestBefore,StorageExecution.snapshot(dest.identity())))return "STALE_TRANSFER";
     if(stableWithdrawal.isPresent()&&(!processLive(w)||dependencyMission(w)==null||!w.group.stock.admission(w.stockClaim,sourceBefore,now)))return "DEPENDENCY_AUTHORITY_CHANGED";
     if(receipt!=null&&(!processLive(w)||materialReceiptLimit(w,receipt,CraftBackend.plainStock(w.actor.inventory().stage()),w.stockClaim.quantity(),now)<moved))return "MATERIAL_RECEIPT_CHANGED";
     if(stableDeposit.isPresent()&&(!processLive(w)||stableDonorNeed(w,c.item(),dest.category(),dest.store()).filter(d->d.id().equals(stableDeposit.get().id())).isEmpty()))return "DEPENDENCY_DONOR_CHANGED";
     if(take){
       StorageExecution.write(dest.identity(),chest);if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity())))return "TRANSFER_UNCONFIRMED";w.actor.inventory().commit(local);
     }else{
       w.actor.inventory().commit(local);if(!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";StorageExecution.write(dest.identity(),chest);
     }
     if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity()))||!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";
     var confirmedStock=CraftBackend.plainStock(chest);var actualLocal=CraftBackend.plainStock(w.actor.inventory().stage());
     if(take&&!w.group.stock.confirm(w.stockClaim,sourceBefore,confirmedStock.getOrDefault(c.item(),0),actualLocal.getOrDefault(c.item(),0)-total,now))return "RESERVATION_EFFECT_UNCONFIRMED";
     if(take&&!stableWithdrawal.isPresent()){
       var parent=w.group.commitments.current(w.actor.getUUID()).orElse(null);
       if(parent!=null&&parent.id().equals(w.taskMission)&&processLive(w)){
         int received=w.group.materialDemands.received(parent.id(),w.actor.getUUID(),w.task.id(),dest.store(),c.item(),
           sourceBefore-confirmedStock.getOrDefault(c.item(),0),actualLocal.getOrDefault(c.item(),0)-total,now,k->materialDemandLive(w.group,k));
         if(received>0)report(w,"MATERIAL_RECEIPT_OBSERVED","parent="+parent.id()+" item="+c.item()+" qty="+received+" store="+dest.store()+" reservation=false");
       }
     }
     if(take&&stableWithdrawal.isPresent())report(w,"ORG_DEPENDENCY_RECEIVED","dependency="+stableWithdrawal.get()+" org_task="+w.facilityIntent.task()+" mission_ref="+dependencyMission(w)+" item="+c.item()+" quantity="+moved+" store="+dest.store()+" debit="+(sourceBefore-confirmedStock.getOrDefault(c.item(),0))+" credit="+(actualLocal.getOrDefault(c.item(),0)-total));
     if(!take){
       observeWarehouse(w,dest,chest,now);
       var stable=stableDeposit.filter(d->stableDonorNeed(w,c.item(),dest.category(),dest.store()).filter(need->need.id().equals(d.id())).isPresent()).orElse(null);
       int held=stable==null?0:w.group.stock.deposit(stable.id(),w.actor.getUUID(),w.task.id(),total-actualLocal.getOrDefault(c.item(),0),confirmedStock.getOrDefault(c.item(),0)-sourceBefore,now,STOCK_AGE,d->stableDependencyLive(w,d));
       if(held>0)report(w,"ORG_DEPENDENCY_DEPOSIT","dependency="+stable.id()+" org_task="+stable.task()+" item="+c.item()+" quantity="+held+" store="+dest.store()+" debit="+(total-actualLocal.getOrDefault(c.item(),0))+" credit="+(confirmedStock.getOrDefault(c.item(),0)-sourceBefore));
       var depositDemand=held>0?null:materialDemand(w,c.item(),dest.category(),dest.store()).orElse(null);
       if(depositDemand!=null){
         int credited=w.group.materialDemands.deposited(depositDemand.mission(),w.actor.getUUID(),dest.store(),c.item(),dest.category(),
           total-actualLocal.getOrDefault(c.item(),0),confirmedStock.getOrDefault(c.item(),0)-sourceBefore,now,k->materialDemandLive(w.group,k));
         if(credited>0)report(w,"MATERIAL_DEPOSIT_OBSERVED","parent="+depositDemand.mission()+" requester="+depositDemand.requester()+" item="+c.item()+" quantity="+credited+" store="+dest.store()+" receipt_only=true");
       }
     }
     observeWarehouse(w,dest,chest,now);w.group.knowledge.invalidateTransfer(w.actor.getUUID(),w.interactionGeneration);w.transferred=moved;w.group.planDirty=true;report(w,"STOCK_DELTA","role="+dest.category()+" store="+dest.store()+" item="+c.item()+" delta="+(take?-moved:moved));w.actor.present(ActionPresentation.TRANSFER,shown,c.pos(),14,true);return "TRANSFER_OBSERVED";
   }observeWarehouse(w,dest,chest,now);return "NO_STOCK";
 }
 boolean heatReserved(ServerLevel l,BlockPos p){return workers.values().stream().anyMatch(w->w.level==l&&w.group.heat!=null&&w.group.heat.pos().equals(p));}
 boolean infrastructureAt(ServerLevel l,BlockPos p){
   for(var w:workers.values())if(w.level==l&&(p.equals(w.station)||p.equals(w.furnace)||w.warehouses.values().stream().anyMatch(c->p.equals(c.pos()))||w.group.farm.owns(p)||w.group.farm.owns(p.above())))return true;return false;
 }
}
