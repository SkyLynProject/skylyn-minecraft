package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 shared historical resource leads. A hint authorizes no mutation. */
public final class ExpeditionHints {
 public record Hint(Cell target,Cell observer,String kind,long tick){}
 private final Map<Cell,Hint> hints=new LinkedHashMap<>();
 public void observe(Cell target,Cell observer,String kind,long tick){
   if(!Set.of("materials","minerals","iron","food","seed").contains(kind)||tick<0)return;
   hints.remove(target);hints.put(target,new Hint(target,observer,kind,tick));
   while(hints.values().stream().filter(h->h.kind().equals(kind)).count()>128){var it=hints.entrySet().iterator();while(it.hasNext())if(it.next().getValue().kind().equals(kind)){it.remove();break;}}
 }
 public void invalidate(Cell target){hints.remove(target);}
 public Optional<Hint> at(Cell target,long now){var h=hints.get(target);return h!=null&&now>=h.tick()&&now-h.tick()<=2400?Optional.of(h):Optional.empty();}
 public List<Hint> remote(Cell from,String kind,long now,Predicate<Cell> scope){
   return rank(from,kind,now,scope,false);
 }
 /** A nearby target can still be on the other side of terrain. When the
  * caller has no admitted local action, allow a distinct historic stand as
  * a bounded lead. No native reach or material availability is presumed. */
 public List<Hint> approachable(Cell from,String kind,long now,Predicate<Cell> scope){
   return rank(from,kind,now,scope,true);
 }
 public static boolean needsApproach(Cell from,Hint hint){
   return distance2(from,hint.target())>36||distance2(from,hint.observer())>4;
 }
 private List<Hint> rank(Cell from,String kind,long now,Predicate<Cell> scope,boolean includeNear){
   var ranked=hints.values().stream().filter(h->at(h.target(),now).isPresent()&&(h.kind().equals(kind)||kind.equals("minerals")&&h.kind().equals("iron"))&&scope.test(h.target())&&scope.test(h.observer())&&(includeNear?needsApproach(from,h):distance2(from,h.target())>36))
       .sorted(Comparator.comparingDouble((Hint h)->approachCost(from,h.observer())+0.5*approachCost(h.observer(),h.target()))
       .thenComparing(Comparator.comparingLong(Hint::tick).reversed())).toList();
   var result=new ArrayList<Hint>();var sectors=new HashSet<Cell>();
   for(var h:ranked){var t=h.target();if(sectors.add(new Cell(Math.floorDiv(t.x(),4),Math.floorDiv(t.y(),4),Math.floorDiv(t.z(),4)))){result.add(h);if(result.size()==8)break;}}
   return List.copyOf(result);
 }
 /** A known observer's pose can be useful even when a terrain detour does
  * not decrease the straight-line distance to the resource. This is only
  * a candidate hint; the caller proves native stand, visibility and route. */
 public static boolean observerProgress(Cell from,Cell next,Hint hint){
   return distance2(from,hint.observer())>4&&approachCost(next,hint.observer())+0.5<approachCost(from,hint.observer());
 }
 /** Conservative geometric proxy; the host must still prove each local leg.
  * Elevation is weighted, not assumed traversable or converted to CPU cost. */
 public static double approachCost(Cell from,Cell to){
   return Math.sqrt(distance2(from,to))+0.75*Math.abs((long)from.y()-to.y());
 }
 public static double distance2(Cell a,Cell b){double x=(double)a.x()-b.x(),y=(double)a.y()-b.y(),z=(double)a.z()-b.z();return x*x+y*y+z*z;}
}
