package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Stateful L0 work tool. Observed removal is not a loot receipt or authorization. */
public final class ResourceProcessAdvisor {
 private final Cell origin;private final String item;private final int limit;
 private final Set<Cell> removed=new LinkedHashSet<>(),attempted=new LinkedHashSet<>();
 public ResourceProcessAdvisor(Cell origin,String item,int limit){
   this.origin=Objects.requireNonNull(origin);this.item=Objects.requireNonNull(item);
   if(limit<1||limit>8)throw new IllegalArgumentException();this.limit=limit;
 }
 public String item(){return item;}
 public int removedCount(){return removed.size();}
 public static int batchLimit(String item,int demand){
   if(item.equals("minecraft:cobblestone")||item.equals("minecraft:cobbled_deepslate"))return Math.max(1,Math.min(3,demand));
   return 6;
 }
 public boolean attempt(Cell p){
   if(attempted.size()>=12||removed.size()>=limit||!within(p))return false;
   if(removed.isEmpty()? !p.equals(origin):removed.stream().noneMatch(q->
     Math.abs((long)p.x()-q.x())<=1&&Math.abs((long)p.y()-q.y())<=1&&Math.abs((long)p.z()-q.z())<=1))return false;
   return attempted.add(p);
 }
 public boolean observedRemoval(Cell p){
   if(!within(p)||removed.size()>=limit||!attempted.contains(p))return false;
   return removed.add(p);
 }
 private boolean within(Cell p){
   return Math.abs((long)p.x()-origin.x())<=2&&Math.abs((long)p.z()-origin.z())<=2&&Math.abs((long)p.y()-origin.y())<=6;
 }
 public List<Cell> candidates(){
   if(removed.size()>=limit||attempted.size()>=12)return List.of();
   var out=new LinkedHashSet<Cell>();
   for(var last:removed)for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
     var p=last.offset(dx,dy,dz);
     if(within(p)&&!attempted.contains(p))out.add(p);
   }
   return out.stream().sorted(Comparator.comparingInt(Cell::y).reversed().thenComparingInt(p->Math.abs(p.x()-origin.x())+Math.abs(p.z()-origin.z())).thenComparingInt(Cell::x).thenComparingInt(Cell::z)).limit(48).toList();
 }
}
