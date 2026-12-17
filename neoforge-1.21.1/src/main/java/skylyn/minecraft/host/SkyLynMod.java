package skylyn.minecraft.host;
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
 public static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"skylyn_minecraft");
 public static final java.util.function.Supplier<EntityType<Actor>> ACTOR=TYPES.register("actor",()->EntityType.Builder.of(Actor::new,MobCategory.MISC).sized(0.6f,1.8f).build("skylyn_minecraft:actor"));
 private MoveSession session;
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
   TYPES.register(bus);bus.addListener(this::attributes);
   NeoForge.EVENT_BUS.addListener(this::started);
   NeoForge.EVENT_BUS.addListener(this::stopping);
   NeoForge.EVENT_BUS.addListener(this::tick);
   NeoForge.EVENT_BUS.addListener(this::commands);
 }
 private void started(ServerStartedEvent e){cognition=new java.util.concurrent.ThreadPoolExecutor(4,4,0,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<>(64),new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());session=new MoveSession(cognition);pickup=new PickupSession(cognition);mining=new MiningSession(cognition);production=new ProductionSession(cognition);gather=new GatherSession(session,mining,pickup,production);smelt=new SmeltSession();toolGoal=new ToolGoalSession(cognition,gather,production,session,smelt);combat=new CombatSession(session);guard=new GuardSession(session,this::busy);team=new TeamSession(session,this::busy);strategy=new StrategySession(team);}
 private void stopping(ServerStoppingEvent e){if(session!=null){strategy.close();strategy=null;team.close();team=null;guard.close();guard=null;combat.close();combat=null;toolGoal.close();toolGoal=null;smelt.close();smelt=null;gather.close();gather=null;session.close();session=null;pickup.close();pickup=null;mining.close();mining=null;production.close();production=null;cognition.shutdownNow();cognition=null;}}
 private void tick(ServerTickEvent.Post e){if(session!=null){session.tick(e.getServer());pickup.tick();mining.tick();production.tick();gather.tick();smelt.tick();toolGoal.tick();combat.tick();team.tick();strategy.tick();guard.tick();if(e.getServer().getTickCount()%20==0)cognition.purge();}}
 private boolean busy(Actor a){return session.active(a)||pickup.active(a)||mining.active(a)||production.active(a)
   ||gather.active(a)||smelt.active(a)||toolGoal.active(a)||combat.busy(a);}
 private void stopTasks(Actor a){
   team.preempt(a);combat.stop(a);toolGoal.stop(a);gather.stop(a);smelt.stop(a);
   production.stop(a);mining.stop(a);pickup.stop(a);session.stop(a);
 }
 private void commands(RegisterCommandsEvent e){
   e.getDispatcher().register(Commands.literal("skylyn").requires(s->s.hasPermission(2))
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
         return team.join(a,com.mojang.brigadier.arguments.StringArgumentType.getString(c,"team"))?1:0;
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
       return guard.delegate(a)?1:0;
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
     .then(Commands.literal("pickup").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("item",com.mojang.brigadier.arguments.StringArgumentType.string())
       .then(Commands.argument("count",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,64)).executes(c->{
         if(pickup==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         String item=com.mojang.brigadier.arguments.StringArgumentType.getString(c,"item");
         var id=net.minecraft.resources.ResourceLocation.tryParse(item);
         if(id==null||!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id))return 0;
         stopTasks(a);pickup.assign(a,id.toString(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"));return 1;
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
         if(smelt.reserved(a,pos))return 0;
         stopTasks(a);
         String result=smelt.reserved(a,pos)?"FACILITY_RESERVED":FurnaceBackend.load(a,pos,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"count"));
         c.getSource().sendSuccess(()->Component.literal(result),false);
         return result.startsWith("COLLECTED")||result.equals("PLACED")||result.equals("LOADED_NOT_COOKED")?1:0;
       })))))
     .then(Commands.literal("collect_iron").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a)||a.level()!=c.getSource().getLevel())return 0;
         var pos=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(smelt.reserved(a,pos))return 0;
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
       guard.revoke(a);team.leave(a);stopTasks(a);return 1;
     }))));
 }
 private void attributes(EntityAttributeCreationEvent e){e.put(ACTOR.get(),Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,0.25).add(Attributes.ATTACK_DAMAGE,2.0).build());}
 public static final class Actor extends PathfinderMob {
   private final ActorInventory inventory=new ActorInventory();
   ActorInventory inventory(){return inventory;}
   public Actor(EntityType<? extends PathfinderMob> type,Level level){super(type,level);}
   @Override public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){
     super.addAdditionalSaveData(tag);
     var data=new net.minecraft.nbt.CompoundTag();inventory.save(data,registryAccess());tag.put("SkyLynInventory",data);
   }
   @Override public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){
     super.readAdditionalSaveData(tag);inventory.load(tag.getCompound("SkyLynInventory"),registryAccess());
     for(var slot:java.util.List.of(EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
       if(!getItemBySlot(slot).isEmpty())setGuaranteedDrop(slot);
   }
   @Override protected void dropCustomDeathLoot(net.minecraft.server.level.ServerLevel level,net.minecraft.world.damagesource.DamageSource source,boolean recentlyHit){
     super.dropCustomDeathLoot(level,source,recentlyHit);inventory.drop(this);
   }
   @Override protected void registerGoals(){} // cognition must not run in vanilla goals
 }
}
