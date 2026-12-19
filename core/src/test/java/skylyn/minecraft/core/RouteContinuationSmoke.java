package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class RouteContinuationSmoke {
 public static void main(String[] args){
   var a=new Cell(0,0,0);var b=new Cell(1,0,0);var c=new Cell(2,1,0);
   var goal=new Cell(3,1,0);var ticket=new RouteContinuation.Ticket(b,goal,10);
   assert RouteContinuation.extension(ticket,b,goal,List.of(b,c,goal),Set.of(a,b),24).equals(List.of(c,goal));
   assert RouteContinuation.extension(ticket,a,goal,List.of(b,c,goal),Set.of(),24).isEmpty();
   assert RouteContinuation.extension(ticket,b,c,List.of(b,c,goal),Set.of(),24).isEmpty();
   assert RouteContinuation.extension(ticket,b,goal,List.of(b,a,b,c),Set.of(a),24).isEmpty();
   assert RouteContinuation.extension(ticket,b,goal,List.of(b,goal),Set.of(),24).isEmpty();
   assert RouteContinuation.extension(ticket,b,goal,List.of(b,c,goal),Set.of(),1).equals(List.of(c));
   System.out.println("PASS: exact anchor/goal, stale reply rejection, no cycles, bounded continuation");
 }
}
