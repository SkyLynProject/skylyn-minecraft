package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class BaseSiteAdvisor {
 private BaseSiteAdvisor(){}
 public record Site(Cell cell,int clearNeighbors,double spawnDistance,boolean waterNearby,boolean safe){}
 public static Optional<Site> select(Collection<Site> sites){
   return sites.stream().filter(s->s.safe()&&s.clearNeighbors()>=2&&Double.isFinite(s.spawnDistance())&&s.spawnDistance()>=0)
     .max(Comparator.comparingDouble((Site s)->s.clearNeighbors()*4+(s.waterNearby()?6:0)-s.spawnDistance()*.5)
       .thenComparingInt(s->-s.cell().x()).thenComparingInt(s->-s.cell().z()).thenComparingInt(s->-s.cell().y()));
 }
 public static boolean inDistrict(Cell base,Cell site,int radius){
   long x=(long)base.x()-site.x(),z=(long)base.z()-site.z(),y=(long)base.y()-site.y();
   return Math.abs(x)<=radius&&Math.abs(z)<=radius&&x*x+z*z<=(long)radius*radius&&Math.abs(y)<=3;
 }
}
