package skylyn.minecraft.core;
import java.util.*;
public class DependencySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static CapabilityKnowledge.Mechanism m(String id,Map<String,Integer> in,Map<String,Integer> out,String... cond){return new CapabilityKnowledge.Mechanism(id,in,out,Set.of(cond),"fixture");}
 public static void main(String[] args){
  var rules=List.of(m("planks",Map.of("log",1),Map.of("plank",4)),m("sticks",Map.of("plank",2),Map.of("stick",4)),m("tool",Map.of("plank",3,"stick",2),Map.of("tool",1),"station"),m("exchange",Map.of("coin",1),Map.of("tool",1)));
  var a=DependencySolver.solve(rules,"tool",1,Map.of("log",2),Set.of("station"),100,8,5);
  check(!a.candidates().isEmpty());check(a.candidates().get(0).steps().size()==4);
  check(DependencySolver.solve(rules,"tool",1,Map.of("log",1),Set.of("station"),100,8,5).candidates().isEmpty());
  check(DependencySolver.solve(rules,"tool",1,Map.of("coin",1),Set.of(),100,8,5).candidates().get(0).steps().get(0).mechanism().equals("exchange"));
  check(DependencySolver.solve(rules,"tool",1,Map.of("tool",1),Set.of(),100,8,5).candidates().get(0).steps().isEmpty());
  check(DependencySolver.solve(rules,"tool",1,Map.of("log",2),Set.of(),100,8,5).unresolvedConditions().contains("station"));
  check(DependencySolver.solve(rules,"tool",1,Map.of("log",2),Set.of("station"),1,8,5).budgetLimited());
  var cycle=List.of(m("ab",Map.of("a",1),Map.of("b",1)),m("ba",Map.of("b",1),Map.of("a",1)));
  check(DependencySolver.solve(cycle,"b",2,Map.of("a",1),Set.of(),100,8,5).visited()==2);
  var changed=List.of(m("new",Map.of("ore",2),Map.of("tool",1)));
  check(DependencySolver.solve(changed,"tool",1,Map.of("ore",2),Set.of(),100,8,5).candidates().get(0).steps().get(0).mechanism().equals("new"));
  var alternatives=List.of(m("a",Map.of("x",1),Map.of("goal",1)),m("b",Map.of("y",1),Map.of("goal",1)));
  check(DependencySolver.solve(alternatives,"goal",1,Map.of("x",1,"y",1),Set.of(),100,8,5).candidates().size()==2);
  var coproduct=List.of(m("split",Map.of("raw",1),Map.of("a",1,"b",1)),m("join",Map.of("a",1,"b",1),Map.of("goal",1)));
  check(DependencySolver.solve(coproduct,"goal",1,Map.of("raw",1),Set.of(),100,8,5).candidates().get(0).steps().size()==2);
  System.out.println("DependencySmoke OK");
 }
}
