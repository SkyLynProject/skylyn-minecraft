package skylyn.minecraft.core;
import java.util.*;
public class AcquisitionAdvisorSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static AcquisitionAdvisor.Source source(String id,String item){return new AcquisitionAdvisor.Source(id,item,Optional.empty());}
 public static void main(String[] args){
  var food=new EffectProductionAdvisor.Resource("meal",5,20);
  var recipe=new RuleCatalog.Recipe("cook",List.of(new RuleCatalog.Ingredient(Set.of("grain"),3)),"meal",1,"grid");
  var rules=new RuleCatalog("r1",List.of(recipe));
  var sources=List.of(source("a","grain"),source("b","grain"),source("c","grain"),source("d","stone"));
  var actual=Map.<String,Integer>of();
  var result=AcquisitionAdvisor.find(rules,actual,Set.of("grid"),List.of(food),sources,11,16,20);
  check(result.next().orElseThrow().item().equals("grain"));check(actual.isEmpty());
  check(AcquisitionAdvisor.find(rules,actual,Set.of("grid"),List.of(food),sources.subList(0,2),11,16,20).next().isEmpty());
  check(AcquisitionAdvisor.find(rules,Map.of("grain",2),Set.of("grid"),List.of(food),List.of(sources.get(0)),11,16,20).next().isPresent());
  check(AcquisitionAdvisor.find(rules,Map.of("grain",3),Set.of("grid"),List.of(food),sources,11,16,20).next().isEmpty());
  check(AcquisitionAdvisor.find(rules,actual,Set.of(),List.of(food),sources,11,16,20).next().isEmpty());
  var direct=new AcquisitionAdvisor.Source("e","meal",Optional.of(food));
  check(AcquisitionAdvisor.find(new RuleCatalog("empty",List.of()),actual,Set.of(),List.of(),List.of(direct),11,16,20).next().orElseThrow().equals(direct));
  var changed=new RuleCatalog("r2",List.of(new RuleCatalog.Recipe("cook",List.of(new RuleCatalog.Ingredient(Set.of("other"),3)),"meal",1,"grid")));
  check(AcquisitionAdvisor.find(changed,actual,Set.of("grid"),List.of(food),sources,11,16,20).next().isEmpty());
 }
}
