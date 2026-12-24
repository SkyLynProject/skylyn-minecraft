package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class MineSitePlanSmoke{
 public static void main(String[] args){
   var entrance=new Cell(0,64,0);var p=new MineSitePlan(entrance,1,0);
   assert p.cells().size()==6&&p.service().equals(entrance);
   assert p.next().orElseThrow().equals(new Cell(1,65,0));
   assert !p.observed(UUID.randomUUID(),p.next().orElseThrow(),true);
   assert !p.observed(p.id(),p.cells().get(1),true);
   assert !p.observed(p.id(),p.cells().get(0),false);
   assert p.observed(p.id(),p.cells().get(0),true)&&p.service().equals(entrance);
   assert p.observed(p.id(),p.cells().get(1),true)&&p.service().equals(new Cell(1,64,0));
   assert !p.observed(p.id(),p.cells().get(1),true);
   for(int i=2;i<6;i++)assert p.observed(p.id(),p.cells().get(i),true);
   assert p.terminal()&&p.progress()==6;
   var q=new MineSitePlan(entrance,0,-1);q.block();assert q.terminal()&&q.next().isEmpty();
   var stairs=new MineSitePlan(entrance,1,0,true);
   var unfinished=stairs.cells().get(8);
   assert stairs.reserves(unfinished);
   for(int i=0;i<3;i++)assert stairs.observed(stairs.id(),stairs.cells().get(i),true);
   var completeStand=stairs.service();
   stairs.block();
   assert !stairs.reserves(unfinished);
   assert stairs.reserves(completeStand)&&stairs.reserves(completeStand.offset(0,-1,0));
   assert stairs.reserves(completeStand.offset(0,2,0));
   assert stairs.removed()==3&&!stairs.completed();
   System.out.println("PASS: exact excavation order, project identity, observed removal, service stand and stop");
 }
}
