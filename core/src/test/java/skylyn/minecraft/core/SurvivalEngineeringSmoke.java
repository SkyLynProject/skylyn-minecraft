package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class SurvivalEngineeringSmoke {
 public static void main(String[] args){
   assert SurvivalEngineering.shelterMaterial(Map.of("minecraft:oak_planks",10,"minecraft:cobblestone",2,"minecraft:diamond",64)).equals("minecraft:oak_planks");
   assert !SurvivalEngineering.isShelterMaterial("minecraft:diamond");
   assert SurvivalEngineering.riskTime(12000)&&!SurvivalEngineering.riskTime(6000)&&SurvivalEngineering.riskTime(36000);
   assert SurvivalEngineering.shelterPriority(12000)>SurvivalEngineering.shelterPriority(6000);
   assert SurvivalEngineering.lightPriority(12000)>SurvivalEngineering.lightPriority(6000);
   var anchor=new Cell(0,64,0);
   for(var plan:WorkshopShelter.candidates(anchor,"minecraft:birch_planks")){
     var p=new EngineeringProject(plan.work());
     assert p.materials().get("minecraft:birch_planks")==30;
     assert p.pending().stream().noneMatch(w->w.cell().equals(plan.entrance())||w.cell().equals(plan.entrance().offset(0,1,0)));
     var w=p.pending().get(0);
     assert !p.observed(p.id(),w.cell(),w.expected(),"minecraft:cobblestone",1);
     assert !p.observed(p.id(),w.cell(),w.expected(),w.result(),0);
     assert p.observed(p.id(),w.cell(),w.expected(),w.result(),1);
   }
   var mine=new MineSitePlan(anchor,1,0,true);
   assert mine.completedStands().equals(List.of(anchor));
   for(int i=0;i<3;i++)assert mine.observed(mine.id(),mine.next().orElseThrow(),true);
   assert mine.completedStands().equals(List.of(anchor,new Cell(1,63,0)));
   var memory=new DirectedWorkMemory();
   assert memory.allowed("a",0)&&!memory.observe("a",10,false)&&memory.allowed("a",10);
   assert memory.observe("a",20,false)&&!memory.allowed("a",219)&&memory.allowed("b",30);
   assert memory.allowed("a",220);
   assert !memory.observe("a",230,false)&&!memory.observe("a",240,true)&&!memory.observe("a",250,false)&&memory.allowed("a",251);
   System.out.println("PASS: native-material intent geometry, day-risk preference, mine completed stands and temporary lead backoff");
 }
}
