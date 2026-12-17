package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.*;
final class MiningAuthority {
 private static final Map<UUID,SpatialAuthority.Grant> grants=new HashMap<>();
 static void clear(){grants.clear();}
 static void revoke(UUID actor){grants.remove(actor);}
 static ObservedStructure.Pos pos(BlockPos p){return new ObservedStructure.Pos(p.getX(),p.getY(),p.getZ());}
 static boolean grant(SkyLynMod.Actor a,ServerLevel l,BlockPos x,BlockPos y){
  if(a.level()!=l||!a.isAlive()||(!grants.containsKey(a.getUUID())&&grants.size()>=128))return false;
  if(Math.abs((long)x.getX()-y.getX())>32||Math.abs((long)x.getY()-y.getY())>32||Math.abs((long)x.getZ()-y.getZ())>32)return false;
  var min=new ObservedStructure.Pos(Math.min(x.getX(),y.getX()),Math.min(x.getY(),y.getY()),Math.min(x.getZ(),y.getZ()));
  var max=new ObservedStructure.Pos(Math.max(x.getX(),y.getX()),Math.max(x.getY(),y.getY()),Math.max(x.getZ(),y.getZ()));
  grants.put(a.getUUID(),new SpatialAuthority.Grant(a.getUUID(),new SpatialProtection.Region(l.dimension().location().toString(),min,max),Set.of(SpatialAuthority.Operation.BREAK),0,l.getGameTime()+1200));
  return true;
 }
 static boolean allowed(SkyLynMod.Actor a,ServerLevel l,BlockPos p){
  var g=grants.get(a.getUUID());
  return SpatialAuthority.evaluate(a.getUUID(),l.dimension().location().toString(),pos(p),SpatialAuthority.Operation.BREAK,0,l.getGameTime(),HumanProtection.protectedAt(l,p),List.of(),g==null?List.of():List.of(g))==SpatialAuthority.Decision.GRANTED;
 }
}
