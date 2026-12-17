package skylyn.minecraft.core;
import java.util.*;
public class ReserveAdvisorSmoke{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(ReserveAdvisor.target(1200,200,4)==10);
  check(ReserveAdvisor.target(201,200,0)==2);
  check(ReserveAdvisor.units(Map.of("food",3,"other",4),Map.of("food",5))==15);
  var food=new EffectProductionAdvisor.Resource("meal",5,20);
  var rules=new RuleCatalog("r",List.of(new RuleCatalog.Recipe("make",List.of(new RuleCatalog.Ingredient(Set.of("raw"),1)),"meal",1,"grid")));
  check(ReserveProductionAdvisor.find(rules,Map.of("raw",1,"meal",1),Set.of("grid"),List.of(food),List.of(),Map.of("meal",5)).plan().isPresent());
  check(ReserveProductionAdvisor.find(rules,Map.of("raw",1),Set.of("grid"),List.of(food),List.of(),Map.of("raw",6)).plan().isEmpty());
  var source=new AcquisitionAdvisor.Source("s","meal",Optional.of(food));
  check(ReserveProductionAdvisor.find(rules,Map.of(),Set.of(),List.of(food),List.of(source),Map.of()).source().isPresent());
 }
}
