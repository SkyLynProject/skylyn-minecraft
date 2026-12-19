package skylyn.minecraft.core;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Relative effort weights and conservative gait advice. Not a wall-clock prediction. */
public final class MovementCost {
 private MovementCost(){}
 public static int edge(Cell from,Cell to){return to.y()>from.y()?3:to.y()<from.y()?2:1;}
 public enum Gait { WALK,CAUTIOUS,SPRINT }
 public static Gait gait(Cell from,Cell to,Cell next,boolean grounded,boolean danger,boolean canSprint){
   if(to.y()!=from.y()||danger||!grounded)return Gait.CAUTIOUS;
   if(canSprint&&next!=null&&next.y()==to.y()&&to.x()-from.x()==next.x()-to.x()&&to.z()-from.z()==next.z()-to.z())return Gait.SPRINT;
   return Gait.WALK;
 }
}
