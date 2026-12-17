package skylyn.minecraft.core;
import java.util.*;
public class ConditionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var place=new ConditionSolver.Mechanism("place",Map.of("table",1),Map.of(),Set.of("space"),Set.of("station"),Set.of("space"));
  var craft=new ConditionSolver.Mechanism("craft",Map.of("wood",1),Map.of("tool",1),Set.of("station"),Set.of(),Set.of());
  var rules=List.of(place,craft);
  var a=ConditionSolver.solve(rules,Map.of("tool",1),Set.of(),Map.of("table",1,"wood",1),Set.of("space"),100,5,3);
  check(a.candidates().get(0).steps().equals(List.of("place","craft")));
  check(!a.candidates().get(0).state().conditions().contains("space"));
  check(!a.candidates().get(0).state().stock().containsKey("table"));
  check(ConditionSolver.solve(rules,Map.of("tool",1),Set.of("space"),Map.of("table",1,"wood",1),Set.of("space"),100,5,3).candidates().isEmpty());
  check(ConditionSolver.solve(rules,Map.of(),Set.of("station"),Map.of("table",1),Set.of("space"),100,5,3).candidates().size()==1);
  check(ConditionSolver.solve(rules,Map.of("tool",1),Set.of(),Map.of("table",1,"wood",1),Set.of(),100,5,3).candidates().isEmpty());
  var catalog=new RuleCatalog("r",List.of(new RuleCatalog.Recipe("a",List.of(new RuleCatalog.Ingredient(Set.of("raw"),1)),"wood",2,"s"),new RuleCatalog.Recipe("b",List.of(new RuleCatalog.Ingredient(Set.of("wood"),1)),"tool",1,"s")));
  var expanded=CatalogDependency.expand(catalog,"tool",10);
  check(expanded.complete()&&expanded.mechanisms().size()==2&&expanded.revision().equals("r"));
  check(!CatalogDependency.expand(catalog,"tool",1).complete());
  check(ConditionSolver.solve(expanded.mechanisms(),Map.of("tool",1),Set.of(),Map.of("raw",1),Set.of("station:s"),100,5,3).candidates().get(0).steps().size()==2);
  System.out.println("ConditionSmoke OK");
 }
}
