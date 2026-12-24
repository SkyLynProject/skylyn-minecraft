package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class WorkshopShelterSmoke {
 public static void main(String[] args){
   var anchor=new Cell(5,64,9);
   var plans=WorkshopShelter.candidates(anchor);
   assert plans.size()==4;
   var exits=new HashSet<Cell>();
   for(var plan:plans){
     assert exits.add(plan.entrance());
     assert plan.table().equals(anchor);
     var cells=new HashSet<Cell>();
     for(var work:plan.work()){
       assert cells.add(work.cell());
       assert work.expected().equals("minecraft:air");
       assert work.material().equals("minecraft:cobblestone");
     }
     assert cells.size()==30;
     for(var free:List.of(anchor,plan.service(),plan.entrance(),plan.outside())){
       assert !cells.contains(free)&&!cells.contains(free.offset(0,1,0));
     }
     assert cells.contains(anchor.offset(0,2,0));
     assert cells.contains(plan.service().offset(0,2,0));
     var project=new EngineeringProject(plan.work());
     assert !project.accepted()&&project.materials().get("minecraft:cobblestone")==30;
     var first=plan.work().get(0);
     assert !project.observed(project.id(),first.cell(),first.expected(),first.result(),0);
     for(var w:plan.work())assert project.observed(project.id(),w.cell(),w.expected(),w.result(),1);
     assert project.accepted();
     var observed=new HashMap<Cell,String>();for(var w:plan.work())observed.put(w.cell(),w.result());
     observed.remove(first.cell());
     var audit=project.audit(observed);assert audit.intact()==29&&audit.unknown()==1;
   }
   for(var plan:WorkshopShelter.coveredBays(anchor,"minecraft:oak_planks")){
     var cells=new HashSet<Cell>();
     for(var work:plan.work()){
       assert cells.add(work.cell())&&work.material().equals("minecraft:oak_planks");
     }
     assert cells.size()==10;
     for(var free:List.of(anchor,plan.service(),plan.entrance(),plan.outside())){
       assert !cells.contains(free)&&!cells.contains(free.offset(0,1,0));
     }
     assert cells.contains(anchor.offset(0,2,0))&&cells.contains(plan.service().offset(0,2,0));
     // Independently establish a realizable face-adjacent order from the
     // two floor supports, not an assumption that roof cells float.
     var supported=new HashSet<Cell>();
     for(var q:cells)if(q.y()==anchor.y())supported.add(q.offset(0,-1,0));
     var pending=new HashSet<>(cells);
     while(!pending.isEmpty()){
       var ready=pending.stream().filter(q->supported.stream().anyMatch(r->
           Math.abs(q.x()-r.x())+Math.abs(q.y()-r.y())+Math.abs(q.z()-r.z())==1)).toList();
       assert !ready.isEmpty();supported.addAll(ready);pending.removeAll(ready);
     }
     var project=new EngineeringProject(plan.work());
     for(var w:plan.work())assert project.observed(project.id(),w.cell(),w.expected(),w.result(),1);
     assert project.accepted();
   }
   System.out.println("PASS: rotated roofed-workshop candidates, open access, exact per-block debit and audit");
 }
}
