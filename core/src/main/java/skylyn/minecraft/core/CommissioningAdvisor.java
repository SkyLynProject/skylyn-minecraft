package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Detached spatial evidence for a new base, not a permission or a placement receipt. */
public final class CommissioningAdvisor {
 private CommissioningAdvisor(){}
 /** Probe near-to-far in rings; a complete perimeter is not postponed behind
  * an arbitrary row-major scan. Host must observe each returned cell. */
 public static List<Cell> probes(Cell center,int radius){
  if(radius<1||radius>8)throw new IllegalArgumentException();
  var out=new ArrayList<Cell>();
  for(int ring=0;ring<=radius;ring++)for(int dy:new int[]{0,-1,1})
   for(int dx=-ring;dx<=ring;dx++)for(int dz=-ring;dz<=ring;dz++)
    if(Math.max(Math.abs(dx),Math.abs(dz))==ring)out.add(center.offset(dx,dy,dz));
  return List.copyOf(out);
 }
 /** A connected, non-central service site with two observed horizontal faces.
  * Isolated samples or a five-cell cross are not a commissionable layout. */
 public static List<Cell> tableSites(Cell center,Set<Cell> stands){
  var layout=SettlementSpaceAdvisor.layout(center,stands,Map.of(),Set.of());
  var candidates=new ArrayList<Cell>();
  for(var p:layout.connected()){
   int faces=0;
   for(var d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})
    if(layout.connected().contains(p.offset(d[0],0,d[1])))faces++;
   var site=new BaseLayoutAdvisor.Site(p,faces,0,0,true);
   if(Double.isFinite(BaseLayoutAdvisor.score(center,site,"table",Map.of(),layout.access())))candidates.add(p);
  }
  // Bound graph recomputations in the server-thread commissioning caller.
  return candidates.stream().sorted(Comparator.comparingDouble((Cell p)->Math.abs(BaseLayoutAdvisor.distance(center,p)-3))
    .thenComparingInt(Cell::x).thenComparingInt(Cell::z).thenComparingInt(Cell::y)).limit(24)
    .filter(p->SettlementSpaceAdvisor.admits(layout,stands,Map.of(),Set.of(),"table",p)).limit(8).toList();
 }
 /** First service is a bottleneck: independent exploratory work stays
  * possible but cannot use the full mature-settlement quota. */
 public static int surveyLimit(int normal,int members,boolean explorationOnly,boolean tableRegistered){
  if(normal<0||members<1)throw new IllegalArgumentException();
  return explorationOnly||tableRegistered?normal:Math.min(normal,Math.max(1,(members+7)/8));
 }
}
