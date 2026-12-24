package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Short shared cooldown for failed/no-progress routes, separate from sampled map evidence. */
public final class SurveyRetryMemory {
 private final Map<Cell,Long> until=new LinkedHashMap<>();
 public boolean allowed(Cell waypoint,long now){
  until.entrySet().removeIf(e->e.getValue()<=now);
  return !until.containsKey(ObservedWorldMap.surveySector(waypoint));
 }
 public void failed(Cell waypoint,long now){
  if(now<0)return;
  var sector=ObservedWorldMap.surveySector(waypoint);
  until.remove(sector);until.put(sector,now+200);
  while(until.size()>512)until.remove(until.keySet().iterator().next());
 }
}
