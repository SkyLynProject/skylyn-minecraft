package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 finite geometry/route advice. Candidate is not an admitted path or proof of arrival.
 * Registered providers return all results within their stated input scope. */
public final class ReachAdvisor {
 public static final String EXACT="reach.exact_stand", DIRECT="reach.interaction_station", HISTORY="reach.recorded_leg",
    LOCAL="reach.local_progress", SUPPORT_BASE="reach.support_base", PLACEMENT="reach.placement_pose";
 public record Query(Cell from,Cell target,double eyeHeight,double reach,Set<Cell> excluded,List<Cell> evidence){
   public Query{Objects.requireNonNull(from);Objects.requireNonNull(target);excluded=Set.copyOf(excluded);evidence=List.copyOf(evidence);
     if(evidence.size()>128)throw new IllegalArgumentException("bounded waypoint evidence");}
 }
 public record Candidate(String mechanism,Cell station,Cell target,double travelCost,boolean finalInteractionCandidate,Set<String> requiredChecks){
   public Candidate{requiredChecks=Set.copyOf(requiredChecks);}
   public CapabilityRegistry.Descriptor descriptor(){
     return new CapabilityRegistry.Descriptor(mechanism,station.x()+":"+station.y()+":"+station.z(),Map.of(),
       Map.of(mechanism.equals(EXACT)?"exact_stand_candidate":finalInteractionCandidate?"interaction_range_candidate":"approach_waypoint_candidate",1),requiredChecks,
       Math.max(1,(int)Math.ceil(travelCost)),0);
   }
 }
 private record Provider(String id) implements CapabilityRegistry.AdviceModule<Query,Candidate>{
   public List<Candidate> query(Query q){
     if(!Double.isFinite(q.eyeHeight())||q.eyeHeight()<=0||q.eyeHeight()>3||!Double.isFinite(q.reach())||q.reach()<=0||q.reach()>5)return List.of();
     List<Cell> stations=switch(id){
       case EXACT -> List.of(q.target());
       // Evidence contains other reserved effect cells for this mechanism;
       // for recorded/local mechanisms it contains observed waypoints.
       case PLACEMENT -> InteractionPoseAdvisor.poses(q.target(),q.eyeHeight(),q.reach(),Set.copyOf(q.evidence()));
       case DIRECT -> ApproachAdvisor.stations(q.from(),q.target(),q.eyeHeight(),q.reach(),q.excluded());
       case SUPPORT_BASE -> VerticalAccessAdvisor.bases(q.from(),q.target(),q.eyeHeight(),q.reach());
       case HISTORY,LOCAL -> q.evidence();
       default -> List.of();
     };
     var out=new ArrayList<Candidate>();
     for(var p:new LinkedHashSet<>(stations)){
       if(!id.equals(EXACT)&&p.equals(q.from())||q.excluded().contains(p))continue;
       if(id.equals(LOCAL)&&distance(p,q.target())>=distance(q.from(),q.target()))continue;
       double cost=distance(q.from(),p);
       var checks=new HashSet<>(Set.of("observed_stand","current_scope","live_route","unoccupied"));
       if(id.equals(DIRECT)||id.equals(PLACEMENT))checks.add("actual_interaction_reach");
       if(id.equals(PLACEMENT))checks.addAll(Set.of("body_clear_of_effect","actual_empty_effect_cell","native_placement_admission"));
       if(id.equals(SUPPORT_BASE))checks.addAll(Set.of("temporary_terrain_authority","material_budget","clear_column","return_route"));
       out.add(new Candidate(id,p,q.target(),cost,id.equals(DIRECT)||id.equals(PLACEMENT),checks));
     }
     return List.copyOf(out);
   }
 }
 private static final CapabilityRegistry.AdviceCatalog<Query,Candidate> CATALOG=new CapabilityRegistry.AdviceCatalog<>(
   List.of(new Provider(EXACT),new Provider(DIRECT),new Provider(HISTORY),new Provider(LOCAL),new Provider(SUPPORT_BASE),new Provider(PLACEMENT)));
 public static Set<String> mechanisms(){return CATALOG.mechanisms();}
 public static Optional<List<Candidate>> query(String mechanism,Query q){return CATALOG.query(mechanism,q);}
 public static double distance(Cell a,Cell b){
   return Math.sqrt(Math.pow((double)a.x()-b.x(),2)+Math.pow((double)a.y()-b.y(),2)+Math.pow((double)a.z()-b.z(),2));
 }
}
