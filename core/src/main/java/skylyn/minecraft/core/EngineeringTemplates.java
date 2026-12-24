package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 professional templates. Geometry does not claim land, observe geology or grant mutation. */
public final class EngineeringTemplates {
 private EngineeringTemplates(){}
 public record Template(String id,Set<String> functions,Set<String> conditions,Set<String> acceptance){
   public Template{functions=Set.copyOf(functions);conditions=Set.copyOf(conditions);acceptance=Set.copyOf(acceptance);}
 }
 public static List<Template> catalog(){
   return List.of(
     new Template("starter_base",Set.of("workshop","storage","access","expansion"),Set.of("connected_stands","legal_site"),Set.of("distinct_slots","service_access")),
     new Template("warehouse_aisle",Set.of("storage","transport"),Set.of("lid_clearance","supported_floor"),Set.of("registered_chests","accessible_aisle")),
     new Template("workshop",Set.of("craft","heat"),Set.of("service_access","supported_floor"),Set.of("native_station","reachable_service")),
     new Template("roofed_shelter",Set.of("weather_cover"),Set.of("clear_volume","materials"),Set.of("roof","walls","open_entry")),
     new Template("stair_mine",Set.of("excavate","return"),Set.of("safe_cut","stable_floor","light"),Set.of("headroom","supported_stands","return_geometry")),
     new Template("level_mine",Set.of("excavate","return"),Set.of("safe_cut","stable_floor","light"),Set.of("headroom","supported_stands","return_geometry")),
     new Template("service_road",Set.of("connect"),Set.of("connected_stands","stable_floor"),Set.of("passable_route","actual_surface")),
     new Template("farm_plot",Set.of("renewable_food"),Set.of("legal_soil","water_or_dry_crop"),Set.of("crop_state","service_access")),
     new Template("lighting",Set.of("illumination"),Set.of("stable_attachment","safe_placement"),Set.of("native_light","clear_route"))
   );
 }
 public record BasePlan(Cell center,int rotation,Map<String,Cell> slots,Map<String,Cell> service,Set<Cell> aisle){
   public BasePlan{slots=Map.copyOf(slots);service=Map.copyOf(service);aisle=Set.copyOf(aisle);}
 }
 private static Cell at(Cell c,int turn,int x,int z){
   return switch(Math.floorMod(turn,4)){case 0->c.offset(x,0,z);case 1->c.offset(-z,0,x);case 2->c.offset(-x,0,-z);default->c.offset(z,0,-x);};
 }
 public record WarehousePlan(Map<String,Cell> slots,Map<String,Cell> service,Set<Cell> aisle,Cell entrance,List<EngineeringProject.Work> shell){
   public WarehousePlan{slots=Map.copyOf(slots);service=Map.copyOf(service);aisle=Set.copyOf(aisle);shell=List.copyOf(shell);}
   public Map<String,Integer> materials(){
     var result=new TreeMap<String,Integer>();result.put("minecraft:chest",slots.size());
     for(var w:shell)result.merge(w.material(),1,Integer::sum);
     return Map.copyOf(result);
   }
 }
 /** Standard four-bay storage wing. A three-block-high interior keeps
  * chest lids and the service aisle clear. Shell is an optional proposal. */
 public static WarehousePlan warehouse(Cell center,int rotation,String material){return warehouse(center,rotation,material,true);}
 private static WarehousePlan warehouse(Cell center,int rotation,String material,boolean enclosure){
   if(!SurvivalEngineering.isShelterMaterial(material))throw new IllegalArgumentException("material");
   var slots=new TreeMap<String,Cell>();var service=new TreeMap<String,Cell>();var aisle=new HashSet<Cell>();
   String[] roles={"food","materials","minerals","general"};
   int[] rows={-2,0,2,4};
   for(int i=0;i<roles.length;i++){slots.put(roles[i],at(center,rotation,-3,rows[i]));service.put(roles[i],at(center,rotation,-2,rows[i]));}
   for(int z=-2;z<=4;z++)aisle.add(at(center,rotation,-2,z));
   var entry=at(center,rotation,-1,0);var shell=new ArrayList<EngineeringProject.Work>();
   if(enclosure)for(int y=0;y<=3;y++)for(int x=-4;x<=-1;x++)for(int z=-3;z<=5;z++){
     boolean wall=x==-4||x==-1||z==-3||z==5;
     if(y<3&&(!wall||x==-1&&z==0&&y<2))continue;
     var c=at(center,rotation,x,z).offset(0,y,0);
     shell.add(new EngineeringProject.Work(c,"minecraft:air",material,material));
   }
   return new WarehousePlan(slots,service,aisle,entry,shell);
 }
 public static List<BasePlan> bases(Cell center){
   var plans=new ArrayList<BasePlan>();
   for(int r=0;r<4;r++){
     var slots=new TreeMap<String,Cell>();var service=new TreeMap<String,Cell>();var aisle=new HashSet<Cell>();
     slots.put("table",at(center,r,3,0));slots.put("furnace",at(center,r,3,2));
     service.put("table",at(center,r,2,0));service.put("furnace",at(center,r,2,2));
     var storage=warehouse(center,r,"minecraft:cobblestone",false);
     slots.putAll(storage.slots());service.putAll(storage.service());aisle.addAll(storage.aisle());
     for(int z=0;z<=2;z++)aisle.add(at(center,r,2,z));
     for(int x=-2;x<=2;x++)aisle.add(at(center,r,x,0));
     plans.add(new BasePlan(center,r,slots,service,aisle));
   }
   return List.copyOf(plans);
 }
 /** Return every fitting rotation, sorted by actually observed slot/service coverage.
  * An incomplete template is a preference, not a proof of a completed building. */
 public static List<BasePlan> fit(Cell center,Set<Cell> connected,Map<String,Cell> fixed,Set<Cell> excluded){
   return bases(center).stream().filter(p->fixed.entrySet().stream().allMatch(e->!p.slots().containsKey(e.getKey())||p.slots().get(e.getKey()).equals(e.getValue())))
     .filter(p->Collections.disjoint(p.slots().values(),excluded)&&Collections.disjoint(p.aisle(),excluded))
     .filter(p->fixed.entrySet().stream().allMatch(e->!p.aisle().contains(e.getValue())&&(!p.slots().containsValue(e.getValue())||e.getValue().equals(p.slots().get(e.getKey())))))
     .filter(p->fits(p,"table",connected,fixed)&&fits(p,"materials",connected,fixed))
     .sorted(Comparator.<BasePlan>comparingLong(p->p.slots().keySet().stream().filter(r->fits(p,r,connected,fixed)).count()).reversed().thenComparingInt(BasePlan::rotation))
     .toList();
 }
 public static boolean fits(BasePlan p,String role,Set<Cell> connected,Map<String,Cell> fixed){
   var slot=p.slots().get(role);var face=p.service().get(role);
   return slot!=null&&face!=null&&connected.contains(face)&&(connected.contains(slot)||slot.equals(fixed.get(role)));
 }
 /** Bounded coordinate hints for the existing perception budget. */
 public static List<Cell> probes(Cell center,BasePlan chosen){
   var plans=chosen==null?bases(center):List.of(chosen);var points=new LinkedHashSet<Cell>();
   for(var p:plans){
     for(String role:List.of("table","materials","furnace","minerals","food","general")){points.add(p.slots().get(role));points.add(p.service().get(role));}
     p.aisle().stream().sorted(Comparator.comparingInt(Cell::x).thenComparingInt(Cell::z)).forEach(points::add);
   }
   return List.copyOf(points);
 }
 /** Finite work corridor template; upper cell first, then body, then feet.
  * No assumption about the identity of any future block. */
 public static List<Cell> mineCells(Cell entrance,int dx,int dz,boolean descending){
   if(Math.abs(dx)+Math.abs(dz)!=1)throw new IllegalArgumentException("direction");
   var cells=new ArrayList<Cell>();
   for(int i=1;i<=3;i++){int y=descending?-i:0;
     if(descending)cells.add(entrance.offset(dx*i,y+2,dz*i));
     cells.add(entrance.offset(dx*i,y+1,dz*i));cells.add(entrance.offset(dx*i,y,dz*i));
   }
   return List.copyOf(cells);
 }
 public static List<WorkshopShelter.Plan> shelters(Cell anchor,String material){return WorkshopShelter.candidates(anchor,material);}
}
