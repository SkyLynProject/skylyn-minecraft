package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 continuation tool: immutable request anchor and goal, no authority to execute.
 * A reply can extend only the exact prefix it was requested for. */
public final class RouteContinuation {
 private RouteContinuation(){}
 public record Ticket(Cell anchor,Cell goal,long issuedAt){
   public Ticket{Objects.requireNonNull(anchor);Objects.requireNonNull(goal);}
 }
 public static List<Cell> extension(Ticket ticket,Cell actualTail,Cell currentGoal,List<Cell> answer,Collection<Cell> prefix,int maxSteps){
   if(!ticket.anchor().equals(actualTail)||!ticket.goal().equals(currentGoal)||answer.size()<2||maxSteps<1||!answer.get(0).equals(actualTail))return List.of();
   var used=new HashSet<>(prefix);used.add(actualTail);var result=new ArrayList<Cell>();var prev=actualTail;
   for(var c:answer.subList(1,Math.min(answer.size(),maxSteps+1))){
     if(Math.abs((long)c.x()-prev.x())+Math.abs((long)c.z()-prev.z())!=1||Math.abs((long)c.y()-prev.y())>1||!used.add(c))return List.of();
     result.add(c);prev=c;
     if(c.equals(currentGoal))break;
   }
   return List.copyOf(result);
 }
}
