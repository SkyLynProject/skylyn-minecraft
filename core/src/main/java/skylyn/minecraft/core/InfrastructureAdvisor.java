package skylyn.minecraft.core;
import java.util.*;
/** L0 evaluates already observed, authorized terrain. Traffic and illumination are separate needs. */
public final class InfrastructureAdvisor {
 public record Cell(String id,int traversals,boolean supported,boolean protectedLand,boolean road,boolean roadMaterial,boolean lightPosition,int light,boolean adjacentRoad){
   public Cell{Objects.requireNonNull(id);if(traversals<0||light<0||light>15)throw new IllegalArgumentException();}
 }
 public static List<WorkDirector.Offer> evaluate(Collection<Cell> cells){
   var out=new ArrayList<WorkDirector.Offer>();
   for(var c:cells){
     if(!c.supported||c.protectedLand)continue;
     if(!c.road&&c.roadMaterial&&c.traversals>=2)out.add(new WorkDirector.Offer(WorkDirector.Kind.ROAD,c.id,20+Math.min(12,c.traversals)*2,1,true,true));
     if(c.lightPosition&&c.adjacentRoad&&c.light<8)out.add(new WorkDirector.Offer(WorkDirector.Kind.LIGHT,c.id,25+(8-c.light)*3,1,true,true));
   }
   return List.copyOf(out);
 }
 /** Conservative carry reserve, never deposit all working resources. */
 public static int surplus(int total,int reserve,int maxBatch){return Math.max(0,Math.min(maxBatch,total-reserve));}
}
