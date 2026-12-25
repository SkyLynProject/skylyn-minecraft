package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class S01MiningSmoke {
 public static void main(String[] args){
   var mine=new MineSitePlan(new Cell(0,64,0),1,0,true);
   assert mine.extension(1,0).isEmpty(); // cannot mutate live suffix
   for(var c:mine.cells())assert mine.observed(mine.id(),c,true);
   var id=mine.id();var stands=mine.completedStands();var service=mine.service();
   var next=mine.extension(1,0);
   assert next.size()==3&&next.get(2).equals(service.offset(1,-1,0));
   assert !mine.extend(UUID.randomUUID(),1,0,next);
   assert !mine.extend(id,1,0,List.of(next.get(0)));
   assert mine.extend(id,1,0,next);
   assert mine.id().equals(id)&&mine.completedStands().equals(stands)&&mine.progress()==9&&mine.removed()==9;
   assert mine.next().orElseThrow().equals(next.get(0))&&!mine.terminal();
   for(var c:next)assert mine.observed(id,c,true);
   assert mine.completedStands().size()==5&&mine.service().y()==60;
   // Fail at a partially formed column, then retain the useful return route and turn.
   var failed=mine.extension(1,0);assert mine.extend(id,1,0,failed);
   assert mine.observed(id,failed.get(0),true);
   mine.block();var safe=mine.completedStands();
   assert mine.extension(1,0).isEmpty();
   var alternative=mine.extension(0,1);assert alternative.size()==3;
   assert mine.extend(id,0,1,alternative)&&mine.completedStands().equals(safe);
   assert mine.removed()==13&&mine.progress()==12; // old real cut not fake usable progress
   for(var c:alternative)assert mine.observed(id,c,true);
   while(mine.completedStands().size()-1<MineSitePlan.MAX_SECTIONS){
     var e=mine.extension(0,1);assert mine.extend(id,0,1,e);
     for(var c:e)assert mine.observedAir(id,c,true);
   }
   assert mine.extension(0,1).isEmpty()&&mine.completed()&&mine.service().y()==55;
   assert mine.removed()==16; // observed air is not credited as a cut
   var blocked=new MineSitePlan(new Cell(8,64,0),1,0,true);
   blocked.block();assert blocked.extension(0,1).isEmpty();
   var r=new ResourceRecovery();assert !r.shouldRecoverMineral(false);
   var drop=UUID.randomUUID();assert r.add(drop,1);
   assert r.shouldRecoverMineral(false)&&!r.shouldRecover(1,false)&&!r.shouldRecoverMineral(true);
   r.closeSliceExact(Map.of(drop,1));assert !r.shouldRecoverMineral(false)&&r.recovered()==1;
   System.out.println("S01-J: retained audited stands, bounded extension/redirection, exact geometry and first mineral recovery");
 }
}
