package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class CommissioningAdvisorTest{
 public static void main(String[] args){
  var c=new Cell(0,64,0);
  var cross=Set.of(c,c.offset(1,0,0),c.offset(-1,0,0),c.offset(0,0,1),c.offset(0,0,-1));
  var disconnected=new HashSet<>(cross);
  // Same-height footprint >10 but isolated pairs cannot commission a table.
  disconnected.addAll(Set.of(c.offset(3,0,3),c.offset(3,0,2),c.offset(2,0,3),c.offset(-3,0,3),c.offset(-3,0,2),c.offset(-2,0,3)));
  assert SettlementSpaceAdvisor.footprint(disconnected,c)==11;
  assert CommissioningAdvisor.tableSites(c,disconnected).isEmpty();
  var flat=new HashSet<Cell>();
  for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)flat.add(c.offset(x,0,z));
  var sites=CommissioningAdvisor.tableSites(c,flat);
  assert !sites.isEmpty();
  for(var site:sites){
   assert !BaseLayoutAdvisor.central(c,site);
   assert SettlementSpaceAdvisor.admits(SettlementSpaceAdvisor.layout(c,flat,Map.of(),Set.of()),flat,Map.of(),Set.of(),"table",site);
  }
  var probes=CommissioningAdvisor.probes(c,5);
  assert probes.size()==363 && new HashSet<>(probes).size()==363;
  assert probes.get(0).equals(c);
  assert probes.subList(0,27).stream().allMatch(p->Math.abs(p.x()-c.x())<=1&&Math.abs(p.z()-c.z())<=1);
  assert CommissioningAdvisor.surveyLimit(4,16,false,false)==2;
  assert CommissioningAdvisor.surveyLimit(4,16,false,true)==4;
  assert CommissioningAdvisor.surveyLimit(16,16,true,false)==16;
  assert CommissioningAdvisor.surveyLimit(0,16,false,false)==0;
 }
}
