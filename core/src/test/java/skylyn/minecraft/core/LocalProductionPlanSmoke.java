package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class LocalProductionPlanSmoke {
 static RuleCatalog.Ingredient in(String x,int n){return new RuleCatalog.Ingredient(Set.of(x),n);}
 public static void main(String[] args){
  var board=new RuleCatalog.Recipe("board",List.of(in("log",1)),"board",4,"table");
  var tool=new RuleCatalog.Recipe("hoe",List.of(in("board",2)),"hoe",1,"table");
  var idx=new Index(new RuleCatalog("native",List.of(board,tool)),new RuleCatalog("small",List.of(board)));
  var goal=new Root("cultivate","hoe",1,1);
  var sources=List.of(new Source("tree","log",1));
  var advice=plan(idx,Map.of(),sources,true,goal,1000);
  assert advice.status()==Status.FOUND;
  assert revalidate(idx,advice,Map.of(),sources,true,false).isPresent();
  assert revalidate(idx,advice,Map.of(),List.of(),true,false).isEmpty();
  assert revalidate(idx,advice,Map.of(),sources,false,false).isEmpty();
  var mission=UUID.randomUUID();var plan=new LocalProductionPlan(mission,advice,0);
  var first=advice.first().orElseThrow();
  assert !plan.advance(idx,first,Map.of(),Map.of(),1);
  assert plan.advance(idx,first,Map.of(),Map.of("log",1),1);
  assert plan.keep("log",1)==1;
  assert plan.refresh(idx,Map.of("log",1),List.of(),true,false,2);
  var craft=plan.suffix().first().orElseThrow();
  assert !plan.advance(idx,craft,Map.of("log",1),Map.of("log",1,"board",4),3);
  assert plan.advance(idx,craft,Map.of("log",1),Map.of("board",4),3);
  assert plan.keep("board",4)==2;
  assert !plan.refresh(idx,Map.of("board",1),List.of(),true,false,4);
  assert plan.refresh(idx,Map.of("board",4),List.of(),true,false,4);
  assert plan.advance(idx,plan.suffix().first().orElseThrow(),Map.of("board",4),Map.of("board",2,"hoe",1),5);
  assert plan.suffix().steps().isEmpty()&&plan.keep("board",2)==0;
  assert !plan.live(UUID.randomUUID(),5)&&!plan.live(mission,206);
  var duplicate=new Advice(advice.revision(),goal,Status.PARTIAL,List.of(first,first),Set.of(),0,Map.of());
  assert revalidate(idx,duplicate,Map.of(),sources,true,false).isEmpty();
  System.out.println("PASS: observed plan continuation, intermediate retention, stale sources/stations, partial/failed effects and mission expiry");
 }
}
