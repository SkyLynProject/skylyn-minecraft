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
 public SkyLynMod(IEventBus bus){
   TYPES.register(bus);bus.addListener(this::attributes);
   NeoForge.EVENT_BUS.addListener(this::started);
   NeoForge.EVENT_BUS.addListener(this::stopping);
   NeoForge.EVENT_BUS.addListener(this::tick);
   NeoForge.EVENT_BUS.addListener(this::commands);
 }
 private void started(ServerStartedEvent e){session=new MoveSession();}
 private void stopping(ServerStoppingEvent e){if(session!=null){session.close();session=null;}}
 private void tick(ServerTickEvent.Post e){if(session!=null)session.tick(e.getServer());}
 private void commands(RegisterCommandsEvent e){
   e.getDispatcher().register(Commands.literal("skylyn").requires(s->s.hasPermission(2))
     .then(Commands.literal("move").then(Commands.argument("actor",EntityArgument.entity())
       .then(Commands.argument("target",BlockPosArgument.blockPos()).executes(c->{
         var entity=EntityArgument.getEntity(c,"actor");
         var target=BlockPosArgument.getLoadedBlockPos(c,"target");
         if(session==null||!(entity instanceof Actor a)||a.level()!=c.getSource().getLevel()
           ||target.getY()!=a.blockPosition().getY()||target.distSqr(a.blockPosition())>1024){
           c.getSource().sendFailure(Component.literal("Expected a SkyLyn actor and a loaded same-height target within 32 blocks"));return 0;
         }
         session.assign(a,target);c.getSource().sendSuccess(()->Component.literal("Move task assigned"),false);return 1;
       }))))
     .then(Commands.literal("stop").then(Commands.argument("actor",EntityArgument.entity()).executes(c->{
       if(session==null||!(EntityArgument.getEntity(c,"actor") instanceof Actor a))return 0;
       session.stop(a);return 1;
     }))));
 }
 private void attributes(EntityAttributeCreationEvent e){e.put(ACTOR.get(),Mob.createMobAttributes().add(Attributes.MAX_HEALTH,20).add(Attributes.MOVEMENT_SPEED,0.25).build());}
 public static final class Actor extends PathfinderMob {
   public Actor(EntityType<? extends PathfinderMob> type,Level level){super(type,level);}
   @Override protected void registerGoals(){} // cognition must not run in vanilla goals
 }
}
