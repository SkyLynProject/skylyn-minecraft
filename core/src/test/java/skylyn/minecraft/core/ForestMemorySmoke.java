package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class ForestMemorySmoke {
 public static void main(String[] args){
   var f=new ForestMemory();var p=new Cell(1,64,2);var log="minecraft:oak_log";var seed="minecraft:oak_sapling";
   assert !f.known(p,log,0);
   f.canopy(p,log,10);assert f.known(p,log,1210)&&!f.known(p,log,1211);
   assert !f.known(p,"minecraft:birch_log",11)&&!f.known(p.offset(0,1,0),log,11);
   f.removed(p,seed,12,false);assert !f.known(p,log,12)&&f.opportunities(12).isEmpty();
   f.removed(p,seed,20,true);assert f.pending(p,seed,21)&&!f.pending(p,"minecraft:birch_sapling",21);
   assert ForestMemory.sapling("minecraft:dark_oak_log")==null;
   assert ForestMemory.sapling("minecraft:mangrove_log")==null;
   assert ForestMemory.sapling(log).equals(seed);
   f.resolved(p);assert !f.pending(p,seed,22);
   f.removed(p,seed,30,true);assert f.opportunities(6031).isEmpty();
   var goal=new Goal(Purpose.REFOREST,"renewal",1,69,false,2);
   assert DelegationProfile.FULL.permits(goal)&&DelegationProfile.PRODUCTION.permits(goal)&&!DelegationProfile.FOOD.permits(goal)&&!DelegationProfile.EXPLORATION.permits(goal);
   assert allows(goal,new Option(WorkDirector.Kind.REPLANT,null,"sapling",false,false));
   assert !allows(goal,new Option(WorkDirector.Kind.ACQUIRE,"materials",null,false,false));
   assert ResourceProcessAdvisor.batchLimit("minecraft:cobblestone",99)==3&&ResourceProcessAdvisor.batchLimit("minecraft:cobbled_deepslate",0)==1;
   var batch=new ResourceProcessAdvisor(p,"minecraft:cobblestone",3);
   for(int i=0;i<3;i++){var q=p.offset(0,0,i);assert batch.attempt(q)&&batch.observedRemoval(q);}
   assert batch.candidates().isEmpty()&&!batch.attempt(p.offset(0,0,3));
   System.out.println("PASS: bounded exact natural evidence, observed stump renewal, scope and exposed stone batch budget");
 }
}
