package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ShelterContinuationTest {
 public static void main(String[] args){
   int cases=0;
   var anchor=new Cell(3,64,282);
   for(var plan:WorkshopShelter.candidates(anchor)){
     var work=plan.work();
     for(int placed=0;placed<=work.size();placed++)for(int bad=0;bad<3;bad++){
       var p=new EngineeringProject(work);
       for(var cell:work.subList(0,placed))assert p.observed(p.id(),cell.cell(),cell.expected(),cell.result(),1);
       if(bad>0&&placed<work.size())assert p.block(p.id(),work.get(placed).cell(),bad==1?EngineeringProject.State.INVALIDATED:EngineeringProject.State.UNCONFIRMED);
       assert WorkshopShelter.retainIncomplete(p)==(placed>0&&placed<work.size()&&bad==0);
       cases++;
     }
     var p=new EngineeringProject(work);
     var faces=WorkshopShelter.serviceFaces(plan,p,true,1.62);
     assert faces.contains(plan.service())&&faces.contains(plan.entrance())&&faces.contains(plan.table());
     assert !WorkshopShelter.serviceFaces(plan,p,false,1.62).contains(plan.table());
     assert WorkshopShelter.serviceFaces(plan,p,true,Double.NaN).isEmpty();
     var visible=new HashMap<Cell,String>();
     var stands=new HashSet<>(List.of(plan.table(),plan.service(),plan.entrance(),plan.outside()));
     assert !WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,true);
     for(var cell:work){assert p.observed(p.id(),cell.cell(),cell.expected(),cell.result(),1);visible.put(cell.cell(),cell.result());}
     assert WorkshopShelter.serviceFaces(plan,p,true,1.62).isEmpty();
     assert WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,true);
     stands.remove(plan.entrance());assert !WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,true);
     stands.add(plan.entrance());stands.remove(plan.table());
     assert !WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,true);
     assert WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,false);
     visible.remove(work.get(0).cell());assert !WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,false);
     visible.put(work.get(0).cell(),"minecraft:air");assert !WorkshopShelter.shellAndAccessObserved(plan,p,visible,stands,false);
   }
   // Exact remaining cells reconstructed from client debug.log.
   var plan=WorkshopShelter.candidates(anchor,"minecraft:oak_planks").get(0);
   var missing=Set.of(new Cell(4,66,282),new Cell(5,64,283),new Cell(5,66,281),new Cell(5,66,282));
   var project=new EngineeringProject(plan.work());
   for(var w:plan.work())if(!missing.contains(w.cell()))assert project.observed(project.id(),w.cell(),w.expected(),w.result(),1);
   assert project.count(EngineeringProject.State.PLACED)==26&&project.pending().size()==4;
   assert WorkshopShelter.retainIncomplete(project);
   assert WorkshopShelter.serviceFaces(plan,project,true,1.62).contains(plan.service());
   for(var w:project.pending())assert project.observed(project.id(),w.cell(),w.expected(),w.result(),1);
   assert project.accepted()&&!WorkshopShelter.retainIncomplete(project);
   System.out.println("PASS: "+cases+" shell state combinations, rotations, access audit and 26/30 client geometry model");
 }
}
