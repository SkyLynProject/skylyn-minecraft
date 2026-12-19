package skylyn.minecraft.core;
import java.util.*;
public class M60cCoordinationSmoke {
 public static void main(String[] args){
   var b=new SharedFacilityBoard<String>();var a=UUID.randomUUID();var c=UUID.randomUUID();
   assert b.reserve("table",a,0,200);assert !b.reserve("table",c,1,201);
   assert b.reserve("table",a,30,230);assert !b.confirm("table",c,"bad",31);
   assert b.confirm("table",a,"site",32);assert b.site("table").orElseThrow().equals("site");
   assert !b.mayBuild("table",c,33);b.invalidate("table","different");assert b.site("table").isPresent();
   b.invalidate("table","site");assert b.reserve("table",c,34,40);assert b.mayBuild("table",a,41);
   b.reserve("food",a,0,100);b.releaseActor(a);assert b.mayBuild("food",c,1);
   var f=new FairWork();var items=java.util.stream.IntStream.range(0,16).boxed().toList();var seen=new HashSet<Integer>();
   for(int i=0;i<8;i++){var slice=f.slice(items,2);assert slice.size()==2;seen.addAll(slice);}assert seen.size()==16;
   var prefix=ContinuousRoute.prefix(new VoxelTerrain.Cell(0,0,0),new VoxelTerrain.Cell(20,0,5),true,5);
   assert prefix.size()==6&&prefix.get(5).equals(new VoxelTerrain.Cell(5,0,0));
   assert ActionPose.at(ActionPresentation.ATTACK,16).equals(ActionPose.at(ActionPresentation.ATTACK,24));
   assert ActionPose.at(ActionPresentation.IDLE,0)==null;
   for(var p:ActionPresentation.values())if(p!=ActionPresentation.IDLE){var first=ActionPose.at(p,0);var peak=ActionPose.at(p,4);assert Float.isFinite(first.mainX())&&first.mainX()!=peak.mainX();}
   System.out.println("M60cCoordinationSmoke OK");
 }
}
