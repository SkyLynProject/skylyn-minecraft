package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class SettlementSpaceAdvisorSmoke {
 static Cell c(int x,int z){return new Cell(x,64,z);}
 public static void main(String[] args){
   var center=c(0,0);var stands=new HashSet<Cell>();
   for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)stands.add(c(x,z));
   var facilities=Map.of("table",c(-3,0),"materials",c(3,0),"food",c(3,3));
   var plots=Set.of(c(0,4),c(1,4));
   var layout=SettlementSpaceAdvisor.layout(center,stands,facilities,plots);
   assert layout.warehouse().size()==2&&layout.workshop().size()==1;
   assert layout.service().keySet().equals(facilities.keySet())&&layout.disconnected().isEmpty();
   assert layout.access().contains(center);
   assert layout.connected().stream().noneMatch(facilities.values()::contains);
   assert Collections.disjoint(layout.access(),plots);
   assert !SettlementSpaceAdvisor.admits(layout,stands,facilities,plots,"minerals",center);
   assert !SettlementSpaceAdvisor.admits(layout,stands,facilities,plots,"minerals",c(99,99));
   assert SettlementSpaceAdvisor.admits(layout,stands,facilities,plots,"minerals",c(5,2));
   assert SettlementSpaceAdvisor.clustering(layout,"minerals",c(3,-3))>SettlementSpaceAdvisor.clustering(layout,"minerals",c(-5,-5));
   assert SettlementSpaceAdvisor.farmCluster(c(0,5),plots,center)>SettlementSpaceAdvisor.farmCluster(c(-5,-5),plots,center);
   assert SettlementSpaceAdvisor.footprint(stands,center)==49;
   var corridor=new HashSet<Cell>();for(int x=0;x<=5;x++)corridor.add(c(x,0));
   var narrow=SettlementSpaceAdvisor.layout(center,corridor,Map.of("table",c(5,0)),Set.of());
   assert narrow.service().containsKey("table")&&narrow.access().contains(c(2,0));
   assert !SettlementSpaceAdvisor.admits(narrow,corridor,Map.of("table",c(5,0)),Set.of(),"materials",c(2,0));
   var cut=SettlementSpaceAdvisor.layout(center,corridor,Map.of("table",c(5,0)),Set.of(c(2,0)));
   assert cut.disconnected().contains("table");
   var recovered=SettlementSpaceAdvisor.layout(c(5,0),corridor,Map.of("table",c(5,0)),Set.of());
   assert recovered.service().containsKey("table");
   var map=new ObservedWorldMap(64);map.stand(center,10,true);
   assert map.stands(11,q->true).contains(center)&&map.stands(1211,q->true).isEmpty();
   assert map.size()==0&&map.observedSectors()==0;
   var actor=UUID.randomUUID();map.observe(center,"air",actor,11);map.observe(c(1,1),"air",actor,11);map.observe(c(4,0),"air",actor,11);
   assert map.observedSectors()==2;
   System.out.println("PASS: observed footprint, connected services, corridor protection, functional clustering, sparse unknowns and map coverage");
 }
}
