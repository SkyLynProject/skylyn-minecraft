package skylyn.minecraft.core;
import java.util.*;
public class StationGoalSmoke {
 public static void main(String[] args){
 var t=ToolGoalRules.plan(Map.of(),"minecraft:crafting_table",false);
 if(!t.status().equals("FOUND")||!t.actions().get(0).item().equals("minecraft:oak_log"))throw new AssertionError(t);
 var f=ToolGoalRules.plan(Map.of(),"minecraft:furnace",false);
 if(!f.status().equals("FOUND")||f.actions().stream().filter(a->a.item().equals("minecraft:cobblestone")).mapToInt(ResourcePlanner.Action::count).sum()!=8)throw new AssertionError(f);
 System.out.println("PASS: table and furnace dependency goals");
 }
}
