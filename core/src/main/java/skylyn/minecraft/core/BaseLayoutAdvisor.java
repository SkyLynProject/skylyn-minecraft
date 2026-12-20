package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 placement ranking. Existing facilities and observed access cells are not relocated. */
public final class BaseLayoutAdvisor {
 private BaseLayoutAdvisor(){}
 public record Site(Cell cell,int clearFaces,double distance,double traffic,boolean observedSafe){}
 public static boolean central(Cell base,Cell p){
  return Math.abs((long)p.x()-base.x())<=1&&Math.abs((long)p.z()-base.z())<=1&&Math.abs((long)p.y()-base.y())<=1;
 }
 public static double distance(Cell a,Cell b){return Math.sqrt(Math.pow((double)a.x()-b.x(),2)+Math.pow((double)a.y()-b.y(),2)+Math.pow((double)a.z()-b.z(),2));}
 public static double score(Cell base,Site site,String role,Map<String,Cell> facilities,Set<Cell> access){
  Cell p=site.cell();
  if(!site.observedSafe()||!BaseSiteAdvisor.inDistrict(base,p,8)||central(base,p)||access.contains(p)||site.clearFaces()<2||site.traffic()>=2||facilities.containsValue(p))return Double.NEGATIVE_INFINITY;
  Cell table=facilities.get("table");
  double anchor=distance(base,p),work=table==null?anchor:distance(table,p);
  double near=facilities.values().stream().mapToDouble(q->distance(q,p)).min().orElse(5);
  double target=role.equals("table")?3:4;
  double score=site.clearFaces()*2-Math.abs(anchor-target)*1.3-site.distance()*.4-site.traffic()*2-Math.max(0,2-near)*5;
  if(role.equals("furnace")||WarehouseNetwork.storageRole(role))score-=work*.65;
  return score;
 }
}
