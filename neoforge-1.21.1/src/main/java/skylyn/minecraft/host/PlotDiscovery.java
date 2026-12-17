package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.*;
final class PlotDiscovery {
 record Grant(Knowledge.Scope scope,PlotAdvisor.Region region,String expected,String seed,long expires){}
 static PlotAdvisor.Cell cell(BlockPos p){return new PlotAdvisor.Cell(p.getX(),p.getY(),p.getZ());}
 static BlockPos pos(PlotAdvisor.Cell p){return new BlockPos(p.x(),p.y(),p.z());}
 static List<BlockPos> discover(SkyLynMod.Actor a,ServerLevel l,Grant g,long now,int limit){
  if(now>g.expires()||!g.scope().observer().equals(a.getUUID())||!g.scope().world().equals(l.dimension().location().toString()))return List.of();
  var candidates=new ArrayList<PlotAdvisor.Candidate>();
  var center=a.blockPosition();
  // 7^3 bounded local cells, never loads chunks, never reads loot.
  for(int dx=-3;dx<=3;dx++)for(int dy=-3;dy<=3;dy++)for(int dz=-3;dz<=3;dz++){
   var p=center.offset(dx,dy,dz);var cell=cell(p);
   if(!g.region().contains(cell)||!l.hasChunkAt(p)||a.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p))>9)continue;
   if(!CropSource.visibleMature(a,l,p)||!CropSource.renewalSupported(l.getBlockState(p),g.seed()))continue;
   candidates.add(new PlotAdvisor.Candidate(cell,true,false,true,true,a.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p))));
  }
  return PlotAdvisor.rank(g.region(),candidates,limit).stream().map(PlotDiscovery::pos).toList();
 }
}
