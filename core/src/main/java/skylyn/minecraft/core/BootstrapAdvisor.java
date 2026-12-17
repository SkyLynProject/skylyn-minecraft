package skylyn.minecraft.core;
import java.util.*;
/** Advisory station bootstrap: only recipes explicitly identified as personal-grid eligible. */
public final class BootstrapAdvisor {
 public static ResourcePlanner.Answer plan(RuleCatalog catalog,Set<String> personalRecipes,List<ResourcePlanner.Source> sources,Map<String,Integer> stock,String stationItem,int budget){
   var eligible=catalog.recipes().stream().filter(r->personalRecipes.contains(r.id())).map(r->new RuleCatalog.Recipe(r.id(),r.inputs(),r.output(),r.count(),"personal")).toList();
   return ResourcePlanner.plan(new RuleCatalog(catalog.revision(),eligible),sources,stock,Set.of("personal"),stationItem,1,budget);
 }
}
