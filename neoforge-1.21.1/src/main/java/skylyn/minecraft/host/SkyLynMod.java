package skylyn.minecraft.host;
import java.util.UUID;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.*;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
@Mod("skylyn_minecraft")
public final class SkyLynMod {
 static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("SkyLynMinecraft");
 public static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"skylyn_minecraft");
 public static final java.util.function.Supplier<EntityType<Actor>> ACTOR=TYPES.register("actor",()->EntityType.Builder.of(Actor::new,MobCategory.MISC).sized(0.6f,1.8f).build("skylyn_minecraft:actor"));
 private static SkyLynMod instance;
 static SettlementSession testFixtureSettlement(){return instance==null?null:instance.settlement;}
 private MoveSession session;
 private PlayerMoveAuthority moveAuthority;
 private MaintenanceSession maintenance;
 private SettlementSession settlement;
 private FarmSimulation farmSimulation;
 private PickupSession pickup;
 private MiningSession mining;
 private ProductionSession production;
 private GatherSession gather;
 private SmeltSession smelt;
 private ToolGoalSession toolGoal;
 private CombatSession combat;
 private GuardSession guard;
 private TeamSession team;
 private StrategySession strategy;
 private java.util.concurrent.ThreadPoolExecutor cognition;
 public SkyLynMod(IEventBus bus){
   instance=this;TYPES.register(bus);bus.addListener(this::attributes);bus.addListener(FarmSimulation::register);
   NeoForge.EVENT_BUS.addListener(this::started);
   NeoForge.EVENT_BUS.addListener(this::stopping);
   NeoForge.EVENT_BUS.addListener(this::tick);
   NeoForge.EVENT_BUS.addListener(this::commands);
   NeoForge.EVENT_BUS.addListener(this::playerLoggedOut);
   NeoForge.EVENT_BUS.addListener(this::humanBreak);
   NeoForge.EVENT_BUS.addListener(this::humanPlace);
   NeoForge.EVENT_BUS.addListener(this::humanInteract);
   NeoForge.EVENT_BUS.addListener(this::actorDeath);
   NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,this::actorConfirmedDeath);
   NeoForge.EVENT_BUS.addListener(this::actorLeave);
   NeoForge.EVENT_BUS.addListener(this::scopedArrowImpact);
   NeoForge.EVENT_BUS.addListener(this::scopedArrowDamage);
   NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,this::soundAtPosition);
   NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,this::soundAtEntity);
 }
 private void soundAtPosition(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition e){
   observeSound(e,e.getPosition(),null);
 }
 private void soundAtEntity(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity e){
   observeSound(e,e.getEntity().position(),e.getEntity().getUUID());
 }
 private void observeSound(net.neoforged.neoforge.event.PlayLevelSoundEvent e,net.minecraft.world.phys.Vec3 position,java.util.UUID self){
   if(settlement==null||e.isCanceled()||e.getSound()==null||!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level))return;
   // Sound category and public sound key, never the source entity's hidden state.
   String name=e.getSound().unwrapKey().map(k->k.location().getPath()).orElse("");
   var kind=switch(e.getSource()){
     case HOSTILE -> skylyn.minecraft.core.DirectionalPerception.SoundKind.HOSTILE;
     case NEUTRAL -> skylyn.minecraft.core.DirectionalPerception.SoundKind.NEUTRAL;
     case BLOCKS,PLAYERS -> name.contains("water")?skylyn.minecraft.core.DirectionalPerception.SoundKind.WATER:
       name.endsWith(".step")?skylyn.minecraft.core.DirectionalPerception.SoundKind.FOOTSTEP:
       name.contains("attack")||name.contains("hurt")?skylyn.minecraft.core.DirectionalPerception.SoundKind.COMBAT:
       skylyn.minecraft.core.DirectionalPerception.SoundKind.BLOCK;
     default -> skylyn.minecraft.core.DirectionalPerception.SoundKind.OTHER;
   };
   if(kind!=skylyn.minecraft.core.DirectionalPerception.SoundKind.OTHER)settlement.hear(level,position,kind,e.getNewVolume(),self);
 }
 private void actorDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e){
   if(settlement!=null&&e.getEntity() instanceof Actor a&&a.level() instanceof net.minecraft.server.level.ServerLevel
      &&settlement.respawn(a,e.getSource().getMsgId()))e.setCanceled(true);
 }
 // A canceled settlement rescue is not a confirmed death.
 private void actorConfirmedDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e){
   if(!e.isCanceled()&&e.getEntity() instanceof Actor a&&a.level() instanceof net.minecraft.server.level.ServerLevel level){
     // Dimension join can precede the old object's departure. Bind only a loaded
     // actual instance if the grant was detached; never bind a stale removed object.
     if(!a.isRemoved()&&level.getEntity(a.getUUID())==a)observeMoveActor(a);
     destroyMoveActor(a);
   }
 }
 private void actorLeave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e){
   if(!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel)||!(e.getEntity() instanceof Actor a))return;
   var reason=a.getRemovalReason();
   if(reason==Entity.RemovalReason.KILLED||reason==Entity.RemovalReason.DISCARDED){destroyMoveActor(a);return;}
   if(moveAuthority!=null&&(reason==Entity.RemovalReason.UNLOADED_TO_CHUNK||reason==Entity.RemovalReason.UNLOADED_WITH_PLAYER||reason==Entity.RemovalReason.CHANGED_DIMENSION))
     moveAuthority.detach(a.getUUID(),a.moveIncarnation);
   if(session!=null)session.playerActorUnavailable(a);
 }
 private void observeMoveActor(Actor a){
   if(moveAuthority!=null)moveAuthority.attach(a.getUUID(),a.moveIncarnation);
 }
 private void destroyMoveActor(Actor a){
   if(moveAuthority!=null){
     var removed=moveAuthority.destroy(a.getUUID(),a.moveIncarnation);
     if(removed!=null)LOG.info("SKYLYN_MOVE_GRANT_REVOKED actor="+removed.actor()+" player="+removed.player()+" generation="+removed.generation()+" reason=ACTOR_DESTROYED");
   }
   if(session!=null)session.playerActorUnavailable(a);
 }
 private void playerLoggedOut(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){
   if(!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p))return;
   if(moveAuthority!=null){
     for(var removed:moveAuthority.revokePlayer(p.getUUID()))if(session!=null)session.revokeGrant(removed,"PLAYER_DISCONNECTED");
   }
   LOG.info("SKYLYN_MOVE_GRANT_REVOKED player="+p.getUUID()+" reason=PLAYER_DISCONNECTED");
 }
 private void humanBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e){
   if(e.getLevel() instanceof net.minecraft.server.level.ServerLevel l)HumanProtection.touch(l,e.getPos());
 }
 private void humanPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e){
   if(e.getEntity() instanceof net.minecraft.world.entity.player.Player && e.getLevel() instanceof net.minecraft.server.level.ServerLevel l){
     if(e instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi){
       for(var snapshot:multi.getReplacedBlockSnapshots())HumanProtection.touch(l,snapshot.getPos());
     }else HumanProtection.touch(l,e.getPos());
   }
 }
 private void humanInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){
   if(settlement!=null&&e.getLevel() instanceof net.minecraft.server.level.ServerLevel l&&settlement.infrastructureAt(l,e.getPos())){
     // Opening own shared chest is not claiming the land. Actual break/place events remain protected.
     if(e.getItemStack().isEmpty()&&settlement.sharedAccess(l,e.getPos(),e.getEntity().getUUID()))return;
     HumanProtection.touch(l,e.getPos());
   }
 }
 private void scopedArrowImpact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent e){
   if(combat!=null)combat.impact(e);
   else if(e.getProjectile().level() instanceof net.minecraft.server.level.ServerLevel&&e.getProjectile().getTags().contains(CombatSession.RANGED_TAG)){
     e.setCanceled(true);e.getProjectile().discard();
   }
 }
 private void scopedArrowDamage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e){if(combat!=null)combat.rangedDamage(e);}
 private void started(ServerStartedEvent e){farmSimulation=new FarmSimulation();LOG.info("SKYLYN_FARM_TICK_POLICY enabled={} max_chunks={}",FarmSimulation.enabled(),skylyn.minecraft.core.FarmTickBudget.MAX_CHUNKS);perfSamples=0;perfSum=perfMax=perfMove=perfProduction=perfSettlement=perfWindowStart=0;HumanProtection.open(e.getServer());MiningAuthority.clear();cognition=new java.util.concurrent.ThreadPoolExecutor(2,2,0,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<>(64),new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());moveAuthority=new PlayerMoveAuthority();session=new MoveSession(cognition,moveAuthority,this::playerMoveIdle);maintenance=new MaintenanceSession(this::legacyBusy,this::legacyOtherBusy,session,cognition);pickup=new PickupSession(cognition,session);mining=new MiningSession(cognition);production=new ProductionSession(cognition);production.warm(e.getServer().overworld());gather=new GatherSession(session,mining,pickup,production);smelt=new SmeltSession();toolGoal=new ToolGoalSession(cognition,gather,production,session,smelt);combat=new CombatSession(session);guard=new GuardSession(session,this::busy);team=new TeamSession(session,this::busy);strategy=new StrategySession(team);settlement=new SettlementSession(session,mining,pickup,production,combat,smelt,e.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("skylyn-world-memory.bin"));}
 private void stopping(ServerStoppingEvent e){if(farmSimulation!=null){farmSimulation.close();farmSimulation=null;}TestFixtureCommands.closeTickFixture();if(settlement!=null){settlement.close();settlement=null;}if(maintenance!=null){maintenance.close();maintenance=null;}HumanProtection.close();MiningAuthority.clear();if(session!=null){strategy.close();strategy=null;team.close();team=null;guard.close();guard=null;combat.close();combat=null;toolGoal.close();toolGoal=null;smelt.close();smelt=null;gather.close();gather=null;pickup.close();pickup=null;session.close();session=null;if(moveAuthority!=null){moveAuthority.clear();moveAuthority=null;}mining.close();mining=null;production.close();production=null;cognition.shutdownNow();cognition=null;}}
 private long perfSum,perfMax,perfMove,perfProduction,perfSettlement,perfWindowStart;private int perfSamples;
 private void tick(ServerTickEvent.Post e){
   if(session==null)return;
   long start=System.nanoTime();if(perfSamples==0)perfWindowStart=start;settlement.beforeTick();maintenance.beforeMovement();
   long stamp=System.nanoTime();session.tick(e.getServer());perfMove+=System.nanoTime()-stamp;
   pickup.tick();mining.tick();stamp=System.nanoTime();production.tick();perfProduction+=System.nanoTime()-stamp;
   gather.tick();smelt.tick();toolGoal.tick();combat.tick();team.tick();strategy.tick();guard.tick();
   stamp=System.nanoTime();settlement.tick();perfSettlement+=System.nanoTime()-stamp;
   if(e.getServer().getTickCount()%20==0){cognition.purge();maintenance.tick();
     if(farmSimulation!=null)farmSimulation.reconcile(FarmSimulation.enabled()?settlement.farmSimulationSites():java.util.List.of());
   }
   if(e.getServer().getTickCount()%1200==0)settlement.checkpointMemory();
   long elapsed=System.nanoTime()-start;perfSum+=elapsed;perfMax=Math.max(perfMax,elapsed);perfSamples++;
   if(perfSamples>=100){
     boolean research=Boolean.getBoolean("skylyn.research.snapshot");long snapshotStart=System.nanoTime();
     if(research){
       try{settlement.researchSnapshot(e.getServer().getTickCount());}
       catch(RuntimeException ex){LOG.warn("SKYLYN_STATE_ERROR tick="+e.getServer().getTickCount(),ex);}
     }
     settlement.reportResearchCosts(e.getServer().getTickCount(),perfSamples,research?System.nanoTime()-snapshotStart:0,research);
     if(settlement.size()>0)LOG.info("SKYLYN_PERF tick={} actors={} mod_avg_ms={} mod_max_ms={} move_avg_ms={} production_avg_ms={} settlement_avg_ms={} queue={} catalog={} interval_ms={}",
       e.getServer().getTickCount(),settlement.size(),millis(perfSum/perfSamples),millis(perfMax),millis(perfMove/perfSamples),millis(perfProduction/perfSamples),millis(perfSettlement/perfSamples),cognition.getQueue().size(),production.catalogStatus(),millis((start-perfWindowStart)/(perfSamples-1)));
     if(settlement.size()>0)LOG.info("SKYLYN_ADVICE_METRICS tick={} {}",e.getServer().getTickCount(),new com.google.gson.Gson().toJson(production.adviceMetrics()));
     perfSamples=0;perfSum=perfMax=perfMove=perfProduction=perfSettlement=0;
   }
 }
 private static double millis(long ns){return Math.round(ns/1000.0)/1000.0;}
 private boolean busy(Actor a){return (settlement!=null&&settlement.owns(a))||(maintenance!=null&&maintenance.reserved(a))||legacyBusy(a);}
 private boolean legacyBusy(Actor a){return session.active(a)||legacyOtherBusy(a);}
 private boolean legacyOtherBusy(Actor a){return pickup.active(a)||mining.active(a)||production.active(a)
   ||gather.active(a)||smelt.active(a)||toolGoal.active(a)||combat.busy(a);}
 private boolean playerMoveIdle(Actor a){return !a.autonomous&&!busy(a)&&(guard==null||!guard.controls(a))&&(team==null||!team.member(a));}
 private void stopTasks(Actor a){
   if(settlement!=null)settlement.revoke(a);
   a.autonomous=false;
   if(maintenance!=null)maintenance.revoke(a);
   guard.revoke(a);team.preempt(a);combat.stop(a);toolGoal.stop(a);gather.stop(a);smelt.stop(a);
   production.stop(a);mining.stop(a);pickup.stop(a);session.stop(a);
 }
 private void commands(RegisterCommandsEvent e){
   if(Boolean.getBoolean("skylyn.testfixture"))TestFixtureCommands.register(e.getDispatcher());
   e.getDispatcher().register(Commands.literal("skylyn").requires(s->s.hasPermission(2))
     .then(Commands.literal("version").executes(c->{
       c.getSource().sendSuccess(()->Component.literal("SkyLyn S01-L / 0.4.0-alpha.28; integrated field candidate; console sprint and evidence gate"),false);
       return 1;
     }))
     .then(Commands.literal("cx0").requires(c->Boolean.getBoolean("skylyn.research.cx0")&&c.hasPermission(2))
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->spawnCx0(c.getSource(),BlockPosArgument.getLoadedBlockPos(c,"target")))))
     .then(Commands.literal("cx5").requires(c->Boolean.getBoolean("skylyn.research.cx5")&&c.hasPermission(2))
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->spawnCx5(c.getSource(),BlockPosArgument.getLoadedBlockPos(c,"target")))))
     .then(Commands.literal("cx4").requires(c->Boolean.getBoolean("skylyn.research.cx4")&&c.hasPermission(2))
       .then(Commands.argument("target",BlockPosArgument.blockPos())
         .then(Commands.argument("store",BlockPosArgument.blockPos()).executes(c->spawnCx4(c.getSource(),BlockPosArgument.getLoadedBlockPos(c,"target"),BlockPosArgument.getLoadedBlockPos(c,"store"))))))
     .then(Commands.literal("mine_grant").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("min",BlockPosArgument.blockPos()).then(Commands.argument("max",BlockPosArgument.blockPos()).executes(c->{
         if(!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
         if(settlement!=null&&settlement.owns(a))return 0;
         if(mining!=null)mining.stop(a);
         return MiningAuthority.grant(a,c.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(c,"min"),BlockPosArgument.getLoadedBlockPos(c,"max"))?1:0;
       })))))
     .then(Commands.literal("mine_revoke").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       if(settlement!=null&&settlement.owns(a))return 0;MiningAuthority.revoke(a.getUUID());if(mining!=null)mining.stop(a);return 1;
     })))
     .then(Commands.literal("observe_block").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         var candidate=EntityArgument.getEntity(c,"actor");
         var rejection=ObservationExecution.earlyRejectionReceipt(candidate,c.getSource().getLevel());
         if(rejection!=null){c.getSource().sendFailure(Component.literal(rejection));return 0;}
         var a=(Actor)candidate;
         var result=ObservationExecution.run(a,c.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(c,"target"),c.getSource().hasPermission(2));
         c.getSource().sendSuccess(()->Component.literal(result),false);
         return ObservationExecution.commandResult(result);
       }))))
     .then(Commands.literal("solve_query").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("output",com.mojang.brigadier.arguments.StringArgumentType.word())
       .then(Commands.argument("quantity",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,64))
       .then(Commands.argument("station",BlockPosArgument.blockPos()).executes(c->{
         if(!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel()||!a.isAlive())return 0;
         var result=RuleQuery.solve(a,c.getSource().getLevel(),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"output"),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"quantity"),BlockPosArgument.getLoadedBlockPos(c,"station"));
         c.getSource().sendSuccess(()->Component.literal(result),false);return 1;
       }))))))
     .then(Commands.literal("rules_query").then(Commands.argument("output",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
       String output=com.mojang.brigadier.arguments.StringArgumentType.getString(c,"output");
       String result=RuleQuery.describe(c.getSource().getServer(),output);
       c.getSource().sendSuccess(()->Component.literal(result),false);return 1;
     })))
     .then(Commands.literal("auto_enable").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       stopTasks(a);a.autonomous=maintenance.grant(a);a.autoStatus=a.autonomous?"NUTRITION_GRANTED":"NUTRITION_DENIED";return a.autonomous?1:0;
     })))
     .then(Commands.literal("field_origin").executes(c->{
       var p=c.getSource().getLevel().getSharedSpawnPos();
       LOG.info("SKYLYN_FIELD_ORIGIN x={} y={} z={}",p.getX(),p.getY(),p.getZ());
       c.getSource().sendSuccess(()->Component.literal("World spawn: "+p.toShortString()),false);
       return 1;
     }))
     .then(Commands.literal("spawn_survival")
       .executes(c->spawnSurvival(c.getSource(),1))
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,skylyn.minecraft.core.SpawnBatchPlanner.MAX))
         .executes(c->spawnSurvival(c.getSource(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count")))
         .then(Commands.argument("profile",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
           var profile=skylyn.minecraft.core.DelegationProfile.parse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"profile"));
           if(profile.isEmpty()){c.getSource().sendFailure(Component.literal("Profile: full, production, food, logistics, exploration, guard, technology"));return 0;}
           return spawnSurvival(c.getSource(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"),profile.get());
         }).then(Commands.argument("radius",com.mojang.brigadier.arguments.IntegerArgumentType.integer(24,96)).executes(c->{
           var profile=skylyn.minecraft.core.DelegationProfile.parse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"profile"));
           if(profile.isEmpty()){c.getSource().sendFailure(Component.literal("Invalid delegation profile"));return 0;}
           return spawnSurvival(c.getSource(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"),profile.get(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"radius"));
         })))))
     .then(Commands.literal("auto_survival").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       stopTasks(a);a.autonomous=settlement.grant(a,new SettlementSession.Group((net.minecraft.server.level.ServerLevel)a.level()));return a.autonomous?1:0;
     })))
     .then(Commands.literal("aid_transfer").then(Commands.argument("donor",EntityArgument.entity())
       .then(Commands.argument("recipient",EntityArgument.entity())
       .then(Commands.argument("item",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
        if(maintenance==null||!(EntityArgument.getEntity(c,"donor") instanceof Actor a)||!(EntityArgument.getEntity(c,"recipient") instanceof Actor b)||a.level()!=c.getSource().getLevel())return 0;
        String result=maintenance.aidTransfer(a,b,com.mojang.brigadier.arguments.StringArgumentType.getString(c,"item"));
        c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(result),false);return result.startsWith("OBSERVED ")?1:0;
       })))))
     .then(Commands.literal("aid_disclosure").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("enabled",com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c->{
        if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
        return maintenance.aidDisclosure(a,com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"enabled"))?1:0;
       }))))
     .then(Commands.literal("aid_query").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(maintenance.aidAdvice(a)),false);return 1;
     })))
     .then(Commands.literal("plot_grant").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("min",BlockPosArgument.blockPos())
       .then(Commands.argument("max",BlockPosArgument.blockPos())
       .then(Commands.argument("expected",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("seed",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
        if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
        return maintenance.plot(a,BlockPosArgument.getLoadedBlockPos(c,"min"),BlockPosArgument.getLoadedBlockPos(c,"max"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"expected"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"seed"))?1:0;
       })))))))
     .then(Commands.literal("plot_revoke").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       maintenance.revokePlot(a);return 1;
     })))
     .then(Commands.literal("storage_grant").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("chest",BlockPosArgument.blockPos())
       .then(Commands.argument("withdraw",com.mojang.brigadier.arguments.BoolArgumentType.bool())
       .then(Commands.argument("deposit",com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c->{
        if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
        return maintenance.storage(a,BlockPosArgument.getLoadedBlockPos(c,"chest"),com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"withdraw"),com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"deposit"))?1:0;
       }))))))
     .then(Commands.literal("storage_revoke").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       maintenance.revokeStorage(a);return 1;
     })))
     .then(Commands.literal("nutrition_renewal").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("source",BlockPosArgument.blockPos())
       .then(Commands.argument("expected",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("seed",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
         if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         return maintenance.cropSource(a,BlockPosArgument.getLoadedBlockPos(c,"source"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"expected"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"seed"))?1:0;
       }))))))
     .then(Commands.literal("nutrition_crop").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("source",BlockPosArgument.blockPos())
       .then(Commands.argument("expected",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
         if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         return maintenance.cropSource(a,BlockPosArgument.getLoadedBlockPos(c,"source"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"expected"))?1:0;
       })))))
     .then(Commands.literal("nutrition_crop_revoke").then(Commands.argument("source",BlockPosArgument.blockPos()).executes(c->{
       if(maintenance==null)return 0;
       maintenance.withdrawCrop(c.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(c,"source"));return 1;
     })))
     .then(Commands.literal("nutrition_station").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("station",BlockPosArgument.blockPos()).executes(c->{
         if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         return maintenance.station(a,BlockPosArgument.getLoadedBlockPos(c,"station"))?1:0;
       }))))
     .then(Commands.literal("nutrition_personal_grid").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       maintenance.personalGrid(a);return 1;
     })))
     .then(Commands.literal("offer_drop").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("drop",EntityArgument.entity()).executes(c->{
         if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel()||!(EntityArgument.getEntity(c,"drop") instanceof net.minecraft.world.entity.item.ItemEntity drop))return 0;
         return maintenance.offer(a,drop)?1:0;
       }))))
     .then(Commands.literal("withdraw_drop").then(Commands.argument("drop",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"drop") instanceof net.minecraft.world.entity.item.ItemEntity drop))return 0;
       maintenance.withdraw(drop.getUUID());return 1;
     })))
     .then(Commands.literal("reconcile_table").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(settlement==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||!(c.getSource().getEntity() instanceof net.minecraft.server.level.ServerPlayer sponsor))return 0;
       String result=settlement.reconcileTable(a,sponsor);c.getSource().sendSuccess(()->Component.literal(result),false);return result.startsWith("OK:")?1:0;
     })))
     .then(Commands.literal("auto_revoke").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       stopTasks(a);a.autoStatus="REVOKED";return 1;
     })))
     .then(Commands.literal("auto_tasks").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(maintenance==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       c.getSource().sendSuccess(()->Component.literal(settlement!=null&&settlement.owns(a)?settlement.status(a):maintenance.taskStatus(a)),false);return 1;
     })))
     .then(Commands.literal("auto_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       c.getSource().sendSuccess(()->Component.literal("auto="+a.autonomous+" hunger="+a.hunger+" health="+a.getHealth()+"/"+a.getMaxHealth()+" action="+a.autoStatus),false);return 1;
     })))
     .then(Commands.literal("goal_move").then(Commands.argument("goal",com.mojang.brigadier.arguments.StringArgumentType.word())
       .then(Commands.argument("team",com.mojang.brigadier.arguments.StringArgumentType.word())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(strategy==null)return 0;
         return strategy.create(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"goal"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"team"),c.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(c,"target"))?1:0;
       })))))
     .then(Commands.literal("goal_status").then(Commands.argument("goal",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
       if(strategy==null)return 0;
       c.getSource().sendSuccess(()->Component.literal(strategy.status(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"goal"))),false);return 1;
     })))
     .then(Commands.literal("goal_resume").then(Commands.argument("goal",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
       return strategy!=null&&strategy.resume(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"goal"),c.getSource().getLevel())?1:0;
     })))
     .then(Commands.literal("goal_cancel").then(Commands.argument("goal",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
       return strategy!=null&&strategy.cancel(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"goal"))?1:0;
     })))
     .then(Commands.literal("team_join").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("team",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{
         if(team==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         if(settlement!=null&&settlement.owns(a))return 0;return team.join(a,com.mojang.brigadier.arguments.StringArgumentType.getString(c,"team"))?1:0;
       }))))
     .then(Commands.literal("team_leave").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(team==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       return team.leave(a)?1:0;
     })))
     .then(Commands.literal("team_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(team==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       c.getSource().sendSuccess(()->Component.literal(team.status(a)),false);return 1;
     })))
     .then(Commands.literal("team_move").then(Commands.argument("team",com.mojang.brigadier.arguments.StringArgumentType.word())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(team==null)return 0;
         return team.assign(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"team"),c.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(c,"target"))?1:0;
       }))))
     .then(Commands.literal("guard_enable").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(guard==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       if(settlement!=null&&settlement.owns(a))return 0;return guard.delegate(a)?1:0;
     })))
     .then(Commands.literal("guard_disable").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(guard==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       guard.revoke(a);return 1;
     })))
     .then(Commands.literal("guard_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(guard==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
       c.getSource().sendSuccess(()->Component.literal(guard.status(a)),false);return 1;
     })))
     .then(Commands.literal("move").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         var entity=EntityArgument.getEntity(c,"actor");
         var target=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(session==null||!(entity instanceof Actor a)||a.level()!=c.getSource().getLevel()
           ||!MoveSession.supported(a.blockPosition(),target)){
           c.getSource().sendFailure(Component.literal("Expected a SkyLyn actor and a loaded target within 32 blocks and 8 vertical blocks"));return 0;
         }
         stopTasks(a);session.assign(a,target);c.getSource().sendSuccess(()->Component.literal("Move task assigned"),false);return 1;
       }))))
     .then(Commands.literal("move_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(session.status(a)),false);return 1;
     })))
     .then(Commands.literal("move_grant").then(Commands.argument("player",EntityArgument.player())
       .then(Commands.argument("actor",EntityArgument.entity()).executes(this::moveGrant))))
     .then(Commands.literal("move_revoke").then(Commands.argument("actor",EntityArgument.entity()).executes(this::moveRevoke)))
     .then(Commands.literal("move_op").then(Commands.argument("operation",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(this::moveOperation)))
     .then(Commands.literal("pickup").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("item",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,64)).executes(c->{
         if(pickup==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         String item=com.mojang.brigadier.arguments.StringArgumentType.getString(c,"item");
         var id=net.minecraft.resources.ResourceLocation.tryParse(item);
         if(id==null||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id))return 0;
         stopTasks(a);pickup.assignApproaching(a,id.toString(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"));return 1;
       })))))
     .then(Commands.literal("pickup_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(pickup==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(pickup.status(a)),false);return 1;
     })))
     .then(Commands.literal("mine").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(mining==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var target=BlockPosArgument.getLoadedBlockPos(c,"target");
         stopTasks(a);
         if(!mining.assign(a,target)){c.getSource().sendFailure(Component.literal("Mining requires a visible supported block and a suitable inventory tool when required"));return 0;}
         return 1;
       }))))
     .then(Commands.literal("mine_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(mining==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(mining.status(a)),false);return 1;
     })))
     .then(Commands.literal("produce").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("station",BlockPosArgument.blockPos())
       .then(Commands.argument("item",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,64)).executes(c->{
         if(production==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var id=net.minecraft.resources.ResourceLocation.tryParse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"item"));
         if(id==null||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id))return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"station");
         stopTasks(a);
         return production.assign(a,pos,id.toString(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"))?1:0;
       }))))))
     .then(Commands.literal("produce_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(production==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(production.status(a)),false);return 1;
     })))
     .then(Commands.literal("gather").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("item",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,64)).executes(c->{
         if(gather==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var key=net.minecraft.resources.ResourceLocation.tryParse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"item"));
         if(key==null||!skylyn.minecraft.core.AcquisitionRules.supported(key.toString()))return 0;
         stopTasks(a);
         return gather.assign(a,null,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"),key.toString())?1:0;
       })))))
     .then(Commands.literal("gather_logs").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,16)).executes(c->{
         if(gather==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         stopTasks(a);
         return gather.assign(a,null,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"))?1:0;
       }))))
     .then(Commands.literal("make_pickaxe").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("station",BlockPosArgument.blockPos()).executes(c->{
         if(gather==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         stopTasks(a);
         return gather.assign(a,BlockPosArgument.getLoadedBlockPos(c,"station"),2)?1:0;
       }))))
     .then(Commands.literal("objective_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(gather==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(gather.status(a)),false);return 1;
     })))
     .then(Commands.literal("craft_planks").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("log",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("output",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel()||!(a.level() instanceof net.minecraft.server.level.ServerLevel l))return 0;
         var key=net.minecraft.resources.ResourceLocation.tryParse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"log"));
         var output=net.minecraft.resources.ResourceLocation.tryParse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"output"));
         if(key==null||output==null)return 0;
         stopTasks(a);
         String result=CraftBackend.craft(a,l,null,new skylyn.minecraft.core.CraftGrid(1,1,java.util.List.of(key.toString())),null,output.toString(),4);
         c.getSource().sendSuccess(()->Component.literal(result),false);return result.equals("COMMITTED")?1:0;
       })))))
     .then(Commands.literal("craft_table").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("planks",com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel()||!(a.level() instanceof net.minecraft.server.level.ServerLevel l))return 0;
         var key=net.minecraft.resources.ResourceLocation.tryParse(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"planks"));
         if(key==null)return 0;
         stopTasks(a);
         String result=CraftBackend.craft(a,l,null,new skylyn.minecraft.core.CraftGrid(2,2,java.util.Collections.nCopies(4,key.toString())),null,"minecraft:crafting_table",1);
         c.getSource().sendSuccess(()->Component.literal(result),false);return result.equals("COMMITTED")?1:0;
       }))))
     .then(Commands.literal("place_table").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         stopTasks(a);
         String result=StationBackend.place(a,pos);c.getSource().sendSuccess(()->Component.literal(result),false);return result.equals("PLACED")?1:0;
       }))))
     .then(Commands.literal("place_furnace").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         stopTasks(a);
         String result=StationBackend.place(a,pos,true);
         c.getSource().sendSuccess(()->Component.literal(result),false);
         return result.startsWith("COLLECTED")||result.equals("PLACED")||result.equals("LOADED_NOT_COOKED")?1:0;
       }))))
     .then(Commands.literal("smelt_iron").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,8)).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(smelt.reserved(a,pos)||settlement!=null&&settlement.heatReserved(c.getSource().getLevel(),pos))return 0;
         stopTasks(a);
         String result=smelt.reserved(a,pos)?"FACILITY_RESERVED":FurnaceBackend.load(a,pos,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"));
         c.getSource().sendSuccess(()->Component.literal(result),false);
         return result.startsWith("COLLECTED")||result.equals("PLACED")||result.equals("LOADED_NOT_COOKED")?1:0;
       })))))
     .then(Commands.literal("collect_iron").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(smelt.reserved(a,pos)||settlement!=null&&settlement.heatReserved(c.getSource().getLevel(),pos))return 0;
         stopTasks(a);
         String result=smelt.reserved(a,pos)?"FACILITY_RESERVED":FurnaceBackend.collect(a,pos);
         c.getSource().sendSuccess(()->Component.literal(result),false);
         return result.startsWith("COLLECTED")||result.equals("PLACED")||result.equals("LOADED_NOT_COOKED")?1:0;
       }))))
     .then(Commands.literal("smelt_batch").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,8)).executes(c->{
         if(smelt==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(settlement!=null&&settlement.heatReserved(c.getSource().getLevel(),pos))return 0;
         stopTasks(a);
         return smelt.assign(a,pos,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"))?1:0;
       })))))
     .then(Commands.literal("smelt_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(smelt==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(smelt.status(a)),false);return 1;
     })))
     .then(Commands.literal("bootstrap_iron").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("table",BlockPosArgument.blockPos())
       .then(Commands.argument("furnace",BlockPosArgument.blockPos()).executes(c->{
         if(toolGoal==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var table=BlockPosArgument.getLoadedBlockPos(c,"table");var furnace=BlockPosArgument.getLoadedBlockPos(c,"furnace");
         stopTasks(a);
         return toolGoal.bootstrap(a,table,furnace)?1:0;
       })))))
     .then(Commands.literal("iron_age").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("table",BlockPosArgument.blockPos())
       .then(Commands.argument("furnace",BlockPosArgument.blockPos()).executes(c->{
         if(toolGoal==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var table=BlockPosArgument.getLoadedBlockPos(c,"table");var furnace=BlockPosArgument.getLoadedBlockPos(c,"furnace");
         stopTasks(a);
         return toolGoal.assign(a,table,furnace)?1:0;
       })))))
     .then(Commands.literal("stone_age").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(toolGoal==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         stopTasks(a);
         return toolGoal.assign(a,pos)?1:0;
       }))))
     .then(Commands.literal("stone_age_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(toolGoal==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(toolGoal.status(a)),false);return 1;
     })))
     .then(Commands.literal("melee").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",EntityArgument.entity()).executes(c->{
         if(combat==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var target=EntityArgument.getEntity(c,"target");
         stopTasks(a);
         if(!combat.assign(a,target)){c.getSource().sendFailure(Component.literal(combat.status(a)));return 0;}
         c.getSource().sendSuccess(()->Component.literal("Bounded melee task assigned"),false);return 1;
       }))))
     .then(Commands.literal("melee_evidence").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(combat==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(combat.evidenceStatus(a)),false);return 1;
     })))
     .then(Commands.literal("melee_status").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(combat==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(combat.status(a)),false);return 1;
     })))
     .then(Commands.literal("equip_weapon").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("slot",com.mojang.brigadier.arguments.IntegerArgumentType.integer(0,35)).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         int slot=com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"slot");
         stopTasks(a);
         if(!a.inventory().equipWeapon(a,slot)){c.getSource().sendFailure(Component.literal("Slot must hold a sword or axe, and the inventory must fit the currently equipped main-hand item"));return 0;}
         c.getSource().sendSuccess(()->Component.literal(a.inventory().equipmentSummary(a)),false);return 1;
       }))))
     .then(Commands.literal("equip_armor").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("slot",com.mojang.brigadier.arguments.IntegerArgumentType.integer(0,35)).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         int slot=com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"slot");
         stopTasks(a);
         if(!a.inventory().equipArmor(a,slot)){c.getSource().sendFailure(Component.literal("Slot must hold armor valid for this Actor, and the inventory must fit the currently equipped item"));return 0;}
         c.getSource().sendSuccess(()->Component.literal(a.inventory().equipmentSummary(a)),false);return 1;
       }))))
     .then(Commands.literal("equip_shield").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("slot",com.mojang.brigadier.arguments.IntegerArgumentType.integer(0,35)).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         int slot=com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"slot");
         stopTasks(a);
         if(!a.inventory().equipShield(a,slot)){c.getSource().sendFailure(Component.literal("Slot must hold a shield valid for this Actor, and the inventory must fit the currently equipped off-hand item"));return 0;}
         c.getSource().sendSuccess(()->Component.literal(a.inventory().equipmentSummary(a)),false);return 1;
       }))))
     .then(Commands.literal("inventory").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       c.getSource().sendSuccess(()->Component.literal(a.inventory.snapshot()+" "+a.inventory.equipmentSummary(a)),false);return 1;
     })))
     .then(Commands.literal("stop").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       a.autonomous=false;guard.revoke(a);team.leave(a);stopTasks(a);return 1;
     }))));
   e.getDispatcher().register(Commands.literal("skylyn_player")
     .requires(s->s.getEntity() instanceof net.minecraft.server.level.ServerPlayer)
     .then(Commands.literal("move").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(this::playerMove))))
     .then(Commands.literal("move_status").then(Commands.argument("operation",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(this::playerMoveStatus))));
 }
 private static UUID parseOperationId(String text){try{return UUID.fromString(text);}catch(IllegalArgumentException ex){return null;}}
 private int moveGrant(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
   var source=c.getSource();
   if(session==null||moveAuthority==null)return 0;
   if(!source.getServer().usesAuthentication()){source.sendFailure(Component.literal("Player Move grants require an online-mode server"));return 0;}
   if(!(EntityArgument.getEntity(c,"player") instanceof net.minecraft.server.level.ServerPlayer player))return 0;
   if(!(EntityArgument.getEntity(c,"actor") instanceof Actor actor)||!(actor.level() instanceof net.minecraft.server.level.ServerLevel level)
     ||!actor.isAlive()||actor.isRemoved()||level.getEntity(actor.getUUID())!=actor){source.sendFailure(Component.literal("Player Move grant requires a live loaded SkyLyn actor"));return 0;}
   var current=moveAuthority.active(actor.getUUID());
   if(current!=null&&!current.player().equals(player.getUUID())){source.sendFailure(Component.literal("Actor already has a player Move grant for another player"));return 0;}
   var grant=moveAuthority.grant(actor.getUUID(),player.getUUID(),actor.moveIncarnation);
   if(grant==null){source.sendFailure(Component.literal("No new Move grant could be created"));return 0;}
   boolean created=current==null;
   LOG.info("SKYLYN_MOVE_GRANT actor="+grant.actor()+" player="+grant.player()+" generation="+grant.generation()+" created="+created);
   source.sendSuccess(()->Component.literal("Player Move grant "+(created?"created":"already active")+" actor="+grant.actor()+" player="+grant.player()+" generation="+grant.generation()),false);
   return 1;
 }
 private int moveRevoke(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
   var source=c.getSource();
   if(session==null||moveAuthority==null)return 0;
   if(!(EntityArgument.getEntity(c,"actor") instanceof Actor actor))return 0;
   var removed=moveAuthority.revoke(actor.getUUID());
   if(removed==null){source.sendFailure(Component.literal("No active player Move grant for this actor"));return 0;}
   session.revokeGrant(removed,"GRANT_REVOKED");
   LOG.info("SKYLYN_MOVE_GRANT_REVOKED actor="+removed.actor()+" player="+removed.player()+" generation="+removed.generation()+" reason=GRANT_REVOKED");
   source.sendSuccess(()->Component.literal("Player Move grant revoked actor="+removed.actor()+" player="+removed.player()+" generation="+removed.generation()),false);
   return 1;
 }
 private int moveOperation(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c){
   var source=c.getSource();
   if(session==null)return 0;
   UUID id=parseOperationId(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"operation"));
   if(id==null){source.sendFailure(Component.literal("Invalid Move operation ID"));return 0;}
   var view=session.operationForAdmin(id);
   if(view==null){source.sendFailure(Component.literal("Move operation not found or not retained"));return 0;}
   source.sendSuccess(()->Component.literal(MoveOperationHistory.describe(view)),false);return 1;
 }
 private int playerMove(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
   var source=c.getSource();
   if(session==null||!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player))return 0;
   if(!(EntityArgument.getEntity(c,"actor") instanceof Actor actor)){source.sendFailure(Component.literal("Expected a SkyLyn actor"));return 0;}
   var target=BlockPosArgument.getLoadedBlockPos(c,"target");
   var result=session.acceptPlayerMove(actor,target,player,source.getServer());
   if(!result.accepted()){source.sendFailure(Component.literal("Player Move refused: "+result.refusal()));return 0;}
   source.sendSuccess(()->Component.literal("Player Move accepted operation="+result.operationId()),false);return 1;
 }
 private int playerMoveStatus(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c){
   var source=c.getSource();
   if(session==null||!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player))return 0;
   UUID id=parseOperationId(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"operation"));
   var view=id==null?null:session.operationForPlayer(player.getUUID(),id);
   if(view==null){source.sendFailure(Component.literal("Move operation NOT_RETAINED"));return 0;}
    source.sendSuccess(()->Component.literal(MoveOperationHistory.describe(view)),false);return 1;
 }
 /** Bounded group spawn; no stacking, forcing chunks, or fabricated successes. */
 /** Disposable-world research initializer; no world editing or automatic task completion. */
 private int spawnCx4(net.minecraft.commands.CommandSourceStack source,net.minecraft.core.BlockPos target,net.minecraft.core.BlockPos store){
   if(!Boolean.getBoolean("skylyn.research.cx4")||settlement==null||settlement.availableSlots()<2)return 0;
   var l=source.getLevel();var origin=net.minecraft.core.BlockPos.containing(source.getPosition());
   var a=ACTOR.get().create(l);var b=ACTOR.get().create(l);if(a==null||b==null)return 0;
   var second=origin.offset(-2,0,0);
   for(var p:java.util.List.of(origin,second))if(l.isOutsideBuildHeight(p)||!l.hasChunkAt(p)||!l.hasChunkAt(p.above())||!l.getBlockState(p).isAir()||!l.getBlockState(p.above()).isAir()){a.discard();b.discard();return 0;}
   a.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
   b.moveTo(second.getX()+.5,second.getY(),second.getZ()+.5,0,0);
   a.setPersistenceRequired();b.setPersistenceRequired();
   a.setCustomName(Component.literal("SkyLyn-CX4-A"));b.setCustomName(Component.literal("SkyLyn-CX4-B"));
   if(!l.noCollision(a)||!l.noCollision(b)||!l.getEntities(a,a.getBoundingBox().inflate(.15)).isEmpty()||!l.getEntities(b,b.getBoundingBox().inflate(.15)).isEmpty()
      ||!b.inventory().insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS,5)).isEmpty()){a.discard();b.discard();return 0;}
   if(!l.addFreshEntity(a)||!l.addFreshEntity(b)){a.discard();b.discard();return 0;}
   var group=new SettlementSession.Group(l,skylyn.minecraft.core.DelegationProfile.FULL,null);
   if(!settlement.grantCx4(a,b,group,target,store)){a.discard();b.discard();return 0;}
   source.sendSuccess(()->Component.literal("CX4 initialized: empty requester, donor=5 oak planks, initial need=4, existing test chest; no scripted execution"),false);return 1;
 }
 private int spawnCx5(net.minecraft.commands.CommandSourceStack source,net.minecraft.core.BlockPos target){
   if(!Boolean.getBoolean("skylyn.research.cx5")||settlement==null||settlement.availableSlots()<1)return 0;
   var l=source.getLevel();var origin=net.minecraft.core.BlockPos.containing(source.getPosition());
   if(l.isOutsideBuildHeight(origin)||!l.hasChunkAt(origin)||!l.hasChunkAt(origin.above())||
      !l.getBlockState(origin).isAir()||!l.getBlockState(origin.above()).isAir())return 0;
   var a=ACTOR.get().create(l);if(a==null)return 0;
   a.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);a.setPersistenceRequired();
   a.setCustomName(Component.literal("SkyLyn-CX5"));
   if(!l.noCollision(a)||!l.getEntities(a,a.getBoundingBox().inflate(.15)).isEmpty()){a.discard();return 0;}
   if(!l.addFreshEntity(a)){a.discard();return 0;}
   var group=new SettlementSession.Group(l,skylyn.minecraft.core.DelegationProfile.FULL,null);group.cx5=true;
   if(!settlement.grantCx0(a,group,target)){a.discard();return 0;}
   source.sendSuccess(()->Component.literal("CX5 initialized: empty inventory, fixed table target, native recipe dependencies, 2400 tick limit"),false);return 1;
 }
 private int spawnCx0(net.minecraft.commands.CommandSourceStack source,net.minecraft.core.BlockPos target){
   if(!Boolean.getBoolean("skylyn.research.cx0")||settlement==null||settlement.availableSlots()<1)return 0;
   var l=source.getLevel();var origin=net.minecraft.core.BlockPos.containing(source.getPosition());
   if(l.isOutsideBuildHeight(origin)||!l.hasChunkAt(origin)||!l.hasChunkAt(origin.above())||
      !l.getBlockState(origin).isAir()||!l.getBlockState(origin.above()).isAir())return 0;
   var a=ACTOR.get().create(l);if(a==null)return 0;
   a.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,source.getRotation().y,0);a.setPersistenceRequired();
   if(!l.noCollision(a)||!l.getEntities(a,a.getBoundingBox().inflate(.15)).isEmpty()){a.discard();return 0;}
   a.setCustomName(Component.literal("SkyLyn-CX0-"+a.getUUID().toString().substring(0,4)));
   if(!a.inventory().insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CRAFTING_TABLE)).isEmpty()){a.discard();return 0;}
   if(!l.addFreshEntity(a)){a.discard();return 0;}
   var group=new SettlementSession.Group(l,skylyn.minecraft.core.DelegationProfile.FULL,source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player?player.getUUID():null);
   if(!settlement.grantCx0(a,group,target)){a.discard();return 0;}
   source.sendSuccess(()->Component.literal("CX0 initialized actor="+a.getUUID()+" target="+target.toShortString()+"; initial table=1; autonomous path, 1200 tick limit"),false);return 1;
 }
 private int spawnSurvival(net.minecraft.commands.CommandSourceStack source,int requested){return spawnSurvival(source,requested,skylyn.minecraft.core.DelegationProfile.FULL);}
 private int spawnSurvival(net.minecraft.commands.CommandSourceStack source,int requested,skylyn.minecraft.core.DelegationProfile profile){
   return spawnSurvival(source,requested,profile,24);
 }
 private int spawnSurvival(net.minecraft.commands.CommandSourceStack source,int requested,skylyn.minecraft.core.DelegationProfile profile,int radius){
    if(settlement==null)return 0;
    boolean tech=profile==skylyn.minecraft.core.DelegationProfile.TECHNOLOGY;
    boolean rg4FurnaceFixture=tech&&Boolean.getBoolean("skylyn.research.rg4.furnacefixture");
     boolean rg4StoneOutcropFixture=rg4FurnaceFixture&&Boolean.getBoolean("skylyn.research.rg4.stoneoutcrop");
    if(tech&&requested!=1){source.sendFailure(Component.literal("Technology delegation currently requires one Actor"));return 0;}
   int food=tech&&TechChainTrace.enabled()&&source.getEntity()==null?Integer.getInteger("skylyn.research.techchain.initial_food",0):0;
   if(food<0||food>64){source.sendFailure(Component.literal("Technology initial food must be 0..64"));return 0;}
   var l=source.getLevel();var origin=net.minecraft.core.BlockPos.containing(source.getPosition());
   int allowed=Math.min(requested,settlement.availableSlots()),spawned=0;
   var group=new SettlementSession.Group(l,profile,source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player?player.getUUID():null);group.memoryAnchor=origin.immutable();group.workRadius=radius;
   LOG.info("SKYLYN_FIELD_START stage=S01-L version=0.4.0-alpha.28 requested={} profile={} radius={} origin={} dimension={} server_tick={} world_tick={} snapshot={}",
       requested,profile,radius,origin.toShortString(),l.dimension().location(),l.getServer().getTickCount(),l.getGameTime(),Boolean.getBoolean("skylyn.research.snapshot"));
   for(var offset:skylyn.minecraft.core.SpawnBatchPlanner.offsets(requested)){
     if(spawned>=allowed)break;
     for(int dy:new int[]{0,1,-1,2,-2,3,-3}){
       var p=origin.offset(offset.x(),dy,offset.z());var below=p.below();var above=p.above();
       if(l.isOutsideBuildHeight(p)||l.isOutsideBuildHeight(above)||l.isOutsideBuildHeight(below)||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p))continue;
       var floor=l.getBlockState(below);
       if(!floor.isFaceSturdy(l,below,net.minecraft.core.Direction.UP)||!floor.getFluidState().isEmpty()||floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)||!l.getBlockState(p).isAir()||!l.getBlockState(above).isAir())continue;
        Actor a=ACTOR.get().create(l);if(a==null)continue;
        a.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,source.getRotation().y,0);a.setPersistenceRequired();
        if(!l.noCollision(a)||!l.getEntities(a,a.getBoundingBox().inflate(.15)).isEmpty()){a.discard();continue;}
        a.setCustomName(Component.literal("SkyLyn-"+a.getUUID().toString().substring(0,4)));
        if(food>0&&!a.inventory().insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD,food)).isEmpty()){a.discard();continue;}
         net.minecraft.core.BlockPos fixtureTable=null;int stoneOutcrop=0;
        if(rg4FurnaceFixture){
           if(rg4StoneOutcropFixture){stoneOutcrop=rg4BuildStoneOutcrop(l,p);if(stoneOutcrop<8){a.discard();continue;}}
           fixtureTable=rg4FixtureTableSite(l,p);
          if(fixtureTable==null||!a.inventory().insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE)).isEmpty()
             ||!a.inventory().insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,2)).isEmpty()){a.discard();continue;}
          if(!l.setBlockAndUpdate(fixtureTable,net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState())){a.discard();continue;}
        }
        if(!l.addFreshEntity(a)){a.discard();continue;}
        if(!settlement.grant(a,group)){a.discard();continue;}
        if(rg4FurnaceFixture){
          if(!group.board.recover("table",fixtureTable.immutable(),true))LOG.warn("SKYLYN_RG4_FIXTURE_ERROR actor={} table_registration_failed",a.getUUID());
          else LOG.info("SKYLYN_RG4_FIXTURE actor={} table={} bread={} stone_pickaxe=1 cobblestone=2 stone_outcrop={}",a.getUUID(),fixtureTable.toShortString(),food,stoneOutcrop);
          if(rg4StoneOutcropFixture&&stoneOutcrop>=8)LOG.info("SKYLYN_RG4_FIXTURE_CONTROLLED actor={} kind=stone_outcrop blocks={} min={} max={} pad_min={} pad_max={} material=minecraft:stone source=initialization_fixture natural_discovery=false",a.getUUID(),stoneOutcrop,p.offset(-1,0,3).toShortString(),p.offset(1,1,4).toShortString(),p.offset(-2,0,0).toShortString(),p.offset(2,0,6).toShortString());
        }
        if(tech)TechChainTrace.emit(a,"START",null,"group",group.id.toString(),"profile",profile.name(),"seed",l.getSeed(),"initial_food",food,"radius",radius);
       spawned++;break;
     }
   }
   final int actual=spawned;
   settlement.traceFoodStartup(group,origin,requested,actual);
   source.sendSuccess(()->Component.literal("SkyLyn S01-L spawned "+actual+"/"+requested+" working actors; profile="+profile+"; work radius="+radius+"; use designated fresh land"),false);
   return actual;
 }
  private void attributes(EntityAttributeCreationEvent e){e.put(ACTOR.get(),Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,0.32).add(Attributes.ATTACK_DAMAGE,2.0).build());}
  /** R1F fixture-only initial real crafting table next to the actor. Never used without the explicit property. */
  private static net.minecraft.core.BlockPos rg4FixtureTableSite(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos origin){
    for(int r=1;r<=3;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
      if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
      var q=origin.offset(dx,0,dz);if(!l.hasChunkAt(q))continue;
      var below=q.below();var fs=l.getBlockState(below);
      if(l.getBlockState(q).isAir()&&l.getBlockState(q.above()).isAir()&&fs.isFaceSturdy(l,below,net.minecraft.core.Direction.UP)
          &&fs.getFluidState().isEmpty()&&!(fs.getBlock() instanceof net.minecraft.world.level.block.FallingBlock))return q;
    }
    return null;
  }
  /** R2 controlled fixture: deterministic safe stone outcrop (12 stone blocks) on a prepared
   * flat pad next to the actor. Registered as an initialization fixture; it never pre-credits
   * observations, drops, mineral receipts or decisions. */
  private static int rg4BuildStoneOutcrop(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos origin){
    if(!l.hasChunkAt(origin)||l.isOutsideBuildHeight(origin.getY()+6)||l.isOutsideBuildHeight(origin.getY()-1))return 0;
    var floor=net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
    var air=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    for(int dx=-2;dx<=2;dx++)for(int dz=0;dz<=6;dz++){
      var q=origin.offset(dx,0,dz);if(!l.hasChunkAt(q))return 0;
      l.setBlockAndUpdate(q.below(),floor);
      for(int dy=0;dy<=5;dy++)l.setBlockAndUpdate(q.above(dy),air);
    }
    var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();int count=0;
    for(int dx=-1;dx<=1;dx++)for(int dz=3;dz<=4;dz++)for(int dy=0;dy<=1;dy++){
      var q=origin.offset(dx,dy,dz);l.setBlockAndUpdate(q,stone);
      if(!l.getBlockState(q).is(net.minecraft.world.level.block.Blocks.STONE))return 0;
      count++;
    }
    return count;
  }
  public static final class Actor extends PathfinderMob {
   // Replicated presentation only; never equip a fake/copy tool into game inventory.
   private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> VISUAL_ACTION=
     net.minecraft.network.syncher.SynchedEntityData.defineId(Actor.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
   private static final net.minecraft.network.syncher.EntityDataAccessor<net.minecraft.world.item.ItemStack> VISUAL_ITEM=
     net.minecraft.network.syncher.SynchedEntityData.defineId(Actor.class,net.minecraft.network.syncher.EntityDataSerializers.ITEM_STACK);
   private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> VISUAL_PULSE=
     net.minecraft.network.syncher.SynchedEntityData.defineId(Actor.class,net.minecraft.network.syncher.EntityDataSerializers.INT);
   private int visualUntil,clientPulse=Integer.MIN_VALUE;
   private float clientActionAge;
   private final java.util.EnumSet<skylyn.minecraft.core.ActionPresentation> clientVisualSeen=java.util.EnumSet.noneOf(skylyn.minecraft.core.ActionPresentation.class);
   /** Called only by the client renderer, using a replicated event serial, not vanilla swing packets. */
   public float presentationAge(float age){
     int pulse=getEntityData().get(VISUAL_PULSE);
     var shown=visualAction();if(shown!=skylyn.minecraft.core.ActionPresentation.IDLE&&clientVisualSeen.add(shown))LOG.debug("SKYLYN_VISUAL actor={} action={} pulse={} item={}",getUUID(),shown,pulse,visualItem());
     if(pulse!=clientPulse){clientPulse=pulse;clientActionAge=age;}
     return Math.max(0,age-clientActionAge);
   }
   @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){
     super.defineSynchedData(builder);builder.define(VISUAL_ACTION,skylyn.minecraft.core.ActionPresentation.IDLE.id());builder.define(VISUAL_ITEM,net.minecraft.world.item.ItemStack.EMPTY);builder.define(VISUAL_PULSE,0);
   }
   public skylyn.minecraft.core.ActionPresentation visualAction(){return skylyn.minecraft.core.ActionPresentation.fromId(getEntityData().get(VISUAL_ACTION));}
   public net.minecraft.world.item.ItemStack visualItem(){return getEntityData().get(VISUAL_ITEM);}
   void present(skylyn.minecraft.core.ActionPresentation action,net.minecraft.world.item.ItemStack actual,net.minecraft.core.BlockPos target,int ticks,boolean swingNow){
     if(level().isClientSide||!isAlive())return;
     var shown=actual.isEmpty()?net.minecraft.world.item.ItemStack.EMPTY:actual.copyWithCount(1);
     boolean changed=visualAction()!=action;
     if(changed)getEntityData().set(VISUAL_ACTION,action.id());
     if(changed||swingNow)getEntityData().set(VISUAL_PULSE,getEntityData().get(VISUAL_PULSE)+1);
     if(!net.minecraft.world.item.ItemStack.matches(visualItem(),shown))getEntityData().set(VISUAL_ITEM,shown);
     visualUntil=tickCount+Math.max(1,Math.min(200,action==skylyn.minecraft.core.ActionPresentation.MINE||action==skylyn.minecraft.core.ActionPresentation.EAT?ticks:Math.max(20,ticks)));
     if(target!=null&&(changed||swingNow)){
       double dx=target.getX()+.5-getX(),dz=target.getZ()+.5-getZ();
       if(dx*dx+dz*dz>.01){
         float yaw=(float)(Math.atan2(dz,dx)*180/Math.PI)-90f;
         setYRot(yaw);setYBodyRot(yaw);
       }
       getLookControl().setLookAt(target.getX()+.5,target.getY()+.5,target.getZ()+.5,45,45);
     }
     if(swingNow)swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
   }
   void clearPresentation(skylyn.minecraft.core.ActionPresentation expected){
     if(level().isClientSide||visualAction()!=expected)return;
     getEntityData().set(VISUAL_ACTION,skylyn.minecraft.core.ActionPresentation.IDLE.id());
     getEntityData().set(VISUAL_ITEM,net.minecraft.world.item.ItemStack.EMPTY);visualUntil=0;
   }
   final Object moveIncarnation=new Object(); // transient identity, never NBT
   boolean autonomous=false;
   boolean technologyDelegated=false; // transient, set only by live SettlementSession grant
   skylyn.minecraft.core.RecoveryRecord.Identity recoveryIdentity;
   skylyn.minecraft.core.RecoveryRecord.Checkpoint recoveryCheckpoint;
   net.minecraft.core.BlockPos worksite,chest; // session-local; never claim arbitrary existing containers
   int hunger=20;
   int hungerTicks;
   String autoStatus="NEW",autoDimension="";
   @Override public void tick(){
     super.tick();
     if(!(level() instanceof net.minecraft.server.level.ServerLevel l)||!isAlive())return;
     if(instance!=null&&l.getEntity(getUUID())==this)instance.observeMoveActor(this);
     if(visualAction()!=skylyn.minecraft.core.ActionPresentation.IDLE&&tickCount>=visualUntil)clearPresentation(visualAction());
     // Research hold: legacy autonomous world mutation is not admitted yet.
     // Diagnostic status is updated by MaintenanceSession; no native autonomous actions.
   }
   private final ActorInventory inventory=new ActorInventory();
   ActorInventory inventory(){return inventory;}
   public Actor(EntityType<? extends PathfinderMob> type,Level level){super(type,level);}
   @Override public void onAddedToLevel(){
     super.onAddedToLevel();
     if(instance!=null&&level() instanceof net.minecraft.server.level.ServerLevel&&isAlive())instance.observeMoveActor(this);
   }
   @Override public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){
     super.addAdditionalSaveData(tag);tag.putBoolean("SkyLynAuto",autonomous);tag.putInt("SkyLynHunger",hunger);tag.putInt("SkyLynHungerTicks",hungerTicks);
     var data=new net.minecraft.nbt.CompoundTag();inventory.save(data,registryAccess());tag.put("SkyLynInventory",data);
     if(!level().isClientSide&&instance!=null&&instance.settlement!=null)instance.settlement.captureRecovery(this);
     if(recoveryIdentity!=null)tag.put("SkyLynRecoveryIdentity",RecoveryNbt.identity(recoveryIdentity));
     if(recoveryCheckpoint!=null)tag.put("SkyLynRecoveryCheckpoint",RecoveryNbt.checkpoint(recoveryCheckpoint));
   }
   @Override public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){
     super.readAdditionalSaveData(tag);autonomous=false; // delegation is never restored from entity NBT
     recoveryIdentity=RecoveryNbt.identity(tag.getCompound("SkyLynRecoveryIdentity"));
     if(recoveryIdentity!=null&&!recoveryIdentity.actor().equals(getUUID()))recoveryIdentity=null;
     recoveryCheckpoint=recoveryIdentity==null?null:RecoveryNbt.checkpoint(tag.getCompound("SkyLynRecoveryCheckpoint"));
     if(tag.contains("SkyLynHunger"))hunger=Math.max(0,Math.min(20,tag.getInt("SkyLynHunger")));hungerTicks=Math.max(0,Math.min(599,tag.getInt("SkyLynHungerTicks")));inventory.load(tag.getCompound("SkyLynInventory"),registryAccess());
     for(var slot:java.util.List.of(EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
       if(!getItemBySlot(slot).isEmpty())setGuaranteedDrop(slot);
   }
   @Override protected void dropCustomDeathLoot(net.minecraft.server.level.ServerLevel level,net.minecraft.world.damagesource.DamageSource source,boolean recentlyHit){
     super.dropCustomDeathLoot(level,source,recentlyHit);inventory.drop(this);
   }
   @Override protected net.minecraft.world.InteractionResult mobInteract(net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
     if(hand!=net.minecraft.world.InteractionHand.MAIN_HAND||!player.isShiftKeyDown())return super.mobInteract(player,hand);
     if(level().isClientSide)return net.minecraft.world.InteractionResult.SUCCESS;
     if(player instanceof net.minecraft.server.level.ServerPlayer sp&&instance!=null&&instance.settlement!=null){
       String result;
       if(!autonomous&&sp.getItemInHand(hand).isEmpty()&&recoveryIdentity!=null){
         result=instance.busy(this)?"SkyLyn: existing activity must stop before recovery.":instance.settlement.resume(this,sp);
       }else result=instance.settlement.requestAid(this,sp,sp.getItemInHand(hand));
       sp.displayClientMessage(Component.literal(result),false);
       return net.minecraft.world.InteractionResult.CONSUME;
     }
     return super.mobInteract(player,hand);
   }
   @Override protected void registerGoals(){} // cognition must not run in vanilla goals
 }
}
