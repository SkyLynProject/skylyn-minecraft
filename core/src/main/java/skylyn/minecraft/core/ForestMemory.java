package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Short-lived observed natural-log evidence, plus confirmed stump renewal opportunities.
 * Neither historical evidence nor a planting opportunity grants land authority. */
public final class ForestMemory {
 private record Log(String item,long until){}
 public record Stump(Cell cell,String sapling,long expires){}
 private final Map<Cell,Log> logs=new LinkedHashMap<>();
 private final Map<Cell,Stump> stumps=new LinkedHashMap<>();
 public record Planting(Cell cell,String sapling,long plantedAt,long expires){}
 private final Map<Cell,Planting> planted=new LinkedHashMap<>();
 public void planted(Cell cell,String sapling,long now){
   if(!pending(cell,sapling,now))return;
   resolved(cell);planted.put(cell,new Planting(cell,sapling,now,now+48000));
   while(planted.size()>64)planted.remove(planted.keySet().iterator().next());
 }
 public List<Planting> plantedSites(long now){
   planted.values().removeIf(p->now>p.expires());return List.copyOf(planted.values());
 }
 public boolean observeRegrowth(Cell cell,String log,long now){
   var p=planted.get(cell);
   if(p==null||now<p.plantedAt()||now>p.expires()||!p.sapling().equals(sapling(log)))return false;
   planted.remove(cell);canopy(cell,log,now);return true;
 }
 public boolean observeLoss(Cell cell,long now){
   var p=planted.get(cell);
   if(p==null||now<p.plantedAt()||now>p.expires())return false;
   planted.remove(cell);return true;
 }
 public void canopy(Cell cell,String item,long now){
   logs.remove(cell);logs.put(cell,new Log(item,now+1200));
   while(logs.size()>512)logs.remove(logs.keySet().iterator().next());
 }
 public boolean known(Cell cell,String item,long now){
   var log=logs.get(cell);return log!=null&&now<=log.until()&&log.item().equals(item);
 }
 public void invalidate(Cell cell){logs.remove(cell);}
 public void removed(Cell cell,String sapling,long now,boolean grounded){
   invalidate(cell);
   if(!grounded||sapling==null)return;
   stumps.remove(cell);stumps.put(cell,new Stump(cell,sapling,now+6000));
   while(stumps.size()>64)stumps.remove(stumps.keySet().iterator().next());
 }
 public List<Stump> opportunities(long now){
   stumps.values().removeIf(s->now>s.expires());return List.copyOf(stumps.values());
 }
 public boolean pending(Cell cell,String sapling,long now){
   var s=stumps.get(cell);return s!=null&&now<=s.expires()&&s.sapling().equals(sapling);
 }
 public void resolved(Cell cell){stumps.remove(cell);}
 public static String sapling(String log){
   return switch(log){
     case "minecraft:oak_log","minecraft:birch_log","minecraft:spruce_log","minecraft:jungle_log","minecraft:acacia_log","minecraft:cherry_log" -> log.replace("_log","_sapling");
     default -> null; // dark oak requires a 2x2 group; mangrove has different placement
   };
 }
}
