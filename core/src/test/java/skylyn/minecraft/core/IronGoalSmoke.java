package skylyn.minecraft.core;
import java.util.*;
public class IronGoalSmoke {
 public static void main(String[] args){
 var a=ToolGoalRules.plan(Map.of(),"minecraft:iron_pickaxe",true);
 if(!a.status().equals("FOUND"))throw new AssertionError(a);
 var items=a.actions().stream().map(ResourcePlanner.Action::item).toList();
 if(items.indexOf("minecraft:stone_pickaxe")<0||items.indexOf("minecraft:stone_pickaxe")>=items.indexOf("minecraft:raw_iron")||items.indexOf("minecraft:iron_ingot")>=items.indexOf("minecraft:iron_pickaxe"))throw new AssertionError(a);
 if(ToolGoalRules.plan(Map.of(),"minecraft:iron_pickaxe",false).status().equals("FOUND"))throw new AssertionError();
 System.out.println("PASS: iron dependency order and missing furnace");
 }
}
