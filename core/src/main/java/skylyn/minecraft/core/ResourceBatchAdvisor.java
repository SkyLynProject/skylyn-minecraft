package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Nearby connected candidates for a single supported work process; host must verify every cell. */
public final class ResourceBatchAdvisor {
 private ResourceBatchAdvisor(){}
 public static List<Cell> candidates(Cell last,Cell initial,Set<Cell> attempted,int remaining){
   if(remaining<=0)return List.of();
   var out=new ArrayList<Cell>();
   for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
     if(x==0&&y==0&&z==0)continue;
     var p=last.offset(x,y,z);
     if(Math.abs((long)p.x()-initial.x())>2||Math.abs((long)p.z()-initial.z())>2||Math.abs((long)p.y()-initial.y())>4||attempted.contains(p))continue;
     out.add(p);
   }
   out.sort(Comparator.comparingInt((Cell p)->-p.y()).thenComparingLong(p->Math.abs((long)p.x()-last.x())+Math.abs((long)p.z()-last.z())).thenComparingInt(Cell::x).thenComparingInt(Cell::z));
   return List.copyOf(out);
 }
}
