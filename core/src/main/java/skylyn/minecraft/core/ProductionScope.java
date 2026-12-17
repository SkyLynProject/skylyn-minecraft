package skylyn.minecraft.core;
import java.util.*;
/** Backward relevance filter, retaining all producers of relevant inputs. */
public final class ProductionScope {
 public static RuleCatalog relevant(RuleCatalog catalog,String goal){
   var index=new HashMap<String,List<RuleCatalog.Recipe>>();
   for(var r:catalog.recipes())index.computeIfAbsent(r.output(),k->new ArrayList<>()).add(r);
   var seen=new HashSet<String>();var selected=new LinkedHashSet<RuleCatalog.Recipe>();var q=new ArrayDeque<String>();q.add(goal);
   while(!q.isEmpty()){
     if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
     var key=q.remove();if(!seen.add(key))continue;
     for(var r:index.getOrDefault(key,List.of()))if(selected.add(r))for(var i:r.inputs())q.addAll(i.alternatives());
   }
   return new RuleCatalog(catalog.revision(),List.copyOf(selected));
 }
}
