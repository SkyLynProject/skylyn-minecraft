package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class ProfessionalContinuitySmoke {
 public static void main(String[] args){
  var planks=new RuleCatalog.Recipe("planks",List.of(new RuleCatalog.Ingredient(Set.of("log"),1)),"plank",4,"table");
  var pick=new RuleCatalog.Recipe("pick",List.of(new RuleCatalog.Ingredient(Set.of("plank"),3)),"pick",1,"table");
  var index=new Index(new RuleCatalog("r",List.of(planks,pick)),new RuleCatalog("small",List.of(planks)));
  var root=new Root("EQUIP:basic_pick","pick",1,80);
  var initial=RecipeNeedAdvisor.plan(index,Map.of(),List.of(new Source("old_tree","log",1)),true,root,3000);
  assert initial.status()==Status.FOUND;
  UUID mission=UUID.randomUUID();var p=new LocalProductionPlan(mission,initial,0);
  assert p.continuation(index,Map.of(),List.of(),true,false,1).isEmpty();
  assert p.live(mission,1)&&p.suffix().steps().size()==3;
  var prefix=p.continuation(index,Map.of(),List.of(new Source("new_tree","log",1)),false,false,2).orElseThrow();
  assert prefix.status()==Status.PARTIAL&&prefix.steps().size()==1&&prefix.first().orElseThrow().reference().equals("new_tree");
  assert p.continues(prefix)&&p.suffix().steps().size()==3;
  assert !p.advance(index,prefix.first().orElseThrow(),Map.of(),Map.of(),3);
  assert p.advance(index,prefix.first().orElseThrow(),Map.of(),Map.of("log",1),3);
  var personal=p.continuation(index,Map.of("log",1),List.of(),false,false,4).orElseThrow();
  assert personal.first().orElseThrow().item().equals("plank")&&personal.steps().size()==1&&p.continues(personal);
  assert p.advance(index,personal.first().orElseThrow(),Map.of("log",1),Map.of("plank",4),5);
  assert p.continuation(index,Map.of("plank",4),List.of(),false,false,6).isEmpty()&&p.keep("plank",4)==3;
  var resumed=p.continuation(index,Map.of("plank",4),List.of(),true,false,7).orElseThrow();
  assert resumed.status()==Status.FOUND&&resumed.first().orElseThrow().item().equals("pick");
  assert !p.advance(index,resumed.first().orElseThrow(),Map.of("plank",4),Map.of("plank",4,"pick",1),8);
  assert p.advance(index,resumed.first().orElseThrow(),Map.of("plank",4),Map.of("plank",1,"pick",1),8);
  assert p.suffix().steps().isEmpty();
  var bulk=new Root("SUPPLY:materials","log",3,80);
  var b=RecipeNeedAdvisor.plan(index,Map.of(),List.of(new Source("tree","log",3)),false,bulk,3000);
  var q=new LocalProductionPlan(mission,b,0);var step=b.first().orElseThrow();
  assert !q.partialAcquisition(index,step,Map.of(),Map.of(),1);
  assert q.partialAcquisition(index,step,Map.of(),Map.of("log",1),1);
  assert q.suffix().first().orElseThrow().quantity()==2;
  assert q.continuation(index,Map.of("log",1),List.of(new Source("new","log",2)),false,false,2).isPresent();
  assert q.continuation(index,Map.of("log",1),List.of(new Source("new","log",2)),false,false,203).isEmpty();
  var duplicate=new Advice("r",bulk,Status.FOUND,List.of(step,step),Set.of(),0,Map.of());
  assert repairSources(index,duplicate,Map.of(),List.of(new Source("tree","log",3)),false,false).isEmpty();
  var wrong=new Index(new RuleCatalog("new",List.of(planks,pick)),new RuleCatalog("small",List.of(planks)));
  assert readyPrefix(wrong,initial,Map.of(),List.of(new Source("new","log",1)),true,false).isEmpty();
  System.out.println("PASS: same-purpose repair, observed prefix, station dependency, actual partial gain, stale rules and bounded source counts");
 }
}
