package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class RecipeNeedAdvisorSmoke {
 static RuleCatalog.Ingredient in(String x,int n){return new RuleCatalog.Ingredient(Set.of(x),n);}
 public static void main(String[] args){
  var plank=new RuleCatalog.Recipe("custom:2planks",List.of(in("log",1)),"board",2,"table");
  var stick=new RuleCatalog.Recipe("custom:rod",List.of(in("board",2)),"rod",4,"table");
  var tool=new RuleCatalog.Recipe("custom:tool",List.of(in("board",3),in("rod",2)),"tool",1,"table");
  var index=new Index(new RuleCatalog("native",List.of(plank,stick,tool)),new RuleCatalog("small",List.of(plank,stick)));
  var root=new Root("EQUIP:tool","tool",1,0);
  var sources=List.of(new Source("a","log",1),new Source("b","log",2));
  var a=plan(index,Map.of(),sources,true,root,1000);
  assert a.status()==Status.FOUND && a.steps().get(0).mode()==Mode.ACQUIRE && a.steps().get(0).reference().equals("a");
  assert a.steps().stream().filter(x->x.mode()==Mode.ACQUIRE).mapToInt(Step::quantity).sum()==3;
  assert a.steps().get(a.steps().size()-1).table();
  assert plan(index,Map.of(),List.of(new Source("a","log",1)),true,root,1000).status()==Status.NO_PLAN;
  assert plan(index,Map.of(),sources,false,root,1000).missing().contains("station:table");
  assert plan(index,Map.of("tool",1),List.of(),true,root,100).status()==Status.ALREADY;
  assert plan(index,Map.of(),sources,true,root,1).status()==Status.LIMITED;
  var b=plan(index,Map.of("log",3),List.of(),true,root,1000);
  assert b.status()==Status.FOUND&&b.first().orElseThrow().mode()==Mode.CRAFT&&!b.first().orElseThrow().table();
  var cycle=new RuleCatalog.Recipe("cycle",List.of(in("cycle",1)),"cycle",2,"table");
  assert plan(new Index(new RuleCatalog("x",List.of(cycle)),new RuleCatalog("y",List.of(cycle))),Map.of(),List.of(),true,new Root("x","cycle",1,0),100).status()==Status.NO_PLAN;
  System.out.println("RecipeNeedAdvisorSmoke OK — detached native-shaped dependency path, finite sources, stations, cycles, budget");
 }
}
