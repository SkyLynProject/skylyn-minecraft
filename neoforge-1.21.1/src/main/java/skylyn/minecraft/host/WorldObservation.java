package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.*;
/** Diagnostic observation of one directly visible block, not an omniscient scan. */
final class WorldObservation {
 static Optional<ObservationFrame> capture(SkyLynMod.Actor a,BlockPos p){
  if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return Optional.empty();
  var hit=l.clip(new ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,a));
  if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(p))return Optional.empty();
  var state=l.getBlockState(p);
  var properties=new TreeSet<String>();
  properties.add("block:"+BuiltInRegistries.BLOCK.getKey(state.getBlock()));
  state.getTags().forEach(tag->properties.add("tag:"+tag.location()));
  if(state.hasBlockEntity())properties.add("block_entity");
  var cell=new ObservedStructure.Cell(new ObservedStructure.Pos(p.getX(),p.getY(),p.getZ()),properties);
  // Diagnostic scope only: epoch 0 is not an authorization token.
  return Optional.of(new ObservationFrame(new Knowledge.Scope("diagnostic",l.dimension().location().toString(),a.getUUID(),0),l.getGameTime(),List.of(cell),true));
 }
}
