package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 local process tool: maintain related observations, never claim a new target or credit loot. */
public final class ResourceContinuation {
 private UUID mission;private String item;private Cell last;private long expires;
 public void observedRemoval(UUID mission,String item,Cell pos,long now){
   this.mission=Objects.requireNonNull(mission);this.item=Objects.requireNonNull(item);last=Objects.requireNonNull(pos);expires=now+300;
 }
 public boolean related(UUID mission,String item,Cell pos,long now){
   return last!=null&&now<=expires&&Objects.equals(this.mission,mission)&&Objects.equals(this.item,item)
     &&Math.abs((long)pos.x()-last.x())<=2&&Math.abs((long)pos.z()-last.z())<=2&&Math.abs((long)pos.y()-last.y())<=5;
 }
 public List<Cell> probes(UUID mission,long now){
   if(last==null||now>expires||!Objects.equals(this.mission,mission))return List.of();
   var result=new LinkedHashSet<Cell>();
   for(int y=1;y<=5;y++)result.add(last.offset(0,y,0));
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})for(int y=0;y<=2;y++)result.add(last.offset(d[0],y,d[1]));
   result.add(last.offset(0,-1,0));return List.copyOf(result);
 }
 public void clear(){mission=null;item=null;last=null;expires=0;}
}
