package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Reusable local L0 observation tool. Caller owns its scope and lifetime.
 * Cached terrain is advice only, not permission or a current-world assertion. */
public final class NavigationEvidence {
 public record Sample(boolean clearance,boolean support,boolean hazard,long tick){}
 private final LinkedHashMap<Cell,Sample> cells=new LinkedHashMap<>();
 private final int capacity;private final long ttl;
 public NavigationEvidence(int capacity,long ttl){
   if(capacity<1||ttl<1)throw new IllegalArgumentException();
   this.capacity=capacity;this.ttl=ttl;
 }
 public void observe(Cell c,boolean clearance,boolean support,boolean hazard,long tick){
   Objects.requireNonNull(c);if(tick<0)throw new IllegalArgumentException();
   var old=cells.get(c);if(old!=null&&old.tick()>tick)return;
   cells.remove(c);cells.put(c,new Sample(clearance,support,hazard,tick));
   while(cells.size()>capacity)cells.remove(cells.keySet().iterator().next());
 }
 public void prune(long now){cells.values().removeIf(s->s.tick()>now||now-s.tick()>ttl);}
 public int size(){return cells.size();}
 public VoxelTerrain snapshot(long now,Cell center,int radius,Predicate<Cell> admitted,Set<Cell> occupied,List<VoxelTerrain.ThreatSource> threats){
   if(radius<1||radius>64)throw new IllegalArgumentException();
   prune(now);var observed=new HashSet<Cell>();var air=new HashSet<Cell>();var hazards=new HashSet<Cell>();var support=new HashSet<Cell>();
   for(var e:cells.entrySet()){
     var c=e.getKey();var s=e.getValue();
     if(Math.abs((long)c.x()-center.x())>radius||Math.abs((long)c.z()-center.z())>radius||Math.abs((long)c.y()-center.y())>radius||!admitted.test(c))continue;
     observed.add(c);if(s.clearance())air.add(c);if(s.hazard())hazards.add(c);if(s.support()&&!s.clearance())support.add(c);
   }
   var stand=new HashSet<Cell>();
   for(var c:air)if(air.contains(c.offset(0,1,0))&&support.contains(c.offset(0,-1,0))&&!occupied.contains(c))stand.add(c);
   return new VoxelTerrain(air,stand,observed,hazards,threats);
 }
}
