package skylyn.minecraft.core;
import java.util.*;
/** L3 bounded exploration between physical dependency effects. An arrived
 * waypoint, a fresh sighting, or a different lead is not a physical effect.
 * No blind replay of a waypoint and no infinite renewal by switching leads. */
public final class LeadContinuity {
 private UUID mission;
 private final Map<String,Set<String>> legs=new HashMap<>();
 private final Set<String> retired=new HashSet<>();
 private String active;
 public void reset(){mission=null;legs.clear();retired.clear();active=null;}
 private void sync(UUID id){if(!Objects.equals(mission,id)){reset();mission=id;}}
 public boolean allowed(UUID id,String lead,String waypoint,boolean resource){
   if(!Objects.equals(mission,id))return true;
   var seen=legs.get(lead);
   return !retired.contains(lead)&&(seen!=null||legs.size()<(resource?3:12))
     &&(seen==null||seen.size()<(resource?6:12)&&!seen.contains(waypoint));
 }
 /** Only record a successfully admitted execution, not a proposed offer. */
 public boolean begin(UUID id,String lead,String waypoint,boolean resource){
   Objects.requireNonNull(id);sync(id);
   if(!allowed(id,lead,waypoint,resource))return false;
   if(active!=null&&!active.equals(lead))retired.add(active);
   active=lead;legs.computeIfAbsent(lead,k->new HashSet<>()).add(waypoint);return true;
 }
 public void effect(UUID id){sync(id);legs.clear();retired.clear();active=null;}
 public Optional<String> active(UUID id){return Objects.equals(id,mission)?Optional.ofNullable(active):Optional.empty();}
 /** No admissible leg is available in the current observed candidate set.
  * Once switched away from a lead, no return until physical progress. */
 public int distinct(UUID id){return Objects.equals(id,mission)?legs.size():0;}
}
