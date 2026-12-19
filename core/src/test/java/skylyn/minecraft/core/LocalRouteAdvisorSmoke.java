package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class LocalRouteAdvisorSmoke {
 public static void main(String[] args){
   var start=new Cell(0,0,0);var goal=new Cell(3,1,0);
   var a=new Cell(1,0,0);var b=new Cell(2,1,0);
   var edges=Map.of(start,a,a,b,b,goal);
   var plan=LocalRouteAdvisor.plan(start,goal,96,7,Set.of(),(x,y)->y.equals(edges.get(x)));
   assert plan.goalReached()&&plan.path().equals(List.of(start,a,b,goal));
   var prefix=LocalRouteAdvisor.plan(start,new Cell(9,1,0),96,7,Set.of(),(x,y)->y.equals(edges.get(x)));
   assert !prefix.goalReached()&&prefix.path().get(prefix.path().size()-1).equals(goal);
   var denied=LocalRouteAdvisor.plan(start,goal,12,7,Set.of(),(x,y)->false);
   assert denied.path().isEmpty()&&denied.probes()<=12;
   var excluded=LocalRouteAdvisor.plan(start,new Cell(9,1,0),96,7,Set.of(a,b,goal),(x,y)->y.equals(edges.get(x)));
   assert excluded.path().isEmpty();
   var shortPlan=LocalRouteAdvisor.plan(start,goal,96,1,Set.of(),(x,y)->y.equals(edges.get(x)));
   assert shortPlan.path().equals(List.of(start,a))&&!shortPlan.goalReached();
   System.out.println("PASS: L0 slope routes, useful prefixes, no unknown edges, bounded probes, excluded ends");
 }
}
