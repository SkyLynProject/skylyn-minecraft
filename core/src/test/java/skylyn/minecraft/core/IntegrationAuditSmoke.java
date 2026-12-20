package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class IntegrationAuditSmoke {
 public static void main(String[] args){
  var a=UUID.randomUUID();var b=UUID.randomUUID();var mission=UUID.randomUUID();
  var budget=new MissionProgressBudget();
  for(int i=1;i<=8;i++)assert budget.observe(mission,0,false,false)==i;
  assert budget.observe(mission,0,true,false)==8;
  assert budget.observe(mission,0,false,true)==8;
  assert budget.observe(mission,1,false,false)==0;
  assert budget.observe(mission,0,false,false)==1;
  assert budget.observe(b,0,false,false)==1;
  assert MissionProgressBudget.limit(Purpose.CULTIVATE)>MissionProgressBudget.limit(Purpose.SUPPLY);
  var board=new SharedFacilityBoard<Cell>();var p=new Cell(0,64,0);
  assert board.reserve("table",a,1,10)&&board.confirm("table",a,p,2);
  assert board.reserve("materials",b,2,10)&&!board.confirm("materials",b,p,3);
  assert board.confirm("materials",b,p.offset(2,0,0),3);
  var map=new ObservedWorldMap(64);
  assert map.observeDetailed(p,"air",a,1).newResidentSector();
  assert !map.observeDetailed(p.offset(1,0,0),"air",b,2).newResidentSector();
  assert !map.observeDetailed(p,"stone",b,0).newCell();
  assert map.observedSectors()==1;
  for(int i=1;i<=64;i++)map.observeDetailed(p.offset(4*i,0,0),"air",a,3+i);
  assert map.size()==64&&map.observedSectors()==64;
  assert map.observeDetailed(p,"air",b,100).newResidentSector(); // cache re-entry, not lifetime discovery
  assert map.observedSectors()==64;
  System.out.println("PASS: zero-credit bounds, facility uniqueness, actual observation attribution and bounded sector counts");
 }
}
