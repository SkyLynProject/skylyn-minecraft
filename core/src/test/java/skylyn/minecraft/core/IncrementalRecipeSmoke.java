package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public class IncrementalRecipeSmoke {
 public static void main(String[] args){
   var recipe=new RuleCatalog.Recipe("tool",List.of(new RuleCatalog.Ingredient(Set.of("a"),3),new RuleCatalog.Ingredient(Set.of("b"),1)),"out",1,"table");
   var index=new Index(new RuleCatalog("native",List.of(recipe)),new RuleCatalog("small",List.of()));
   var root=new Root("EQUIP:test","out",1,1);
   var sources=List.of(new Source("observed-a","a",1));
   assert plan(index,Map.of(),sources,true,root,1000).status()==Status.NO_PLAN;
   var partial=incremental(index,Map.of(),sources,true,false,root,1000);
   assert partial.status()==Status.PARTIAL;
   assert partial.root().equals(root)&&partial.first().orElseThrow().reference().equals("observed-a");
   assert incremental(index,Map.of("a",3),sources,true,false,root,1000).status()==Status.NO_PLAN;
   assert incremental(index,Map.of(),sources,false,false,root,1000).status()==Status.NO_PLAN;
   assert incremental(index,Map.of("a",3,"b",1),List.of(),true,false,root,1000).status()==Status.FOUND;
   System.out.println("PASS: partial dependency, finite sources, station gate, original root, complete plan");
 }
}
