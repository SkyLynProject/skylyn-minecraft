package skylyn.minecraft.host;

import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import skylyn.minecraft.core.PlacementInteraction;
import static skylyn.minecraft.core.PlacementInteraction.*;

/** Restricted Actor single-table operation, NOT player right-click parity.
 * The caller owns mission/role selection. All native calls occur on the server thread.
 * Snapshot/EntityPlaceEvent flow is based on the inspected NeoForge mechanism;
 * exact 21.1.200 host compilation and live cancellation tests remain mandatory. */
final class TablePlacementPort implements PlacementInteraction.Port {
 static final String ITEM="minecraft:crafting_table";
 static final String RULES="minecraft-1.21.1/restricted-actor-table-v1";
 private final SkyLynMod.Actor actor;
 private final ServerLevel level;
 private final BlockPos pos;
 private final Scope issued;
 private final Supplier<Optional<Scope>> authority;
 private final BooleanSupplier precondition;
 private final Profile profile;
 private SimpleContainer before,staged;
 private BlockState original,support;
 private boolean began;
 TablePlacementPort(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,Scope issued,Supplier<Optional<Scope>> authority,BooleanSupplier precondition){
   this.actor=actor;this.level=level;this.pos=pos.immutable();this.issued=issued;this.authority=authority;this.precondition=precondition;
   String loader=net.neoforged.fml.ModList.get().getModContainerById("neoforge").map(c->c.getModInfo().getVersion().toString()).orElse("unknown");
   profile=new Profile(VERSION,"minecraft-actor-table/0.2.0","Minecraft 1.21.1/NeoForge "+loader,RULES+"/neoforge-"+loader,
       loader.equals("unknown")?Set.of():Set.of(MECHANISM),Set.of(ITEM),Set.of(ITEM));
 }
 public Profile profile(){return profile;}
 public Optional<Scope> current(){return authority.get().filter(issued::equals);}
 private boolean loaded(){return level.hasChunkAt(pos)&&level.hasChunkAt(pos.below())&&!level.isOutsideBuildHeight(pos)&&level.getWorldBorder().isWithinBounds(pos);}
 private boolean identity(){return issued.actor().equals(actor.getUUID())&&issued.world().equals(level.dimension().location().toString())&&actor.level()==level&&actor.isAlive()&&!actor.isRemoved()&&level.getEntity(actor.getUUID())==actor;}
 private boolean permission(){return level.getServer().isSameThread()&&current().isPresent()&&identity()&&loaded()&&level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);}
 private boolean geometry(){return loaded()&&actor.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))<=9
   &&level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)
   &&level.getEntities(actor,new AABB(pos)).isEmpty()&&!actor.getBoundingBox().intersects(new AABB(pos));}
 private int tables(SimpleContainer inv){int n=0;for(int i=0;i<inv.getContainerSize();i++){var v=inv.getItem(i);if(v.is(Items.CRAFTING_TABLE)&&v.getComponentsPatch().isEmpty())n+=v.getCount();}return n;}
 private Observation observation(SimpleContainer inv){
   return new Observation(issued,new Site(issued.world(),pos.getX(),pos.getY(),pos.getZ()),
       net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString(),ITEM,tables(inv),level.getGameTime());
 }
 public Optional<Observation> observe(){
   if(!permission()||!precondition.getAsBoolean()||!geometry())return Optional.empty();
   return Optional.of(observation(actor.inventory().stage()));
 }
 public Optional<String> deny(Proposal p){
   if(!ITEM.equals(p.before().item())||!ITEM.equals(p.resultBlock())||!issued.equals(p.before().scope())||
      !p.before().site().equals(new Site(issued.world(),pos.getX(),pos.getY(),pos.getZ())))return Optional.of("UNSUPPORTED_TARGET");
   if(!permission()||!precondition.getAsBoolean()||!geometry()||!level.getBlockState(pos).isAir()||level.getBlockEntity(pos)!=null)return Optional.of("CURRENT_PLACEMENT_DENIED");
   if(level.captureBlockSnapshots||level.restoringBlockSnapshots||!level.capturedBlockSnapshots.isEmpty())return Optional.of("HOST_SNAPSHOT_BUSY");
   before=actor.inventory().stage();staged=actor.inventory().stage();original=level.getBlockState(pos);support=level.getBlockState(pos.below());
   if(!observation(before).equals(p.before()))return Optional.of("STALE_NATIVE_SNAPSHOT");
   boolean found=false;
   for(int i=0;i<staged.getContainerSize();i++){
     var stack=staged.getItem(i);
     if(stack.is(Items.CRAFTING_TABLE)&&stack.getComponentsPatch().isEmpty()){stack.shrink(1);found=true;break;}
   }
   return found?Optional.empty():Optional.of("INPUT_MISSING");
 }
 private static NativeResult result(NativeStatus state,String reason){return new NativeResult(state,reason);}
 private boolean originalInput(){return StorageExecution.same(before,actor.inventory().stage());}
 private boolean provisional(BlockState state){return loaded()&&level.getBlockState(pos).equals(state)&&level.getBlockEntity(pos)==null;}
 /** Roll back only the exact provisional block owned by this operation. Never overwrite a changed external target. */
 private boolean rollback(BlockSnapshot snapshot,BlockState placed){
   if(snapshot==null||!provisional(placed)||level.captureBlockSnapshots||level.restoringBlockSnapshots||!level.capturedBlockSnapshots.isEmpty())return false;
   level.restoringBlockSnapshots=true;
   try{return snapshot.restore(snapshot.getFlags()|Block.UPDATE_CLIENTS)&&level.getBlockState(pos).equals(original);}
   finally{level.restoringBlockSnapshots=false;}
 }
 public NativeResult place(Proposal p){
   if(began||before==null||!permission()||!precondition.getAsBoolean()||!geometry()||!originalInput()||
     !level.getBlockState(pos).equals(original)||!level.getBlockState(pos.below()).equals(support)||
     level.captureBlockSnapshots||level.restoringBlockSnapshots||!level.capturedBlockSnapshots.isEmpty())
     return result(NativeStatus.NOT_SUBMITTED,"STALE_BEFORE_MUTATION");
   began=true;
   var placed=Blocks.CRAFTING_TABLE.defaultBlockState();
   if(!placed.canSurvive(level,pos))return result(NativeStatus.NOT_SUBMITTED,"SUPPORT_INVALID");
   BlockSnapshot snapshot=null;boolean debitStarted=false,accepted;int captures=0;
   try{
     // NeoForge captures the actual pre-state and defers notifications.
     level.captureBlockSnapshots=true;
     try{accepted=level.setBlock(pos,placed,Block.UPDATE_ALL);}
     finally{
       level.captureBlockSnapshots=false;
       captures=level.capturedBlockSnapshots.size();
       var matching=level.capturedBlockSnapshots.stream().filter(candidate->candidate.getPos().equals(pos)).toList();
       if(matching.size()==1&&matching.get(0).getState().equals(original))snapshot=matching.get(0);
       // This operation acquired an empty capture buffer on the owner thread.
       level.capturedBlockSnapshots.clear();
     }
     if(!accepted&&snapshot==null&&level.getBlockState(pos).equals(original)&&originalInput())return result(NativeStatus.REJECTED,"NATIVE_SET_BLOCK_REJECTED");
     if(!accepted||captures!=1||snapshot==null||!provisional(placed)){
       if(snapshot!=null)rollback(snapshot,placed);
       return result(NativeStatus.UNKNOWN,"UNEXPECTED_NATIVE_CAPTURE_"+captures);
     }
     boolean cancelled=EventHooks.onBlockPlace(actor,snapshot,Direction.UP);
     // Event listeners may synchronously change authority, support, target or inventory.
     if(cancelled||!permission()||!geometry()||!level.getBlockState(pos.below()).equals(support)||!provisional(placed)||!originalInput()){
       boolean restored=rollback(snapshot,placed);
       return restored&&originalInput()?result(NativeStatus.REJECTED,cancelled?"ENTITY_PLACE_CANCELLED":"REVALIDATION_DENIED"):
         result(NativeStatus.UNKNOWN,"REVALIDATION_OR_ROLLBACK_UNKNOWN");
     }
     debitStarted=true;actor.inventory().commit(staged);
     if(!StorageExecution.same(staged,actor.inventory().stage()))return result(NativeStatus.UNKNOWN,"INVENTORY_DEBIT_UNKNOWN");
     placed.onPlace(level,pos,original,false);
     level.markAndNotifyBlock(pos,level.getChunkAt(pos),original,placed,Block.UPDATE_ALL,512);
     return provisional(placed)&&StorageExecution.same(staged,actor.inventory().stage())?
       result(NativeStatus.APPLIED,"ACTOR_ENTITY_PLACE_OBSERVED"):result(NativeStatus.UNKNOWN,"POST_NOTIFICATION_EFFECT_UNKNOWN");
   }catch(RuntimeException ex){
     if(!debitStarted&&snapshot!=null)try{rollback(snapshot,placed);}catch(RuntimeException ignored){}
     return result(NativeStatus.UNKNOWN,"NATIVE_EXCEPTION_"+ex.getClass().getSimpleName());
   }
 }
 public Optional<Observation> observeEffect(){
   // Only the exact affected site and actor inventory, for reconciliation of the
   // operation just admitted. No planning scan or new command after revocation.
   if(!level.getServer().isSameThread()||!loaded()||actor.level()!=level||level.getEntity(actor.getUUID())!=actor)return Optional.empty();
   return Optional.of(observation(actor.inventory().stage()));
 }
}
