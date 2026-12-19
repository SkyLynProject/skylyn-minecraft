package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 geometry candidates for reaching a target; never treats them as actual valid stands. */
public final class ApproachAdvisor {
 private ApproachAdvisor(){}
 public static List<Cell> stations(Cell from,Cell target,double eyeHeight,double reach,Set<Cell> excluded){
   if(!Double.isFinite(eyeHeight)||eyeHeight<=0||eyeHeight>3||!Double.isFinite(reach)||reach<=0||reach>5)return List.of();
   int radius=(int)Math.ceil(reach);var out=new ArrayList<Cell>();
   for(int dy=-radius-3;dy<=radius;dy++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
     var p=target.offset(dx,dy,dz);
     if(p.equals(target)||p.equals(from)||excluded.contains(p))continue;
     double vertical=dy+eyeHeight-.5;
     if((double)dx*dx+(double)dz*dz+vertical*vertical<=reach*reach)out.add(p);
   }
   out.sort(Comparator.comparingLong((Cell p)->distance(from,p)).thenComparingLong(p->distance(p,target))
     .thenComparingInt(Cell::x).thenComparingInt(Cell::y).thenComparingInt(Cell::z));
   return List.copyOf(out);
 }
 private static long distance(Cell a,Cell b){return Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z())+2L*Math.abs((long)a.y()-b.y());}
}
