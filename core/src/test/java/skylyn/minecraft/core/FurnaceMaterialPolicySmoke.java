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
   // Independent stock oracle: protect the actual recipe inputs, permit surplus, and
   // request the real missing amount at a warehouse at every intermediate stock.
   final String cobble="minecraft:cobblestone";
   for(int held=0;held<=64;held++){
     var stock=held==0?Map.<String,Integer>of():Map.of(cobble,held);
     int floor=furnaceRetention(true,Stage.FURNACE,cobble,stock,false);
     int missing=Math.max(0,8-held),free=Math.max(0,held-8);
     assert floor==8 : "held="+held+" floor="+floor;
     assert mineralDeficit(Stage.FURNACE,stock)==missing;
     assert new SupportMaterialAdvisor.Stock(cobble,held,floor,true).available()==free;
     assert SettlementPolicy.excess(held,floor,64)==free;
     assert SettlementPolicy.withdrawalNeed(held,floor,0)==missing;
     assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,cobble,"minerals",stock)==(missing>0);
     assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.PICKUP,cobble,"minerals",stock)==(missing>0);
     assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.HAUL,cobble,"minerals",stock)==(missing>0);
     int safetyFloor=furnaceRetention(true,Stage.FURNACE,cobble,stock,true);
     assert safetyFloor==0;
     assert new SupportMaterialAdvisor.Stock(cobble,held,safetyFloor,true).available()==held;
     for(var stage:Stage.values())if(stage!=Stage.FURNACE)
       assert furnaceRetention(true,stage,cobble,stock,false)==0;
     assert furnaceRetention(true,Stage.FURNACE,"minecraft:dirt",stock,false)==0;
     assert furnaceRetention(false,Stage.FURNACE,cobble,stock,false)==0;
     // A crafted furnace is still not a placed facility: stop collecting its recipe
     // material, retain the placement goal, allow excess cobble for valid support.
     var prepared=Map.of(cobble,held,"minecraft:furnace",1);
     assert furnacePrepared(prepared);
     assert furnaceRetention(true,Stage.FURNACE,cobble,prepared,false)==0;
     assert mineralDeficit(Stage.FURNACE,prepared)==0;
     assert !furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,cobble,"minerals",prepared);
     assert furnaceMaterialAllowed(true,forge,Stage.FURNACE,WorkDirector.Kind.FACILITY,"minecraft:furnace","furnace",prepared);
   }
   assert stage(true,true,true,false,false)==Stage.FURNACE;
   assert goal(Stage.FURNACE).orElseThrow().key().equals("FACILITY:furnace");
   assert stage(true,true,true,true,false)==Stage.IRON;
   // The R2 gate cannot impose new stock/tool reads on unrelated goals or actions.
   assert furnaceMaterialRelevant(true,forge,WorkDirector.Kind.ACQUIRE,cobble,"minerals");
   assert !furnaceMaterialRelevant(false,forge,WorkDirector.Kind.ACQUIRE,cobble,"minerals");
   assert !furnaceMaterialRelevant(true,survey,WorkDirector.Kind.ACQUIRE,cobble,"minerals");
   assert !furnaceMaterialRelevant(true,forge,WorkDirector.Kind.PRODUCE,"minecraft:furnace","furnace");
   assert !furnaceMaterialRelevant(true,forge,WorkDirector.Kind.ACQUIRE,null,"minerals");
   assert !furnaceMaterialRelevant(true,null,WorkDirector.Kind.ACQUIRE,cobble,"minerals");
   assert furnaceMaterialAllowed(false,forge,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,cobble,"minerals",null);
   assert furnaceMaterialAllowed(true,survey,Stage.FURNACE,WorkDirector.Kind.ACQUIRE,cobble,"minerals",null);
   assert furnaceMaterialAllowed(true,forge,Stage.STONE,WorkDirector.Kind.ACQUIRE,cobble,"minerals",null);
   // The existing safety gate can consume what is actually held, but the recipe-only
   // bypass must never discard unrelated retention or apply to non-safety activity.
   assert bypassFurnaceRecipeRetention(true,forge,cobble,true);
   assert !bypassFurnaceRecipeRetention(true,forge,cobble,false);
   assert !bypassFurnaceRecipeRetention(false,forge,cobble,true);
   assert !bypassFurnaceRecipeRetention(true,survey,cobble,true);
   assert !bypassFurnaceRecipeRetention(true,forge,"minecraft:dirt",true);
   assert !bypassFurnaceRecipeRetention(true,null,cobble,true);
   // With 8 cobblestone and a real table, recipe advice enters native furnace crafting, not more acquisition.
   var furnaceRecipe=new RuleCatalog.Recipe("minecraft:furnace",List.of(in("minecraft:cobblestone",8)),"minecraft:furnace",1,"table");
   var idx=new Index(new RuleCatalog("native",List.of(furnaceRecipe)),new RuleCatalog("small",List.of()),List.of());
   var plan=RecipeNeedAdvisor.plan(idx.technologyView(),Map.of("minecraft:cobblestone",8),List.of(),true,false,new Root("FACILITY:furnace","minecraft:furnace",1,88),4000);
   assert plan.status()==Status.FOUND : plan;
   assert plan.first().orElseThrow().mode()==Mode.CRAFT : plan;
   System.out.println("FurnaceMaterialPolicySmoke OK");
 }
}
