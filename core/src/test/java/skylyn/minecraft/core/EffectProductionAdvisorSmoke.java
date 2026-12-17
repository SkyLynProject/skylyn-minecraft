package skylyn.minecraft.core;
import java.util.*;
public class EffectProductionAdvisorSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static RuleCatalog.Recipe recipe(String id,String input,int count,String output,int produced,String station){
  return new RuleCatalog.Recipe(id,List.of(new RuleCatalog.Ingredient(Set.of(input),count)),output,produced,station);
 }
 public static void main(String[] args){
  var rules=new RuleCatalog("r1",List.of(recipe("prepare","raw",1,"intermediate",2,"grid"),recipe("finish","intermediate",2,"food-a",1,"grid"),recipe("alternative","raw",1,"food-b",1,"table")));
  var foods=List.of(new EffectProductionAdvisor.Resource("food-a",5,32),new EffectProductionAdvisor.Resource("food-b",5,32),new EffectProductionAdvisor.Resource("unknown-source",20,1));
  var result=EffectProductionAdvisor.find(rules,Map.of("raw",1),Set.of("grid"),foods,11,16,20,32,128);
  var plan=result.plan().orElseThrow();check(plan.resource().item().equals("food-a")&&plan.steps().size()==2&&plan.steps().get(0).recipe().equals("prepare"));
  var alternative=EffectProductionAdvisor.find(rules,Map.of("raw",1),Set.of("grid","table"),foods,11,16,20,32,128).plan().orElseThrow();
  check(alternative.resource().item().equals("food-b")&&alternative.steps().size()==1);
  check(EffectProductionAdvisor.find(rules,Map.of("intermediate",2),Set.of("grid"),foods,11,16,20,32,128).plan().orElseThrow().steps().size()==1);
  check(EffectProductionAdvisor.find(rules,Map.of(),Set.of("grid"),foods,11,16,20,32,128).plan().isEmpty());
  check(EffectProductionAdvisor.find(rules,Map.of("raw",1),Set.of("grid"),foods,11,16,20,1,128).limited());
  var changed=new RuleCatalog("r2",List.of(recipe("prepare","raw",1,"intermediate",1,"grid"),recipe("finish","intermediate",2,"food-a",1,"grid")));
  check(EffectProductionAdvisor.find(changed,Map.of("raw",1),Set.of("grid"),foods,11,16,20,32,128).plan().isEmpty());
 }
}
