package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 placement geometry. An effect cell is not a movement destination.
 * Candidates describe potential stances only: native collision, visibility,
 * scope, protection, movement, item and effect admission remain host checks. */
public final class InteractionPoseAdvisor {
 private InteractionPoseAdvisor(){}
 public static boolean clearOfEffects(Cell stand,Set<Cell> effects){
   return !effects.contains(stand)&&!effects.contains(stand.offset(0,1,0));
 }
 public static List<Cell> poses(Cell effect,double eyeHeight,double range,Set<Cell> effects){
   var reserved=new HashSet<>(effects);reserved.add(effect);
   return ApproachAdvisor.stations(effect,effect,eyeHeight,range,reserved).stream()
       .filter(p->clearOfEffects(p,reserved))
       // Never stand in the placement column (including on top of a future block).
       .filter(p->p.x()!=effect.x()||p.z()!=effect.z()).toList();
 }
 public static double remaining(Cell from,Collection<Cell> poses){
   return poses.stream().mapToDouble(p->ExpeditionHints.approachCost(from,p)).min().orElse(Double.POSITIVE_INFINITY);
 }
}
