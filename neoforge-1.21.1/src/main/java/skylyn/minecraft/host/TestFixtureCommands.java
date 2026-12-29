package skylyn.minecraft.host;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Test-only crop/fake-player condition fixture. Registered only when -Dskylyn.testfixture=true. */
final class TestFixtureCommands {
  private static final Logger LOG = LoggerFactory.getLogger("SkyLynTestFixture");
  private static final GameProfile FAKE_PROFILE = new GameProfile(
      UUID.fromString("5a17e6b2-1f4c-4d8e-9a34-7bd3c2f0e001"), "SkyLynFixture");

  private static FarmSimulation tickFixture;
  static void closeTickFixture(){if(tickFixture!=null){tickFixture.close();tickFixture=null;}}
  private TestFixtureCommands(){}

  static void register(CommandDispatcher<CommandSourceStack> dispatcher){
    dispatcher.register(Commands.literal("skylyn_testfixture")
      .requires(s->s.hasPermission(2))
      .then(Commands.literal("probe").executes(TestFixtureCommands::probe))
      .then(Commands.literal("fakeplayer").executes(TestFixtureCommands::fakeplayer))
      .then(Commands.literal("tickticket").executes(c->tickTicket(c,true)))
      .then(Commands.literal("untickticket").executes(c->tickTicket(c,false)))
      .then(Commands.literal("preseedplot").then(Commands.argument("target",
        net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(TestFixtureCommands::preseedPlot)))
      .then(Commands.literal("clearwater").executes(TestFixtureCommands::clearWater)));
  }

  private static int preseedPlot(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException{
    var settlement=SkyLynMod.testFixtureSettlement();
    var pos=net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx,"target");
    boolean ok=settlement!=null&&settlement.testFixturePreseedPlot(pos);
    LOG.info("SKYLYN_TESTFIXTURE preseedplot pos={} ok={}",pos.toShortString(),ok);
    return ok?1:0;
  }

  private static int clearWater(CommandContext<CommandSourceStack> ctx){
    var settlement=SkyLynMod.testFixtureSettlement();
    boolean ok=settlement!=null&&settlement.testFixtureClearWater();
    LOG.info("SKYLYN_TESTFIXTURE clearwater ok={}",ok);
    return ok?1:0;
  }

  private static int probe(CommandContext<CommandSourceStack> ctx){
    ServerLevel level=ctx.getSource().getLevel();
    BlockPos pos=BlockPos.containing(ctx.getSource().getPosition());
    LOG.info("SKYLYN_TESTFIXTURE probe {}", fields(level,pos));
    return 1;
  }

  private static int fakeplayer(CommandContext<CommandSourceStack> ctx){
    ServerLevel level=ctx.getSource().getLevel();
    BlockPos pos=BlockPos.containing(ctx.getSource().getPosition());
    FakePlayer fake=FakePlayerFactory.get(level,FAKE_PROFILE);
    boolean already=level.players().contains(fake);
    if(!already){
      fake.moveTo(pos.getX()+0.5D,pos.getY(),pos.getZ()+0.5D,0.0F,0.0F);
      level.addNewPlayer(fake);
    }
    LOG.info("SKYLYN_TESTFIXTURE fakeplayer added={} already={} present={} {}",!already,already,level.players().contains(fake),fields(level,pos));
    return 1;
  }

  // Test-only native backend probe, never registered in normal operation.
  private static int tickTicket(CommandContext<CommandSourceStack> ctx,boolean add){
    var level=ctx.getSource().getLevel();var pos=BlockPos.containing(ctx.getSource().getPosition());
    if(add&&(!level.hasChunkAt(pos)||!level.getBlockState(pos).is(Blocks.WHEAT)))return 0;
    if(tickFixture==null)tickFixture=new FarmSimulation(UUID.fromString("5a17e6b2-1f4c-4d8e-9a34-7bd3c2f0e029"));
    tickFixture.reconcile(add?java.util.List.of(new FarmSimulation.Site(level,new ChunkPos(pos))):java.util.List.of());
    LOG.info("SKYLYN_TESTFIXTURE tickticket requested={} {}",add,fields(level,pos));
    return 1;
  }

  private static String fields(ServerLevel level,BlockPos pos){
    BlockState state=level.getBlockState(pos);
    int age=state.is(Blocks.WHEAT)?state.getValue(CropBlock.AGE):-1;
    ChunkPos chunk=new ChunkPos(pos);
    var chunkMap=level.getChunkSource().chunkMap;
    var distance=chunkMap.getDistanceManager();
    Player nearest=level.getNearestPlayer(pos.getX()+0.5D,pos.getY()+0.5D,pos.getZ()+0.5D,64.0D,false);
    return "tick="+level.getServer().getTickCount()
      +" gameTime="+level.getGameTime()
      +" dayTime="+level.getDayTime()
      +" x="+pos.getX()+" y="+pos.getY()+" z="+pos.getZ()
      +" block="+BuiltInRegistries.BLOCK.getKey(state.getBlock())
      +" age="+age
      +" light="+level.getRawBrightness(pos,0)
      +" loaded="+level.isLoaded(pos)
      +" shouldTick="+level.shouldTickBlocksAt(pos)
      +" forceTicks="+distance.shouldForceTicks(chunk.toLong())
      +" entityTicking="+level.isPositionEntityTicking(pos)
      +" players="+level.players().size()
      +" playerList="+level.getServer().getPlayerList().getPlayers().size()
      +" nearest="+(nearest==null?"none":nearest.getName().getString())
      +" nearestFake="+(nearest instanceof FakePlayer)
      +" spawnProximity="+chunkMap.getPlayersCloseForSpawning(chunk).size()
      +" hasPlayersNearby="+distance.hasPlayersNearby(chunk.toLong())
      +" naturalSpawningAllowed="+level.isNaturalSpawningAllowed(pos)
      +" randomTickSpeed="+level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
  }
}
