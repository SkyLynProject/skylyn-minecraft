package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 spatial advice over bounded observed stands. A graph edge is a terrain hint,
 * not proof of traversability or authority to build. Never adopts unregistered blocks. */
public final class SettlementSpaceAdvisor {
 private SettlementSpaceAdvisor(){}
 private static final int[][] CARDINAL={{1,0},{-1,0},{0,1},{0,-1}};
 public record Layout(Cell center,Set<Cell> access,Map<String,Cell> service,
    Set<Cell> connected,Set<String> disconnected,Set<Cell> warehouse,Set<Cell> workshop){
  public Layout{access=Set.copyOf(access);service=Map.copyOf(service);connected=Set.copyOf(connected);
    disconnected=Set.copyOf(disconnected);warehouse=Set.copyOf(warehouse);workshop=Set.copyOf(workshop);}
 }
 private static List<Cell> neighbors(Cell p){
  var out=new ArrayList<Cell>(12);
  for(var d:CARDINAL)for(int dy:new int[]{0,-1,1})out.add(p.offset(d[0],dy,d[1]));
  return out;
 }
 private static int horizontal(Cell a,Cell b){return Math.abs(a.x()-b.x())+Math.abs(a.z()-b.z());}
 private static Map<Cell,Cell> graph(Cell center,Set<Cell> stands,Set<Cell> blocked){
  var allowed=new HashSet<>(stands);allowed.removeAll(blocked);
  // A recovered base anchor may itself be an occupied facility. Start from a nearby known stand.
  Cell root=allowed.contains(center)?center:allowed.stream().filter(p->horizontal(center,p)<=1&&Math.abs(p.y()-center.y())<=1)
    .min(Comparator.comparingDouble((Cell p)->BaseLayoutAdvisor.distance(center,p)).thenComparingInt(Cell::x).thenComparingInt(Cell::z).thenComparingInt(Cell::y)).orElse(null);
  var parent=new LinkedHashMap<Cell,Cell>();if(root==null)return parent;
  var queue=new ArrayDeque<Cell>();queue.add(root);parent.put(root,root);
  while(!queue.isEmpty()&&parent.size()<1024){
   var p=queue.removeFirst();for(var q:neighbors(p))if(allowed.contains(q)&&!parent.containsKey(q)){
    parent.put(q,p);queue.addLast(q);if(parent.size()>=1024)break;
   }
  }
  return parent;
 }
 private static List<Cell> faces(Cell p){var out=new ArrayList<Cell>(4);for(var d:CARDINAL)out.add(p.offset(d[0],0,d[1]));return out;}
 private static void path(Map<Cell,Cell> parent,Cell p,Set<Cell> access){
  while(p!=null&&access.add(p)){var next=parent.get(p);if(p.equals(next))break;p=next;}
 }
 public static Layout layout(Cell center,Set<Cell> stands,Map<String,Cell> facilities,Set<Cell> plots){
  var blocked=new HashSet<>(facilities.values());blocked.addAll(plots);
  var parent=graph(center,stands,blocked);var access=new HashSet<Cell>();
  var service=new TreeMap<String,Cell>();var missing=new TreeSet<String>();
  var warehouse=new HashSet<Cell>();var workshop=new HashSet<Cell>();
  for(var e:new TreeMap<>(facilities).entrySet()){
   var p=e.getValue();if(WarehouseNetwork.storageRole(e.getKey()))warehouse.add(p);else workshop.add(p);
   var face=faces(p).stream().filter(parent::containsKey)
    .min(Comparator.comparingDouble((Cell q)->BaseLayoutAdvisor.distance(center,q)).thenComparingInt(Cell::x).thenComparingInt(Cell::z)).orElse(null);
   if(face==null)missing.add(e.getKey());else{service.put(e.getKey(),face);path(parent,face,access);}
  }
  // Preserve at least one observed approach to each known farm plot when available.
  for(var p:plots)faces(p).stream().filter(parent::containsKey)
   .min(Comparator.comparingDouble((Cell q)->BaseLayoutAdvisor.distance(center,q)).thenComparingInt(Cell::x).thenComparingInt(Cell::z))
   .ifPresent(q->path(parent,q,access));
  return new Layout(center,access,service,parent.keySet(),missing,warehouse,workshop);
 }
 /** Recompute the graph with the proposed occupied cell removed. Do not disconnect
  * an existing reachable service face or create an isolated new facility. */
 public static boolean admits(Layout old,Set<Cell> stands,Map<String,Cell> facilities,Set<Cell> plots,String role,Cell site){
  if(old.access().contains(site)||!old.connected().contains(site)||facilities.containsValue(site)||plots.contains(site))return false;
  var proposed=new HashMap<>(facilities);proposed.put(role,site);
  var revised=layout(old.center(),stands,proposed,plots);
  if(!revised.service().containsKey(role)||!revised.service().keySet().containsAll(old.service().keySet()))return false;
  return true;
 }
 public static double clustering(Layout layout,String role,Cell site){
  var cluster=WarehouseNetwork.storageRole(role)?layout.warehouse():layout.workshop();
  if(cluster.isEmpty())return 0;
  double nearest=cluster.stream().mapToDouble(p->BaseLayoutAdvisor.distance(p,site)).min().orElse(0);
  // Same functional zone, with a walkable aisle instead of touching chests.
  return 12-Math.abs(nearest-3)*3;
 }
 /** Count observed, same-height open footprint around possible center. */
 public static int footprint(Set<Cell> stands,Cell p){
  int n=0;for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)if(stands.contains(p.offset(dx,0,dz)))n++;
  return n;
 }
 public static double farmCluster(Cell p,Set<Cell> plots,Cell base){
  double distance=plots.stream().mapToDouble(q->BaseLayoutAdvisor.distance(p,q)).min().orElse(BaseLayoutAdvisor.distance(p,base));
  return -Math.min(20,distance)*1.5;
 }
}
