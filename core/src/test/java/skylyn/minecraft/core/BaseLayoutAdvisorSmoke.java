package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.BaseLayoutAdvisor.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class BaseLayoutAdvisorSmoke {
 public static void main(String[] args){
  var base=new Cell(0,64,0);var p=base.offset(3,0,0);
  var site=new Site(p,3,4,0,true);
  assert Double.isFinite(score(base,site,"table",Map.of(),Set.of()));
  assert !Double.isFinite(score(base,new Site(base,4,0,0,true),"table",Map.of(),Set.of()));
  assert !Double.isFinite(score(base,site,"materials",Map.of(),Set.of(p)));
  assert !Double.isFinite(score(base,site,"table",Map.of("furnace",p),Set.of()));
  assert !Double.isFinite(score(base,new Site(p,1,0,0,true),"table",Map.of(),Set.of()));
  assert !Double.isFinite(score(base,new Site(p,4,0,2,true),"table",Map.of(),Set.of()));
  assert !Double.isFinite(score(base,new Site(base.offset(9,0,0),4,0,0,true),"table",Map.of(),Set.of()));
  assert !Double.isFinite(score(base,new Site(p,4,0,0,false),"table",Map.of(),Set.of()));
  var far=base.offset(-4,0,0);var near=base.offset(4,0,0);var table=base.offset(2,0,0);
  assert score(base,new Site(near,3,4,0,true),"materials",Map.of("table",table),Set.of())>score(base,new Site(far,3,4,0,true),"materials",Map.of("table",table),Set.of());
  System.out.println("PASS: plaza, service access, observed safe positions, district and workbench proximity");
 }
}
