package skylyn.minecraft.host;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import static skylyn.minecraft.core.PlacementInteraction.*;

/** One restricted native Actor single-block mutation. Callers own logical authority,
 * observations, affected-cell constraints and effect attribution. No player proxy. */
final class RestrictedActorPlacement {
 private final SkyLynMod.Actor actor;
 private final ServerLevel level;
 private final BlockPos pos;
 private final BlockState original,support,placed;
 private final SimpleContainer before,staged;
 private final BooleanSupplier loaded,permission,precondition,geometry;
 private boolean began;
 private static final ThreadLocal<Boolean> IN_FLIGHT=ThreadLocal.withInitial(()->false);
 RestrictedActorPlacement(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,BlockState placed,BlockState original,BlockState support,
    SimpleContainer before,SimpleContainer staged,BooleanSupplier loaded,BooleanSupplier permission,BooleanSupplier precondition,BooleanSupplier geometry){
   this.actor=actor;this.level=level;this.pos=pos.immutable();this.placed=placed;this.original=original;this.support=support;
   this.before=before;this.staged=staged;this.loaded=loaded;this.permission=permission;this.precondition=precondition;this.geometry=geometry;
 }
 private static NativeResult result(NativeStatus state,String reason){return new NativeResult(state,reason);}
 private boolean originalInput(){return StorageExecution.same(before,actor.inventory().stage());}
 private boolean provisional(BlockState state){return loaded.getAsBoolean()&&level.getBlockState(pos).equals(state)&&level.getBlockEntity(pos)==null;}
 /** Roll back only the exact provisional block owned by this operation. Never overwrite a changed external target. */
 private boolean rollback(BlockSnapshot snapshot,BlockState placed){
   if(snapshot==null||!provisional(placed)||level.captureBlockSnapshots||level.restoringBlockSnapshots||!level.capturedBlockSnapshots.isEmpty())return false;
   level.restoringBlockSnapshots=true;
   try{return snapshot.restore(snapshot.getFlags()|Block.UPDATE_CLIENTS)&&level.getBlockState(pos).equals(original);}
   finally{level.restoringBlockSnapshots=false;}
 }
 NativeResult place(){
   if(IN_FLIGHT.get())return result(NativeStatus.NOT_SUBMITTED,"REENTRANT_NATIVE_PLACEMENT");
   IN_FLIGHT.set(true);
   try{return execute();}finally{IN_FLIGHT.remove();}
 }
 private NativeResult execute(){
   if(began||before==null||!permission.getAsBoolean()||!precondition.getAsBoolean()||!geometry.getAsBoolean()||!originalInput()||
     !level.getBlockState(pos).equals(original)||!level.getBlockState(pos.below()).equals(support)||
     level.captureBlockSnapshots||level.restoringBlockSnapshots||!level.capturedBlockSnapshots.isEmpty())
     return result(NativeStatus.NOT_SUBMITTED,"STALE_BEFORE_MUTATION");
   began=true;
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
     if(cancelled||!permission.getAsBoolean()||!geometry.getAsBoolean()||!level.getBlockState(pos.below()).equals(support)||!provisional(placed)||!originalInput()){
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
}
