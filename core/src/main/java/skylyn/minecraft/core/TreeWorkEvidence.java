package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Bounded observed vertical work slice. Unknown top is not a complete tree.
 * Caller supplies verified visible state and actual removal receipts. */
public final class TreeWorkEvidence {
 public static final int MAX_STEM=8,MAX_CLEARANCE=4;
 public enum Observation { SAME_LOG, NON_LOG, UNKNOWN }
 private final Cell base;private final Set<Cell> confirmed=new LinkedHashSet<>(),removed=new HashSet<>(),attemptedClearance=new HashSet<>();
 private boolean topObserved;
 public TreeWorkEvidence(Cell base){this.base=Objects.requireNonNull(base);confirmed.add(base);}
 public Cell base(){return base;}
 public Cell next(){return base.offset(0,confirmed.size(),0);}
 public boolean observe(Cell cell,Observation fact){
   if(topObserved||!next().equals(cell)||fact==Observation.UNKNOWN)return false;
   if(fact==Observation.NON_LOG){topObserved=true;return true;}
   if(confirmed.size()>=MAX_STEM)return false;
   return confirmed.add(cell);
 }
 public boolean removed(Cell cell){return confirmed.contains(cell)&&removed.add(cell);}
 public Set<Cell> remaining(){var result=new LinkedHashSet<>(confirmed);result.removeAll(removed);return Collections.unmodifiableSet(result);}
 public Set<Cell> removedCells(){return Set.copyOf(removed);}
 public int observed(){return confirmed.size();}
 public boolean topObserved(){return topObserved;}
 public boolean complete(){return topObserved&&remaining().isEmpty();}
 public boolean canInspect(Cell target){
   return !topObserved&&confirmed.size()<MAX_STEM&&remaining().isEmpty()&&next().equals(target);
 }
 /** A support column directly below a remaining log cannot use the usual
  * side-facing vertical access geometry. Prefer an observed side base first. */
 public boolean preferSideAccess(Cell from,Cell target){
   return confirmed.contains(target)&&!removed.contains(target)&&target.y()>from.y()&&
       from.x()==target.x()&&from.z()==target.z();
 }
 public boolean tryClearance(Cell obstacle,Cell target){
   return confirmed.contains(target)&&!removed.contains(target)&&reserve(obstacle,target);
 }
 public boolean tryInspection(Cell obstacle,Cell target){
   return canInspect(target)&&reserve(obstacle,target);
 }
 private boolean reserve(Cell obstacle,Cell target){
   if(attemptedClearance.size()>=MAX_CLEARANCE||obstacle.equals(target))return false;
   if(Math.abs((long)obstacle.x()-target.x())>2||Math.abs((long)obstacle.z()-target.z())>2||Math.abs((long)obstacle.y()-target.y())>2)return false;
   return attemptedClearance.add(obstacle);
 }
 public int clearanceAttempts(){return attemptedClearance.size();}
}
