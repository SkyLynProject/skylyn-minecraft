package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class EarlyDependencyTest {
 static RuleCatalog.Ingredient in(String k,int n){return new RuleCatalog.Ingredient(Set.of(k),n);}
 static RuleCatalog.Recipe recipe(String name,String item,int n,String station,RuleCatalog.Ingredient... in){return new RuleCatalog.Recipe(name,List.of(in),item,n,station);}
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  var plank=recipe("planks","planks",4,"personal",in("log",1));
  var sticks=recipe("sticks","stick",4,"personal",in("planks",2));
  var table=recipe("table","table",1,"personal",in("planks",4));
  var wood=recipe("wood","wood_pick",1,"table",in("planks",3),in("stick",2));
  var stone=recipe("stone","stone_pick",1,"table",in("cobble",3),in("stick",2));
  var furnace=recipe("furnace","furnace",1,"table",new RuleCatalog.Ingredient(Set.of("cobble","blackstone"),8));
  var index=new Index(new RuleCatalog("r",List.of(plank,sticks,table,wood,stone,furnace)),new RuleCatalog("small",List.of(plank,sticks,table)));
  int cases=0,restored=0;
  for(int held=0;held<=10;held++)for(int observed=0;observed<=10;observed++)for(int alt=0;alt<=10;alt++)for(boolean blocked:List.of(false,true))for(boolean station:List.of(false,true)){
   var stock=Map.of("cobble",held,"blackstone",alt);
   var sources=observed==0?List.<Source>of():List.of(new Source("visible","cobble",observed));
   boolean result=index.blockedSingleInput("furnace",stock,sources,blocked?Set.of("cobble"):Set.of(),station);
   boolean expected=station&&blocked&&held+observed<8&&alt<8;
   check(result==expected);cases++;
   // Old Host presence test suppresses the tool when there is any positive evidence.
   if(result&&(held+observed+alt>0))restored++;
  }
  check(!index.blockedSingleInput("furnace",Map.of(),List.of(new Source("same","cobble",1),new Source("same","cobble",1)),Set.of("cobble"),true));
  check(!index.blockedSingleInput("wood_pick",Map.of(),List.of(),Set.of("planks"),true));
  int demands=0;
  for(int held=0;held<=16;held++)for(int target=1;target<=16;target++)for(boolean visible:List.of(false,true))for(boolean missing:List.of(false,true)){
   var targets=missingMaterialTargets(Map.of("cobble",target),missing?Set.of("cobble"):Set.of("unknown"),Map.of("cobble",held),visible?List.of(new Source("local","cobble",1)):List.of());
   check(targets.equals(missing&&!visible&&held<target?Map.of("cobble",target):Map.of()));demands++;
  }
  // Each phase supplies only observed inventory/station evidence. No plan may
  // assume that a crafted table has been placed or that a tool creates stone.
  var tableRoot=new Root("facility:table","table",1,1);
  var woodRoot=new Root("facility:furnace","wood_pick",1,1);
  var stoneRoot=new Root("equip:stone","stone_pick",1,1);
  var furnaceRoot=new Root("facility:furnace","furnace",1,1);
  check(plan(index,Map.of(),List.of(new Source("tree","log",1)),false,false,tableRoot,2000).status()==Status.FOUND);
  check(plan(index,Map.of("log",2,"table",1),List.of(),false,false,woodRoot,2000).status()==Status.NO_PLAN);
  check(plan(index,Map.of("log",2),List.of(),true,false,woodRoot,2000).status()==Status.FOUND);
  check(plan(index,Map.of("wood_pick",1,"stick",2),List.of(),true,false,stoneRoot,2000).status()==Status.NO_PLAN);
  check(plan(index,Map.of("wood_pick",1,"stick",2),List.of(new Source("stone","cobble",3)),true,false,stoneRoot,2000).status()==Status.FOUND);
  var partial=Map.of("cobble",1,"log",2);
  check(plan(index,partial,List.of(),true,false,furnaceRoot,2000).status()==Status.NO_PLAN);
  check(index.blockedSingleInput("furnace",partial,List.of(),Set.of("cobble"),true));
  check(plan(index,partial,List.of(),true,false,woodRoot,2000).status()==Status.FOUND);
  check(plan(index,Map.of("cobble",1,"wood_pick",1),List.of(new Source("stone","cobble",6)),true,false,furnaceRoot,2000).status()==Status.NO_PLAN);
  var finalStock=Map.of("cobble",1,"wood_pick",1);var evidence=List.of(new Source("stone","cobble",7));
  var ready=plan(index,finalStock,evidence,true,false,furnaceRoot,2000);
  check(ready.status()==Status.FOUND&&ready.steps().size()==2&&ready.steps().get(0).quantity()==7);
  check(revalidate(index,ready,finalStock,evidence,true,false).isPresent());
  check(revalidate(index,ready,finalStock,evidence,false,false).isEmpty());
  System.out.println("PASS: "+cases+" furnace evidence combinations, "+restored+" partial-stock tool cases, "+demands+" material demand combinations; staged native-shaped chain");
 }
}
