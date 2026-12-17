package skylyn.minecraft.core;
import java.util.*;
public class ToolGoalSmoke {
 public static void main(String[] args){
 String goal="minecraft:stone_pickaxe";var a=ToolGoalRules.plan(Map.of(),goal);
 if(!a.status().equals("FOUND")||!a.actions().get(0).item().equals("minecraft:oak_log"))throw new AssertionError(a);
 var f=new ReplanController(goal,1,64);if(!f.accept(0,a)||!f.submitted(0))throw new AssertionError();
 f.effect(0,Map.of("minecraft:oak_log",1));
 var b=ToolGoalRules.plan(Map.of("minecraft:oak_log",1),goal);
 if(!f.accept(1,b)||f.accept(0,a))throw new AssertionError();
 if(!ToolGoalRules.plan(Map.of(goal,1),goal).actions().isEmpty())throw new AssertionError();
 System.out.println("PASS: stone goal dependency plan, observed replanning, stale revision, existing goal");
 }
}
