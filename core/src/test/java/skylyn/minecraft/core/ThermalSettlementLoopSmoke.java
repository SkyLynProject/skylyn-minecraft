package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

public final class ThermalSettlementLoopSmoke {
 public static void main(String[] args){for(int n:new int[]{4,16})simulate(n);System.out.println("ThermalSettlementLoopSmoke OK — isolated 4/16 actor synthetic batch, work during wait, confirmed upgrade");}
 private static void simulate(int n){
  var actors=new ArrayList<UUID>();for(int i=0;i<n;i++)actors.add(UUID.randomUUID());
  var owner=actors.get(0);var mission=UUID.randomUUID();
  var catalog=new Index(new RuleCatalog("r",List.of(new RuleCatalog.Recipe("native:tool",List.of(new RuleCatalog.Ingredient(Set.of("ingot"),3)),"tool",1,"table"))),new RuleCatalog("s",List.of()),List.of(new RuleCatalog.Recipe("native:heat#3",List.of(new RuleCatalog.Ingredient(Set.of("ore"),3),new RuleCatalog.Ingredient(Set.of("coal"),1)),"ingot",3,"furnace")));
  var root=new Root("EQUIP:deep_pick","tool",1,77);
  var initial=plan(catalog,Map.of("ore",3,"coal",1),List.of(),true,true,root,1200);
  assert initial.first().orElseThrow().mode()==Mode.SMELT;
  var tasks=new WorkDirector.Ledger();var load=new WorkDirector.Offer(WorkDirector.Kind.PRODUCE,"heat-load",90,0,true,true);
  var loading=tasks.start(owner,load,"furnace",0).orElseThrow();
  var heat=new HeatWork(owner,mission,new HeatWork.Spec("native:heat#3","ore","coal","ingot",3,200),0);
  assert tasks.finish(loading);
  var scout=new WorkDirector.Offer(WorkDirector.Kind.SCOUT,"observed leg",10,0,true,true);
  for(var a:actors){var unrelated=tasks.start(a,scout,null,10).orElseThrow();assert tasks.finish(unrelated);}
  assert plan(catalog,Map.of(),List.of(),true,false,root,1200).status()==Status.NO_PLAN;
  assert !heat.due(599)&&heat.due(600);
  assert heat.inspect(actors.get(1),true,0,3,0,600)==HeatWork.State.WAITING;
  var collect=tasks.start(owner,new WorkDirector.Offer(WorkDirector.Kind.PRODUCE,"heat-collect",110,0,true,true),"furnace",600).orElseThrow();
  assert heat.inspect(owner,true,0,3,0,600)==HeatWork.State.READY;
  assert heat.collect(owner,3,3)&&tasks.finish(collect);
  var upgraded=plan(catalog,Map.of("ingot",3),List.of(),true,true,root,1200);
  assert upgraded.first().orElseThrow().mode()==Mode.CRAFT;
 }
}
