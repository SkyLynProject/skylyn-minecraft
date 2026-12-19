package skylyn.minecraft.core;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class MovementCostSmoke {
 public static void main(String[] args){
   var a=new Cell(0,0,0);var b=new Cell(1,0,0);var c=new Cell(2,0,0);
   assert MovementCost.edge(a,b)<MovementCost.edge(a,b.offset(0,1,0));
   assert MovementCost.gait(a,b,c,true,false,true)==MovementCost.Gait.SPRINT;
   assert MovementCost.gait(a,b,c,true,false,false)==MovementCost.Gait.WALK;
   assert MovementCost.gait(a,b,b.offset(0,0,1),true,false,true)==MovementCost.Gait.WALK;
   assert MovementCost.gait(a,b,c,false,false,true)==MovementCost.Gait.CAUTIOUS;
   assert MovementCost.gait(a,b,c,true,true,true)==MovementCost.Gait.CAUTIOUS;
   assert MovementCost.gait(a,b.offset(0,1,0),c,true,false,true)==MovementCost.Gait.CAUTIOUS;
   System.out.println("PASS: relative action costs, straight sprint, turns, height changes, danger");
 }
}
