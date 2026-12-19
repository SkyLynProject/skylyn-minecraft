package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ApproachAdvisorSmoke {
 public static void main(String[] args){
   var start=new Cell(0,0,0);var target=new Cell(0,5,0);
   var highStand=new Cell(1,2,0);
   var all=ApproachAdvisor.stations(start,target,1.6,3,Set.of());
   assert all.contains(highStand)&&!all.contains(start)&&!all.contains(target);
   assert !ApproachAdvisor.stations(start,target,1.6,3,Set.of(highStand)).contains(highStand);
   assert ApproachAdvisor.stations(start,target,1.6,Double.NaN,Set.of()).isEmpty();
   assert all.stream().allMatch(c->{double x=c.x()-target.x(),z=c.z()-target.z(),y=c.y()-target.y()+1.6-.5;return x*x+y*y+z*z<=9;});
   System.out.println("PASS: 3D stand candidates, reach geometry, no no-op, exclusion");
 }
}
