package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class ActionEconomySmoke {
 public static void main(String[] args){
  var mission=UUID.randomUUID();var budget=new MissionProgressBudget();
  assert budget.approach(mission,"lead",20,15,5);
  assert budget.approach(mission,"lead",15,10,5);
  assert !budget.approach(mission,"lead",10,15,5);
  assert !budget.approach(mission,"lead",15,10,5);
  assert !budget.approach(mission,"lead",10,9.9,4);
  assert budget.approach(mission,"lead",10,7,4);
  assert !budget.approach(mission,"lead",7,6,0);
  var flat=new VoxelTerrain.Cell(4,64,0);var high=new VoxelTerrain.Cell(0,68,0);var origin=new VoxelTerrain.Cell(0,64,0);
  assert ExpeditionHints.approachCost(origin,high)>ExpeditionHints.approachCost(origin,flat);
  assert IdleWorkAdvisor.awaitAdvice(true,false,109,100);
  assert !IdleWorkAdvisor.awaitAdvice(true,false,110,100);
  assert !IdleWorkAdvisor.awaitAdvice(true,true,101,100);
  assert !IdleWorkAdvisor.awaitAdvice(false,false,101,100);
  var items=new ArrayList<String>();for(int i=0;i<80;i++)items.add("stone:"+i);
  items.add("log:0");items.add("seed:0");
  var sample=WorkDirector.diversePrefix(items,x->x.split(":")[0],64);
  assert sample.size()==64&&sample.contains("log:0")&&sample.contains("seed:0")&&sample.get(0).equals("stone:0");
  var plank=new RuleCatalog.Recipe("plank",List.of(new RuleCatalog.Ingredient(Set.of("log"),1)),"plank",4,"table");
  var table=new RuleCatalog.Recipe("table",List.of(new RuleCatalog.Ingredient(Set.of("plank"),4)),"table",1,"table");
  var catalog=new RuleCatalog("r",List.of(plank,table));
  var index=new Index(catalog,catalog);
  var root=new Root("FACILITY:table","table",1,105);
  var plan=RecipeNeedAdvisor.plan(index,Map.of(),List.of(new Source("tree","log",1)),false,root,2000);
  assert plan.status()==Status.FOUND&&plan.steps().size()==3:plan;
  var intent=new LocalProductionPlan(mission,plan,0);
  var step=intent.suffix().first().orElseThrow();
  assert !intent.advance(index,step,Map.of(),Map.of(),1);
  assert intent.advance(index,step,Map.of(),Map.of("log",1),1);
  step=intent.suffix().first().orElseThrow();
  assert intent.advance(index,step,Map.of("log",1),Map.of("plank",4),2);
  step=intent.suffix().first().orElseThrow();
  assert intent.advance(index,step,Map.of("plank",4),Map.of("table",1),3);
  assert intent.suffix().steps().isEmpty();
  System.out.println("PASS: lead progress without cycling, bounded advice grace, diverse evidence, detached empty-hand recipe effects");
 }
}
