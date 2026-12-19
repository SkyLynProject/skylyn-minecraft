package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class NavigationEvidenceSmoke {
 public static void main(String[] args){
   var c=new Cell(0,0,0);var n=new Cell(1,0,0);var memory=new NavigationEvidence(20,10);
   for(var p:List.of(c,n)){
     memory.observe(p,true,false,false,10);
     memory.observe(p.offset(0,1,0),true,false,false,10);
     memory.observe(p.offset(0,-1,0),false,true,false,10);
   }
   var t=memory.snapshot(10,c,8,p->true,Set.of(),List.of());
   assert t.edge(c,n);
   assert !memory.snapshot(10,c,8,p->true,Set.of(n),List.of()).stand(n);
   assert !memory.snapshot(10,c,8,p->!p.equals(n.offset(0,-1,0)),Set.of(),List.of()).stand(n);
   memory.observe(n.offset(0,-1,0),true,false,false,11);
   assert !memory.snapshot(11,c,8,p->true,Set.of(),List.of()).stand(n);
   assert t.edge(c,n); // immutable older worker evidence
   memory.observe(n.offset(0,-1,0),false,true,false,10);
   assert !memory.snapshot(11,c,8,p->true,Set.of(),List.of()).stand(n); // old observation can't overwrite
   assert memory.snapshot(22,c,8,p->true,Set.of(),List.of()).observed().isEmpty();
   var bounded=new NavigationEvidence(2,10);
   bounded.observe(c,true,false,false,0);bounded.observe(n,true,false,false,0);
   bounded.observe(c.offset(0,1,0),true,false,false,0);
   assert bounded.size()==2&&!bounded.snapshot(0,c,8,p->true,Set.of(),List.of()).observed(c);
   System.out.println("PASS: bounded observation cache, immutable snapshot, contradiction, occupancy, scope, expiry");
 }
}
