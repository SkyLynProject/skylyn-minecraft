package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Shared bounded backoff for failed routes, separate from sampled map evidence. */
public final class SurveyRetryMemory {
 private record Failure(int count,long last,long until){}
 private final Map<Cell,Failure> failures=new LinkedHashMap<>();
 public boolean allowed(Cell waypoint,long now){
  var f=failures.get(ObservedWorldMap.surveySector(waypoint));
  return f==null||now>=f.until();
 }
 public void failed(Cell waypoint,long now){
  if(now<0)return;
  var sector=ObservedWorldMap.surveySector(waypoint);
  var old=failures.get(sector);
  // Multiple members failing in one window do not amplify the penalty.
  if(old!=null&&now<old.until())return;
  int count=old==null||now-old.last()>=2400?1:Math.min(4,old.count()+1);
  long delay=Math.min(1200,200L<<(count-1));
  failures.remove(sector);failures.put(sector,new Failure(count,now,now>Long.MAX_VALUE-delay?Long.MAX_VALUE:now+delay));
  while(failures.size()>512)failures.remove(failures.keySet().iterator().next());
 }
 /** Only a completed native survey sample clears the route failure history. */
 public void sampled(Cell waypoint){failures.remove(ObservedWorldMap.surveySector(waypoint));}
}
