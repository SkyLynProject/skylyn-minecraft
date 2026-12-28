package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class WorkToolAdvisorTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static RuleCatalog.Ingredient in(String key,int n){return new RuleCatalog.Ingredient(Set.of(key),n);}
 static RuleCatalog.Recipe recipe(String id,String key,int n,RuleCatalog.Ingredient... inputs){return new RuleCatalog.Recipe(id,List.of(inputs),key,n,"table");}
 public static void main(String[] args){
  int cases=0;
  for(String goal:List.of("SUPPLY:materials","SUPPLY:terrain","SUPPLY:food","SUPPLY:minerals","CULTIVATE:wheat"))
   for(int hunger=0;hunger<=20;hunger++)for(int remaining=0;remaining<=4;remaining++)
    for(boolean observed:List.of(false,true))for(boolean table:List.of(false,true))for(boolean ready:List.of(false,true))for(boolean recipe:List.of(false,true)){
     var roots=WorkToolAdvisor.roots(goal,50,hunger,remaining,observed,table,ready,k->recipe);
     boolean expected=WorkToolAdvisor.role(goal).isPresent()&&hunger>7&&remaining>0&&observed&&table&&!ready&&recipe;
     check(roots.size()==(expected?2:0));
     check(roots.stream().allMatch(r->r.goal().equals(goal)&&r.count()==1&&r.heldCraftOnly()));cases++;
    }
  check(!WorkToolAdvisor.effective(false,8,true));check(!WorkToolAdvisor.effective(true,8,false));
  check(!WorkToolAdvisor.effective(true,1,true));check(!WorkToolAdvisor.effective(true,Double.NaN,true));check(WorkToolAdvisor.effective(true,2,true));
  var planks=recipe("planks","planks",4,in("log",1));var stick=recipe("sticks","stick",4,in("planks",2));
  var woodAxe=recipe("wood_axe","minecraft:wooden_axe",1,in("planks",3),in("stick",2));
  var stoneAxe=recipe("stone_axe","minecraft:stone_axe",1,in("cobble",3),in("stick",2));
  var woodShovel=recipe("wood_shovel","minecraft:wooden_shovel",1,in("planks",1),in("stick",2));
  var stoneShovel=recipe("stone_shovel","minecraft:stone_shovel",1,in("cobble",1),in("stick",2));
  var index=new Index(new RuleCatalog("r",List.of(planks,stick,woodAxe,stoneAxe,woodShovel,stoneShovel)),new RuleCatalog("small",List.of(planks,stick)));
  var sources=List.of(new Source("nearby_log","log",8),new Source("nearby_rock","cobble",8));
  int plans=0,found=0;
  for(int logs=0;logs<=3;logs++)for(int plank=0;plank<=6;plank++)for(int sticks=0;sticks<=3;sticks++)for(int cobble=0;cobble<=4;cobble++){
   var stock=Map.of("log",logs,"planks",plank,"stick",sticks,"cobble",cobble);
   for(String goal:List.of("SUPPLY:materials","SUPPLY:terrain"))for(var root:WorkToolAdvisor.roots(goal,50,20,4,true,true,false,index.outputs()::contains)){
    var actual=plan(index,stock,sources,true,true,root,1000);
    var ordinary=plan(index,stock,List.of(),true,false,new Root(root.goal(),root.item(),1,root.preference()),1000);
    check((actual.status()==Status.FOUND)==(ordinary.status()==Status.FOUND&&ordinary.steps().size()<=WorkToolAdvisor.MAX_CRAFTS));
    if(actual.status()==Status.FOUND){check(WorkToolAdvisor.professionalPreparation(actual,goal));check(revalidate(index,actual,stock,sources,true,true).isPresent());found++;}
    check(actual.steps().stream().allMatch(s->s.mode()==Mode.CRAFT));plans++;
   }
  }
  var root=new Root("SUPPLY:materials","minecraft:wooden_axe",1,50,true);
  check(plan(index,Map.of(),sources,true,false,root,1000).status()==Status.NO_PLAN);
  check(incremental(index,Map.of(),sources,true,false,root,1000).status()==Status.NO_PLAN);
  var query=bounded(index,Map.of(),sources,true,false,List.of(root),Map.of(),true,1000,System.nanoTime()+1_000_000_000L);
  check(query.candidates().size()==1&&query.candidates().get(0).status()==Status.NO_PLAN);
  var ordinary=plan(index,Map.of(),sources,true,false,new Root(root.goal(),root.item(),1,50),1000);
  check(ordinary.status()==Status.FOUND&&ordinary.steps().stream().anyMatch(s->s.mode()==Mode.ACQUIRE));
  var forged=new Advice(ordinary.revision(),root,ordinary.status(),ordinary.steps(),ordinary.missing(),ordinary.explored(),ordinary.heldRequired());
  check(revalidate(index,forged,Map.of(),sources,true,false).isEmpty());
  check(!root.sameDemand(ordinary.root()));
  check(plan(index,Map.of("log",3),sources,false,false,root,1000).status()==Status.NO_PLAN);
  check(!WorkToolAdvisor.professionalPreparation(ordinary,root.goal()));
  System.out.println("PASS: "+cases+" role/readiness combinations; "+plans+" held-stock recipe comparisons, "+found+" complete preparations; no speculative acquisition, partial or forged plan");
 }
}
