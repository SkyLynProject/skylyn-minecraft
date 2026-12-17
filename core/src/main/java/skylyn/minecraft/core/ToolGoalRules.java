package skylyn.minecraft.core;
import java.util.*;
public final class ToolGoalRules {
 private static String k(String s){return "minecraft:"+s;}
 private static RuleCatalog.Ingredient in(String s,int n){return new RuleCatalog.Ingredient(Set.of(k(s)),n);}
 public static RuleCatalog catalog(){return new RuleCatalog("restricted-tool-goal-v1",List.of(
 new RuleCatalog.Recipe("planks",List.of(in("oak_log",1)),k("oak_planks"),4,"table"),
 new RuleCatalog.Recipe("table",List.of(in("oak_planks",4)),k("crafting_table"),1,"table"),
 new RuleCatalog.Recipe("furnace",List.of(in("cobblestone",8)),k("furnace"),1,"table"),
 new RuleCatalog.Recipe("sticks",List.of(in("oak_planks",2)),k("stick"),4,"table"),
 new RuleCatalog.Recipe("wood_pick",List.of(in("oak_planks",3),in("stick",2)),k("wooden_pickaxe"),1,"table"),
 new RuleCatalog.Recipe("stone_pick",List.of(in("cobblestone",3),in("stick",2)),k("stone_pickaxe"),1,"table"),
 new RuleCatalog.Recipe("iron_pick",List.of(in("iron_ingot",3),in("stick",2)),k("iron_pickaxe"),1,"table"),
 new RuleCatalog.Recipe("smelt_iron",List.of(in("raw_iron",1),in("coal",1)),k("iron_ingot"),1,"furnace")
 ));}
 public static List<ResourcePlanner.Source> sources(){return List.of(
 new ResourcePlanner.Source("log",k("oak_log"),1,""),
 new ResourcePlanner.Source("stone",k("cobblestone"),1,k("wooden_pickaxe")),
 new ResourcePlanner.Source("coal",k("coal"),1,k("wooden_pickaxe")),
 new ResourcePlanner.Source("iron",k("raw_iron"),1,k("stone_pickaxe"))
 );}
 public static ResourcePlanner.Answer plan(Map<String,Integer> stock,String goal){
 return plan(stock,goal,false);
 }
 public static ResourcePlanner.Answer plan(Map<String,Integer> stock,String goal,boolean furnace){
 return ResourcePlanner.plan(catalog(),sources(),stock,furnace?Set.of("table","furnace"):Set.of("table"),goal,1,16000);
 }
}
