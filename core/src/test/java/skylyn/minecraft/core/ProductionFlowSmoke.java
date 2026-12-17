package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RuleCatalog.*;
public class ProductionFlowSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var rules=new RuleCatalog("r",List.of(new Recipe("planks",List.of(new Ingredient(Set.of("log"),1)),"plank",4,"table"),new Recipe("stick",List.of(new Ingredient(Set.of("plank"),2)),"stick",4,"table"),new Recipe("unrelated",List.of(new Ingredient(Set.of("stone"),1)),"button",1,"table")));
   var scope=ProductionScope.relevant(rules,"stick");check(scope.recipes().size()==2);
   var answer=ProductionAdvisor.find(scope,Map.of("log",1),Set.of("table"),"stick",4,100);
   var task=new ProductionTask("stick",4);check(!task.accept(1,answer));check(task.accept(0,answer));
   check(task.next().orElseThrow().recipe().equals("planks"));
   task.observe(0,true,0);check(task.state()==ProductionTask.State.EXECUTING);
   task.observe(0,true,4);check(task.state()==ProductionTask.State.EXECUTING);
   task.observe(1,true,4);check(task.state()==ProductionTask.State.COMPLETED);
   var failed=new ProductionTask("stick",4);failed.accept(0,answer);failed.observe(0,false,0);check(failed.state()==ProductionTask.State.BLOCKED);
   var cancelled=new ProductionTask("stick",4);cancelled.cancel();check(!cancelled.accept(0,answer));
   var grid=new CraftGrid(2,2,List.of("plank","","plank",""));check(grid.available(Map.of("plank",2)));check(!grid.available(Map.of("plank",1)));
   System.out.println("PASS: dependency scope, grid demand, stale revision, multi-step progress, observed completion, failure and cancellation");
 }
}
