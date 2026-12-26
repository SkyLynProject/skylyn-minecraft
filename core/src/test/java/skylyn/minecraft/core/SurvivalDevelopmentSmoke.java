package skylyn.minecraft.core;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class SurvivalDevelopmentSmoke {
 public static void main(String[] args){
   assert SurvivalDevelopment.plotTarget(false,8,0)==0;
   assert SurvivalDevelopment.plotTarget(false,true,8,0)==8;
   assert SurvivalDevelopment.plotTarget(false,false,8,0)==0;
   assert SurvivalDevelopment.plotTarget(false,true,2,3)==3;
   assert FoodSecurityAdvisor.cultivationPriority(79,0,16)==79;
   assert FoodSecurityAdvisor.cultivationPriority(79,192,16)==103;
   assert SurvivalDevelopment.plotTarget(true,8,0)==8;
   assert SurvivalDevelopment.plotTarget(false,8,3)==3;
   assert SurvivalDevelopment.plotTarget(true,2,3)==3;
   // G2-A7 call-site continuation: existing>0 is passed as observedWater; stale evidence must
   // not collapse an established farm's desired target. A cold start without water/bucket stays 0.
   assert SurvivalDevelopment.plotTarget(false,false||1>0,8,1)==8;
   assert SurvivalDevelopment.plotTarget(false,false||0>0,8,0)==0;
   assert SurvivalDevelopment.plotTarget(false,false,8,1)==1;
   var cell=new Cell(0,64,0);var forest=new ForestMemory();
   forest.removed(cell,"minecraft:oak_sapling",10,true);
   forest.planted(cell,"minecraft:oak_sapling",11);
   assert forest.opportunities(11).isEmpty();
   assert forest.plantedSites(11).size()==1;
   assert !forest.observeRegrowth(cell,"minecraft:birch_log",12);
   assert forest.observeRegrowth(cell,"minecraft:oak_log",12);
   assert forest.known(cell,"minecraft:oak_log",12)&&forest.plantedSites(12).isEmpty();
   forest.removed(cell,"minecraft:oak_sapling",13,true);
   forest.planted(cell,"minecraft:birch_sapling",14);
   assert forest.plantedSites(14).isEmpty();
   forest.planted(cell,"minecraft:oak_sapling",14);
   assert forest.observeLoss(cell,15)&&forest.plantedSites(15).isEmpty();
   assert SurvivalDevelopment.resourceLimit(0)==6;
   assert SurvivalDevelopment.resourceLimit(8)==8;
   var batch=new ResourceProcessAdvisor(cell,"minecraft:oak_log",8);
   for(int h=0;h<8;h++){
     var pos=cell.offset(0,h,0);
     assert batch.attempt(pos);
     assert batch.observedRemoval(pos);
   }
   assert batch.removedCount()==8&&batch.candidates().isEmpty();
   System.out.println("PASS: natural-water or bucket opportunity, real food deficit priority, detached regrowth observations, bounded eight-log stem");
 }
}
