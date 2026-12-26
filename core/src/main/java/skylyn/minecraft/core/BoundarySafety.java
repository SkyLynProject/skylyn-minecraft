package skylyn.minecraft.core;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Movement-only safety margin inside an admitted work boundary.
 * The caller keeps its original hard boundary unchanged. This helper only says
 * whether a cell is far enough inside for a newly planned target or step. */
public final class BoundarySafety {
 private BoundarySafety(){}
 /** Safe means inside and all eight horizontal neighbours are also inside. */
 public static boolean safe(Predicate<Cell> inside,Cell p){
   if(!inside.test(p))return false;
   for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
     if((dx!=0||dz!=0)&&!inside.test(p.offset(dx,0,dz)))return false;
   }
   return true;
 }
 /** True only when the horizontal squared distance to home strictly decreases.
  * Used solely to allow an actor that drifted onto the outer ring to step inward. */
 public static boolean inward(Cell from,Cell to,Cell home){
   long fx=(long)from.x()-home.x(),fz=(long)from.z()-home.z();
   long tx=(long)to.x()-home.x(),tz=(long)to.z()-home.z();
   return tx*tx+tz*tz<fx*fx+fz*fz;
 }
}

