package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

public final class DecisionValidationTest {
 public static void main(String[] args){
  var recipe=new RuleCatalog.Recipe("test:craft",List.of(new RuleCatalog.Ingredient(Set.of("test:material"),2)),"test:result",1,"table");
  var full=new RuleCatalog("native-rev",List.of(recipe));var small=new RuleCatalog("native-rev",List.of());
  var index=new Index(full,small);
  var root=new Root("test:goal","test:result",1,20);
  var craft=new Step(Mode.CRAFT,"test:result",1,recipe.id(),true,List.of("test:material"));
  var source=new Source("observed","test:material",2);
  var acquire=new Step(Mode.ACQUIRE,"test:material",2,source.id(),false);
  var ready=new Advice(index.revision(),root,Status.FOUND,List.of(craft),Set.of(),1,Map.of());
  var path=new Advice(index.revision(),root,Status.FOUND,List.of(acquire,craft),Set.of(),2,Map.of());
  var partial=new Advice(index.revision(),root,Status.PARTIAL,List.of(acquire),Set.of("future"),2,Map.of());
  var stale=new Advice("old-rev",root,Status.FOUND,List.of(craft),Set.of(),1,Map.of());
  var noPlan=new Advice(index.revision(),root,Status.NO_PLAN,List.of(),Set.of("test:material"),2,Map.of());
  var invalidSource=new Advice(index.revision(),root,Status.FOUND,List.of(acquire,acquire,craft),Set.of(),3,Map.of());
  var proposals=List.of(ready,path,partial,stale,noPlan,invalidSource);
  List<List<Source>> allSources=List.of(List.of(),List.of(source),List.of(new Source(source.id(),source.item(),1)),List.of(source,source));
  int compared=0,positive=0,negative=0;
  for(int n=0;n<=4;n++)for(boolean table:new boolean[]{false,true})for(boolean furnace:new boolean[]{false,true})for(var sources:allSources){
   var stock=Map.of("test:material",n);
   var checks=new ProductionContinuity.DecisionValidation(index,stock,sources,table,furnace);
   for(var advice:proposals){
    var expected=revalidate(index,advice,stock,sources,table,furnace);
    var actual=checks.check(advice);
    assert actual.equals(expected);
    assert checks.check(advice)==actual : "the exact proposal must reuse its checked result";
    if(actual.isPresent())positive++;else negative++;
    compared++;
   }
  }
  assert positive>0&&negative>0;
  var stock=new HashMap<String,Integer>();stock.put("test:material",2);
  var sources=new ArrayList<>(List.of(source));
  var snapshot=new ProductionContinuity.DecisionValidation(index,stock,sources,true,false);
  // A decision snapshot is detached from callers; the next decision observes actual new inputs.
  stock.clear();sources.clear();
  assert snapshot.check(ready).isPresent()&&snapshot.check(path).isPresent();
  var next=new ProductionContinuity.DecisionValidation(index,stock,sources,true,false);
  assert next.check(ready).isEmpty()&&next.check(path).isEmpty();
  assert new ProductionContinuity.DecisionValidation(index,Map.of("test:material",2),List.of(),false,false).check(ready).isEmpty();
  var revised=new Index(new RuleCatalog("new-rev",List.of(recipe)),small);
  assert new ProductionContinuity.DecisionValidation(revised,Map.of("test:material",2),List.of(),true,false).check(ready).isEmpty();
  System.out.println("PASS: "+compared+" exact revalidation comparisons; "+positive+" positive, "+negative+" negative; decision-local immutable inputs");
 }
}
