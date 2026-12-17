package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RuleCatalog.*;
public class BootstrapSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var rules=new RuleCatalog("r",List.of(new Recipe("planks",List.of(new Ingredient(Set.of("log"),1)),"plank",4,"table"),new Recipe("table",List.of(new Ingredient(Set.of("plank"),4)),"table",1,"table")));
   var sources=List.of(new ResourcePlanner.Source("tree","log",1,""));
   var a=BootstrapAdvisor.plan(rules,Set.of("planks","table"),sources,Map.of(),"table",1000);
   check(a.status().equals("FOUND"));check(a.actions().size()==3);check(a.remaining().get("table")==1);
   check(BootstrapAdvisor.plan(rules,Set.of("table"),sources,Map.of(),"table",1000).status().equals("NOT_FOUND"));
   check(BootstrapAdvisor.plan(rules,Set.of("planks","table"),sources,Map.of("table",1),"table",1000).actions().isEmpty());
   System.out.println("PASS: stationless bootstrap, eligible recipe scope, existing station inventory");
 }
}
