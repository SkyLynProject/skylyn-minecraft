package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class AidProductionAdvisorSmoke {
 static RuleCatalog.Ingredient in(String x,int n){return new RuleCatalog.Ingredient(Set.of(x),n);}
 public static void main(String[] args){
  var log=new RuleCatalog.Recipe("plank",List.of(in("log",1)),"plank",4,"table");
  var stick=new RuleCatalog.Recipe("stick",List.of(in("plank",1),in("plank",1)),"stick",4,"table");
  var pick=new RuleCatalog.Recipe("pick",List.of(in("iron",1),in("iron",1),in("iron",1),in("stick",1),in("stick",1)),"pick",1,"table");
  var heat=new RuleCatalog.Recipe("smelt#1",List.of(in("raw",1),in("coal",1)),"iron",1,"furnace");
  var index=new Index(new RuleCatalog("native",List.of(log,stick,pick)),new RuleCatalog("small",List.of(log,stick)),List.of(heat));
  var owner=UUID.randomUUID();var req=new PlayerAidRequest(owner,"equipment","pick",1,100);
  var replacement=new PlayerAidRequest(owner,"equipment","pick",1,100);
  var goal=PlayerAidAdvisor.goal(req);
  assert PlayerAidAdvisor.matches(goal,req)&&!PlayerAidAdvisor.matches(goal,replacement);
  assert PlayerAidAdvisor.productionAllowed(DelegationProfile.FULL,req);
  assert PlayerAidAdvisor.productionAllowed(DelegationProfile.PRODUCTION,req);
  assert !PlayerAidAdvisor.productionAllowed(DelegationProfile.LOGISTICS,req)&&DelegationProfile.LOGISTICS.permits(goal);
  assert !PlayerAidAdvisor.productionAllowed(DelegationProfile.FOOD,req);
  assert PlayerAidAdvisor.productionAllowed(DelegationProfile.FOOD,new PlayerAidRequest(owner,"food",null,4,100));
  assert !PlayerAidAdvisor.productionAllowed(DelegationProfile.GUARD,req);
  assert allows(goal,new Option(WorkDirector.Kind.HAUL,"equipment","player-aid",false,false));
  assert !allows(goal,new Option(WorkDirector.Kind.PRODUCE,"equipment","pick",false,false)); // native step needs separately scoped advice
  assert PlayerAidAdvisor.target(1,1).orElseThrow()==2;
  assert PlayerAidAdvisor.target(64,1).isEmpty();
  var root=new Root(goal.key(),"pick",2,84);
  var floors=Map.of("raw",1,"coal",1,"log",1,"iron",1,"plank",1);
  var have=Map.of("raw",8,"coal",8,"log",3,"pick",1);
  var plan=RecipeNeedAdvisor.plan(index,have,List.of(),true,true,root,5000,floors);
  assert plan.status()==Status.FOUND:plan;
  assert plan.steps().stream().anyMatch(x->x.mode()==Mode.SMELT);
  assert plan.steps().stream().anyMatch(x->x.reference().equals("stick"));
  assert plan.steps().get(plan.steps().size()-1).item().equals("pick");
  assert plan.heldRequired().get("raw")<=7&&plan.heldRequired().get("coal")<=7&&plan.heldRequired().get("log")<=2;
  var finalStep=plan.steps().get(plan.steps().size()-1);
  assert bindCraft(pick,finalStep).orElseThrow().equals(List.of("iron","iron","iron","stick","stick"));
  assert bindCraft(pick,new Step(Mode.CRAFT,"pick",1,"pick",true,List.of("coal","stick"))).isEmpty();
  assert bindCraft(pick,new Step(Mode.CRAFT,"pick",2,"pick",true,List.of("iron","stick"))).isEmpty();
  assert RecipeNeedAdvisor.plan(index,Map.of("raw",1,"coal",1,"log",3,"pick",1),List.of(),true,true,root,5000,floors).status()==Status.NO_PLAN;
  assert RecipeNeedAdvisor.plan(index,have,List.of(),true,false,root,5000,floors).missing().contains("station:furnace");
  assert RecipeNeedAdvisor.plan(index,have,List.of(),false,true,root,5000,floors).missing().contains("station:table");
  assert PlayerAidAdvisor.canConsume(Map.of("coal",2),Map.of("coal",1),Map.of("coal",1));
  assert !PlayerAidAdvisor.canConsume(Map.of("coal",2),Map.of("coal",1),Map.of("coal",2));
  var grouped=new RuleCatalog.Recipe("same",List.of(in("raw",1),in("raw",1)),"product",1,"table");
  var gidx=new Index(new RuleCatalog("a",List.of(grouped)),new RuleCatalog("b",List.of(grouped)));
  var gplan=RecipeNeedAdvisor.plan(gidx,Map.of("raw",3),List.of(),true,false,new Root("test","product",1,0),1000,Map.of("raw",1));
  assert gplan.status()==Status.FOUND&&bindCraft(grouped,gplan.first().orElseThrow()).orElseThrow().equals(List.of("raw","raw"));
  assert RecipeNeedAdvisor.plan(gidx,Map.of("raw",2),List.of(),true,false,new Root("test","product",1,0),1000,Map.of("raw",1)).status()==Status.NO_PLAN;
  System.out.println("AidProductionAdvisorSmoke OK");
 }
}
