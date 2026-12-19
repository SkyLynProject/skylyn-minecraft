package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class ContinuousRouteSmoke {
 public static void main(String[] args){
   var a=new Cell(0,0,0);var b=new Cell(1,0,0);var c=new Cell(2,0,0);
   assert ContinuousRoute.advance(a,b,c,b,true,false);
   assert !ContinuousRoute.advance(a,b,new Cell(1,0,1),b,true,false);
   assert !ContinuousRoute.advance(a,b,new Cell(2,1,0),b,true,false);
   assert !ContinuousRoute.advance(a,b,null,b,true,false);
   assert !ContinuousRoute.advance(a,b,c,b,false,true);
   assert ContinuousRoute.advance(a,b,null,b,true,true);
   assert ContinuousRoute.corridor(a,new Cell(2,0,2),true,6).size()==5;
   assert ContinuousRoute.corridor(a,new Cell(2,1,2),true,6).isEmpty();
   assert ContinuousRoute.corridor(a,new Cell(7,0,0),true,6).isEmpty();
   var cracks=new MiningProgress(10);
   for(int n=1;n<=10;n++){cracks.advance(true);assert cracks.crackStage()==Math.min(n,9);}
   assert cracks.submit();assert cracks.crackStage()==-1;
   var cancelled=new MiningProgress(20);cancelled.advance(true);cancelled.cancel();assert cancelled.crackStage()==-1;
   var r=new ContinuousRoute.Reservations();var first=UUID.randomUUID();var second=UUID.randomUUID();
   assert r.acquire("world:cell",first,0,10);
   assert !r.acquire("world:cell",second,1,10);
   r.release("world:cell",second);assert !r.free("world:cell",second,2);
   r.release("world:cell",first);assert r.acquire("world:cell",second,2,10);
   assert r.free("world:cell",first,11);
   var slots=SpawnBatchPlanner.offsets(16);
   assert slots.size()>=16&&new HashSet<>(slots).size()==slots.size();
   for(var p:slots)for(var q:slots)if(!p.equals(q))assert Math.abs(p.x()-q.x())+Math.abs(p.z()-q.z())>=2;
   assert ActionPresentation.fromId(999)==ActionPresentation.IDLE;
   for(var action:ActionPresentation.values())assert ActionPresentation.fromId(action.id())==action;
   System.out.println("ContinuousRouteSmoke OK");
 }
}
