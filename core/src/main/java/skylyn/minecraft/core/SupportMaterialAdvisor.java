package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 advice only: exact plain vanilla cheap-material subset, costs and cleanup.
 * Availability is a caller-supplied actual stock minus protected retention, not a grant. */
public final class SupportMaterialAdvisor {
 public static final String DIRT="minecraft:dirt", COBBLE="minecraft:cobblestone";
 public enum Status { READY, NO_GEOMETRIC_PLAN, MATERIAL_SHORTAGE }
 public record Stock(String item,int held,int retained,boolean recoverable){
   public Stock{Objects.requireNonNull(item);if(held<0||retained<0)throw new IllegalArgumentException();}
   public int available(){return Math.max(0,held-retained);}
 }
 public record Candidate(String item,VerticalAccessAdvisor.Plan plan,int held,int retained,int debit,int cleanupBlocks,int preferenceCost){
   public CapabilityRegistry.Descriptor descriptor(){return new CapabilityRegistry.Descriptor("reach.temporary_column",item+"@"+plan.base(),
       Map.of(item,debit),Map.of("interaction_range_candidate",1),Set.of("temporary_terrain_authority","observed_clearance","actual_reach","verified_descent"),
       debit*2,cleanupBlocks);}
 }
 public record Advice(Status status,int required,List<Candidate> candidates,Map<String,Integer> missing){
   public Advice{candidates=List.copyOf(candidates);missing=Map.copyOf(missing);}
 }
 public static boolean supported(String item){return DIRT.equals(item)||COBBLE.equals(item);}
 public static Advice advise(Optional<VerticalAccessAdvisor.Plan> geometry,Collection<Stock> stock){
   if(geometry.isEmpty()||geometry.get().supports().isEmpty()||geometry.get().supports().size()>VerticalAccessAdvisor.MAX_COLUMN)return new Advice(Status.NO_GEOMETRIC_PLAN,0,List.of(),Map.of());
   var plan=geometry.get();int need=plan.supports().size();
   var out=new ArrayList<Candidate>();var missing=new LinkedHashMap<String,Integer>();var seen=new HashSet<String>();
   for(var s:stock){
     if(!supported(s.item())||!s.recoverable())continue;
     if(!seen.add(s.item()))throw new IllegalArgumentException("aggregate stock by item");
     int free=s.available();
     if(free<need){missing.put(s.item(),(int)Math.min(Integer.MAX_VALUE,(long)need+s.retained()-s.held()));continue;}
     out.add(new Candidate(s.item(),plan,s.held(),s.retained(),need,need,DIRT.equals(s.item())?need:need*4));
   }
   return new Advice(out.isEmpty()?Status.MATERIAL_SHORTAGE:Status.READY,need,out,missing);
 }
}
