package skylyn.minecraft.host;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import skylyn.minecraft.core.*;
import java.util.*;
import static skylyn.minecraft.core.RecoveryRecord.*;

/** NBT fields carry historical identity and audit hints only. Unknown schema fails closed. */
final class RecoveryNbt {
 private static final String MARK="SkyLynRecoveryFacility";
 static WorldMemory.Pos pos(BlockPos p){return new WorldMemory.Pos(p.getX(),p.getY(),p.getZ());}
 static BlockPos block(WorldMemory.Pos p){return new BlockPos(p.x(),p.y(),p.z());}
 private static void pos(CompoundTag t,String key,WorldMemory.Pos p){t.putLong(key,block(p).asLong());}
 private static WorldMemory.Pos pos(CompoundTag t,String key){if(!t.contains(key,4))throw new IllegalArgumentException("position");return pos(BlockPos.of(t.getLong(key)));}
 static CompoundTag identity(Identity i){
  var t=new CompoundTag();t.putInt("v",2);t.putInt("radius",i.radius());t.putUUID("actor",i.actor());t.putUUID("sponsor",i.sponsor());t.putUUID("group",i.group());
  t.putString("dimension",i.dimension());t.putString("profile",i.profile().name());pos(t,"home",i.home());pos(t,"anchor",i.anchor());return t;
 }
 static Identity identity(CompoundTag t){
  try{if(t.getInt("v")!=1&&t.getInt("v")!=2)return null;return new Identity(t.getUUID("actor"),t.getUUID("sponsor"),t.getUUID("group"),t.getString("dimension"),DelegationProfile.valueOf(t.getString("profile")),pos(t,"home"),pos(t,"anchor"),t.getInt("v")==1?24:t.getInt("radius"));}
  catch(RuntimeException ex){return null;}
 }
 static CompoundTag checkpoint(Checkpoint c){
  var t=new CompoundTag();t.putInt("v",1);t.putString("mission",c.mission());t.putString("task",c.task());t.putString("phase",c.phase());t.putString("item",c.item());
  t.putInt("count",c.observedCount());t.putInt("cargo",c.expectedCargo());t.putString("state",c.cargo().name());t.putLong("tick",c.observedAt());
  if(c.heatBatch()!=null)t.putUUID("heat",c.heatBatch());return t;
 }
 static Checkpoint checkpoint(CompoundTag t){
  try{if(t.getInt("v")!=1||!t.contains("count",3)||!t.contains("cargo",3)||!t.contains("tick",4))return null;
   return new Checkpoint(t.getString("mission"),t.getString("task"),t.getString("phase"),t.getString("item"),t.getInt("count"),t.getInt("cargo"),CargoState.valueOf(t.getString("state")),t.hasUUID("heat")?t.getUUID("heat"):null,t.getLong("tick"));
  }catch(RuntimeException ex){return null;}
 }
 static void mark(BlockEntity be,Facility f){
  var t=new CompoundTag();t.putInt("v",1);t.putUUID("group",f.group());t.putUUID("sponsor",f.sponsor());t.putUUID("token",f.token());t.putString("dimension",f.dimension());t.putString("role",f.role());pos(t,"pos",f.pos());
  be.getPersistentData().put(MARK,t);be.setChanged();
 }
 static Facility marker(BlockEntity be){
  if(be==null||be.isRemoved())return null;
  try{var t=be.getPersistentData().getCompound(MARK);if(t.getInt("v")!=1)return null;
   return new Facility(t.getUUID("group"),t.getUUID("sponsor"),t.getUUID("token"),t.getString("dimension"),pos(t,"pos"),t.getString("role"));
  }catch(RuntimeException ex){return null;}
 }
}
