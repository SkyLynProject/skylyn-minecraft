package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.TechnologyProgress.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

public final class FurnaceMaterialPolicySmoke {
 static RuleCatalog.Ingredient in(String item,int n){return new RuleCatalog.Ingredient(Set.of(item),n);}
 public static void main(String[] args){
   var forge=new SettlementPolicy.Goal(SettlementPolicy.Purpose.FACILITY,"furnace",1,88,false,1,1);
   var survey=new SettlementPolicy.Goal(SettlementPolicy.Purpose.SURVEY,"frontier",1,68,false,1);
   var low=Map.of("minecraft:cobblestone",2);
   var enough=Map.of("minecraft:cobblestone",8);
   // Deficit focus: legal cobblestone acquisition is admitted; unrelated wood is not admitted via generic materials.
   assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:cobblestone","minerals",low);
   assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:oak_log","materials",low);
   assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.PICKUP,"minecraft:birch_log","materials",low);
   assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.HAUL,"minecraft:oak_planks","materials",low);
   // Production, facility, mine, survey and safety action kinds are not ordinary material acquisition.
   assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.PRODUCE,"minecraft:furnace",null,low);
   assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.FACILITY,"minecraft:furnace",null,low);
   assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.LIGHT,null,null,low);
   // At the full 8 cobblestone target, ordinary acquisition stops and the native recipe can run.
   assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:cobblestone","minerals",enough);
   assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:oak_log","materials",enough);
   // Other goals, stages and profiles retain existing policy.
   assert furnaceMaterialAllowed(true,survey,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:oak_log","materials",low);
   assert furnaceMaterialAllowed(true,forge,Stage.STONE,WorkDirector.Kind.ACQUIRE,"minecraft:oak_log","materials",low);
   assert furnaceMaterialAllowed(false,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,"minecraft:oak_log","materials",low);
   // Retention reserves the remaining cobblestone recipe deficit for ordinary support/terrain use only.
   assert furnaceRetention(true,Stage.FURNACE,"minecraft:cobblestone",low,false)==6;
   assert furnaceRetention(true,Stage.FURNACE,"minecraft:cobblestone",Map.of("minecraft:cobblestone",3),false)==5;
   assert furnaceRetention(true,Stage.FURNACE,"minecraft:cobblestone",enough,false)==0;
   assert furnaceRetention(true,Stage.FURNACE,"minecraft:cobblestone",low,true)==0;
   assert furnaceRetention(true,Stage.FURNACE,"minecraft:dirt",low,false)==0;
   assert furnaceRetention(true,Stage.STONE,"minecraft:cobblestone",low,false)==0;
   assert furnaceRetention(false,Stage.FURNACE,"minecraft:cobblestone",low,false)==0;
   // With 8 cobblestone and a real table, recipe advice enters native furnace crafting, not more acquisition.
   var furnaceRecipe=new RuleCatalog.Recipe("minecraft:furnace",List.of(in("minecraft:cobblestone",8)),"minecraft:furnace",1,"table");
   var idx=new Index(new RuleCatalog("native",List.of(furnaceRecipe)),new RuleCatalog("small",List.of()),List.of());
   var plan=RecipeNeedAdvisor.plan(idx.technologyView(),Map.of("minecraft:cobblestone",8),List.of(),true,false,new Root("FACILITY:furnace","minecraft:furnace",1,88),4000);
   assert plan.status()==Status.FOUND : plan;
   assert plan.first().orElseThrow().mode()==Mode.CRAFT : plan;
   System.out.println("FurnaceMaterialPolicySmoke OK");
 }
}
