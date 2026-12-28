package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.TechnologyProgress.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

public final class TechnologyProgressSmoke {
 static RuleCatalog.Ingredient in(String item,int n){return new RuleCatalog.Ingredient(Set.of(item),n);}
 public static void main(String[] args){
   assert stage(false,false,false,false,false)==Stage.TABLE;
   assert stage(true,false,false,false,false)==Stage.WOOD;
   assert stage(true,true,false,false,false)==Stage.STONE;
   assert stage(true,true,true,false,false)==Stage.FURNACE;
   assert stage(true,true,true,true,false)==Stage.IRON; // stone capability isn't iron pick possession
   assert stage(true,true,true,true,true)==Stage.COMPLETE;
   for(var s:Stage.values())goal(s).ifPresent(g->{
     assert DelegationProfile.TECHNOLOGY.permits(g);
     assert DelegationProfile.FULL.permits(g);
   });
   assert goal(Stage.COMPLETE).isEmpty();
   assert pickRoot(goal(Stage.IRON).orElseThrow()).orElseThrow().equals(IRON_PICK);
   assert mineralDeficit(Stage.STONE,Map.of("minecraft:cobblestone",2))==1;
   assert mineralDeficit(Stage.FURNACE,Map.of("minecraft:cobblestone",3))==5;
   assert mineralDeficit(Stage.IRON,Map.of("minecraft:cobblestone",64))==4;
   assert neededMineral(Stage.IRON,"minecraft:coal",Map.of());
   assert neededMineral(Stage.IRON,"minecraft:raw_iron",Map.of());
   assert !neededMineral(Stage.IRON,"minecraft:cobblestone",Map.of());
   assert !neededMineral(Stage.IRON,"minecraft:raw_iron",Map.of("minecraft:raw_iron",3));
   var stone=new RuleCatalog.Recipe("minecraft:stone_pickaxe",
       List.of(new RuleCatalog.Ingredient(Set.of("minecraft:cobblestone","minecraft:cobbled_deepslate"),3),in("minecraft:stick",2)),
       "minecraft:stone_pickaxe",1,"table");
   assert cobbleRecipe(stone).orElseThrow().inputs().get(0).alternatives().equals(Set.of("minecraft:cobblestone"));
   var raw=new RuleCatalog.Recipe("minecraft:iron_from_raw#3",List.of(in("minecraft:raw_iron",3),
       new RuleCatalog.Ingredient(Set.of("minecraft:coal","minecraft:charcoal"),1)),"minecraft:iron_ingot",3,"furnace");
   var ore=new RuleCatalog.Recipe("minecraft:iron_from_ore#3",List.of(in("minecraft:iron_ore",3),in("minecraft:coal",1)),"minecraft:iron_ingot",3,"furnace");
   var pick=new RuleCatalog.Recipe("minecraft:iron_pickaxe",List.of(in("minecraft:iron_ingot",3),in("minecraft:stick",2)),IRON_PICK,1,"table");
   var idx=new Index(new RuleCatalog("native",List.of(pick)),new RuleCatalog("small",List.of()),List.of(raw,ore));
   var tech=idx.technologyView();assert tech.revision().equals(idx.revision());
   assert coalIron(ore).isEmpty();
   assert coalIron(raw).orElseThrow().inputs().get(1).alternatives().equals(Set.of("minecraft:coal"));
   var root=new Root("EQUIP:iron_pickaxe",IRON_PICK,1,88);
   var stock=Map.of("minecraft:raw_iron",3,"minecraft:coal",1,"minecraft:stick",2);
   var plan=RecipeNeedAdvisor.plan(tech,stock,List.of(),true,true,root,4000);
   assert plan.status()==Status.FOUND : plan;
   assert plan.first().orElseThrow().mode()==Mode.SMELT;
   assert plan.first().orElseThrow().reference().equals(raw.id());
   assert plan.steps().get(plan.steps().size()-1).item().equals(IRON_PICK);
   assert RecipeNeedAdvisor.plan(tech,Map.of("minecraft:raw_iron",3,"minecraft:charcoal",1,"minecraft:stick",2),List.of(),true,true,root,4000).status()!=Status.FOUND;
   assert RecipeNeedAdvisor.plan(idx,Map.of("minecraft:raw_iron",3,"minecraft:charcoal",1,"minecraft:stick",2),List.of(),true,true,root,4000).status()==Status.FOUND;
   assert RecipeNeedAdvisor.plan(tech,stock,List.of(),true,false,root,4000).status()!=Status.FOUND;
   System.out.println("TechnologyProgressSmoke OK");
 }
}
