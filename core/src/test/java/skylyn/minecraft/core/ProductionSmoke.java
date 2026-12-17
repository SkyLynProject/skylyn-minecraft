package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RuleCatalog.*;
public class ProductionSmoke {
 static void check(boolean v){if(!v)throw new AssertionError();}
 static Ingredient in(String key,int n){return new Ingredient(Set.of(key),n);}
 public static void main(String[] args){
   var rules=new RuleCatalog("fixture",List.of(
     new Recipe("planks",List.of(in("log",1)),"plank",4,"table"),
     new Recipe("sticks",List.of(in("plank",2)),"stick",4,"table"),
     new Recipe("pick",List.of(in("plank",3),in("stick",2)),"pickaxe",1,"table")));
   var stock=Map.of("log",2);
   var a=ProductionAdvisor.find(rules,stock,Set.of("table"),"pickaxe",1,100);
   check(a.status()==ProductionAdvisor.Status.FOUND&&a.steps().size()==4&&stock.get("log")==2);
   check(ProductionAdvisor.find(rules,stock,Set.of(),"pickaxe",1,100).status()==ProductionAdvisor.Status.NOT_FOUND);
   check(ProductionAdvisor.find(rules,stock,Set.of("table"),"pickaxe",1,1).status()==ProductionAdvisor.Status.BUDGET_EXHAUSTED);
   var alt=new RuleCatalog("alt",List.of(new Recipe("mix",List.of(new Ingredient(Set.of("a","b"),1),in("a",1)),"out",1,"table")));
   check(ProductionAdvisor.find(alt,Map.of("a",1,"b",1),Set.of("table"),"out",1,10).status()==ProductionAdvisor.Status.FOUND);
   System.out.println("PASS: multi-step crafting, shared ingredient accounting, alternative backtracking, station constraints, bounded search");
 }
}
