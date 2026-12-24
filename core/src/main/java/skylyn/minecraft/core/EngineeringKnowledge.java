package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 descriptive engineering rules. No native objects, authority or executable handles.
 * Every condition supplied by a caller is evidence, never inferred from an unknown block. */
public final class EngineeringKnowledge {
 private EngineeringKnowledge(){}
 public enum Surface { UNKNOWN, AIR, SOIL, NATURAL_LEAVES, ROCK, OTHER }
 public enum Need { CLEAR, EXCAVATE, SUPPORT, ILLUMINATE, VERIFY, STOP }
 public record Mechanism(ConditionSolver.Mechanism rule,String nativePort,Set<String> risks){
   public Mechanism{Objects.requireNonNull(rule);Objects.requireNonNull(nativePort);risks=Set.copyOf(risks);}
 }
 private static Mechanism mechanism(String id,String port,Map<String,Integer> input,Set<String> pre,Set<String> effects,Set<String> invalidates,String... risks){
   return new Mechanism(new ConditionSolver.Mechanism(id,input,Map.of(),pre,effects,invalidates),port,Set.of(risks));
 }
 private static final List<Mechanism> CATALOG=List.of(
     mechanism("clear_soil","native_excavation",Map.of(),Set.of("observed_soil","safe_cut","reachable"),Set.of("clear_cell"),Set.of("observed_soil"),"floor_loss","fluid"),
     mechanism("clear_leaves","native_clearance",Map.of(),Set.of("observed_natural_leaves","safe_cut","reachable"),Set.of("clear_cell"),Set.of("observed_natural_leaves"),"obstruction"),
     mechanism("excavate_rock","native_excavation",Map.of(),Set.of("observed_rock","safe_cut","reachable","rock_tool"),Set.of("clear_cell"),Set.of("observed_rock"),"floor_loss","tool_wear"),
     mechanism("place_support","native_placement",Map.of("support_material",1),Set.of("observed_empty_floor","stable_attachment","safe_placement","reachable"),Set.of("supported"),Set.of("observed_empty_floor"),"blocked_route"),
     mechanism("place_light","native_placement",Map.of("torch",1),Set.of("observed_light_site","safe_placement","reachable"),Set.of("lit"),Set.of("observed_light_site"),"blocked_route"),
     mechanism("verify_route","native_navigation_observation",Map.of(),Set.of("clear_cell","supported","lit","observed_return_link"),Set.of("usable_section"),Set.of(),"changed_geometry")
   );
 public static List<Mechanism> catalog(){return CATALOG;}
 public static ConditionSolver.Result solve(Map<String,Integer> stock,Set<String> evidence,Set<String> desired,int nodes,int depth,int limit){
   return ConditionSolver.solve(catalog().stream().map(Mechanism::rule).toList(),Map.of(),desired,stock,evidence,nodes,depth,limit);
 }
 public record CellEvidence(Surface surface,boolean safeCut,boolean reachable,boolean rockTool){
   public CellEvidence{Objects.requireNonNull(surface);}
 }
 /** All already-found one-cell alternatives; incomplete evidence cannot authorize a cut. */
 public static List<Need> clear(CellEvidence e){
   if(e.surface()==Surface.UNKNOWN)return List.of(Need.VERIFY);
   if(e.surface()==Surface.AIR)return List.of();
   if(e.surface()==Surface.OTHER||!e.safeCut())return List.of(Need.STOP);
   if(!e.reachable())return List.of(Need.VERIFY);
   String id=switch(e.surface()){case SOIL->"clear_soil";case NATURAL_LEAVES->"clear_leaves";case ROCK->"excavate_rock";default->"";};
   var evidence=cellConditions(e);
   return CATALOG.stream().filter(m->m.rule().id().equals(id)&&evidence.containsAll(m.rule().requires())).findFirst()
     .map(m->List.of(e.surface()==Surface.ROCK?Need.EXCAVATE:Need.CLEAR)).orElse(List.of(Need.STOP));
 }
 public static Set<String> cellConditions(CellEvidence e){
   var evidence=new HashSet<String>();
   if(e.safeCut())evidence.add("safe_cut");
   if(e.reachable())evidence.add("reachable");
   if(e.rockTool())evidence.add("rock_tool");
   evidence.add(switch(e.surface()){case SOIL->"observed_soil";case NATURAL_LEAVES->"observed_natural_leaves";case ROCK->"observed_rock";case AIR->"clear_cell";default->"unknown";});
   return Set.copyOf(evidence);
 }
 public static ConditionSolver.Result clearancePlan(CellEvidence e){
   return solve(Map.of(),cellConditions(e),Set.of("clear_cell"),16,1,4);
 }
 public enum RouteState { USABLE_GEOMETRY, UNKNOWN, BLOCKED }
 public record RouteCheck(RouteState state,Set<Cell> missing,Set<Cell> blocked){
   public RouteCheck{missing=Set.copyOf(missing);blocked=Set.copyOf(blocked);}
 }
 /** A stair's upper headroom must remain clear during the one-block climb.
  * A true geometry audit is NOT an actual traversal receipt. */
 public static Set<Cell> returnClearance(List<Cell> stands){
   var cells=new LinkedHashSet<Cell>();
   for(var p:stands){cells.add(p);cells.add(p.offset(0,1,0));}
   for(int i=1;i<stands.size();i++){
     var a=stands.get(i-1);var b=stands.get(i);
     if(a.y()!=b.y()){var lower=a.y()<b.y()?a:b;cells.add(lower.offset(0,2,0));}
   }
   return Set.copyOf(cells);
 }
 public static RouteCheck route(List<Cell> stands,Map<Cell,Boolean> bodyClear,Map<Cell,Boolean> supported){
   if(stands.isEmpty())return new RouteCheck(RouteState.UNKNOWN,Set.of(),Set.of());
   var missing=new HashSet<Cell>();var blocked=new HashSet<Cell>();
   for(int i=1;i<stands.size();i++){
     var a=stands.get(i-1);var b=stands.get(i);
     if(Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z())!=1||Math.abs((long)a.y()-b.y())>1)blocked.add(b);
   }
   for(var p:returnClearance(stands))check(p,bodyClear,missing,blocked);
   for(var p:stands)check(p.offset(0,-1,0),supported,missing,blocked);
   return new RouteCheck(!blocked.isEmpty()?RouteState.BLOCKED:!missing.isEmpty()?RouteState.UNKNOWN:RouteState.USABLE_GEOMETRY,missing,blocked);
 }
 private static void check(Cell p,Map<Cell,Boolean> evidence,Set<Cell> missing,Set<Cell> blocked){
   var v=evidence.get(p);if(v==null)missing.add(p);else if(!v)blocked.add(p);
 }
}
