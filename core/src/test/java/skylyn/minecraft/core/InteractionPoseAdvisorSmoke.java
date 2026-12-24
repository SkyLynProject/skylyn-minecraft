package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class InteractionPoseAdvisorSmoke{
 public static void main(String[] args){
   var effect=new Cell(1,74,22);var other=effect.offset(1,0,0);
   var poses=InteractionPoseAdvisor.poses(effect,1.62,3,Set.of(effect,other));
   assert !poses.isEmpty();
   assert !poses.contains(effect)&&!poses.contains(effect.offset(0,-1,0))&&!poses.contains(other)&&!poses.contains(other.offset(0,-1,0));
   assert poses.stream().noneMatch(p->p.x()==effect.x()&&p.z()==effect.z());
   var stand=effect.offset(-1,0,0);
   assert poses.contains(stand);
   assert InteractionPoseAdvisor.remaining(effect,poses)>0;
   assert InteractionPoseAdvisor.remaining(stand,poses)==0;
   assert InteractionPoseAdvisor.remaining(effect.offset(10,0,0),poses)>0;
   assert InteractionPoseAdvisor.poses(effect,1.62,Double.NaN,Set.of()).isEmpty();
 }
}
