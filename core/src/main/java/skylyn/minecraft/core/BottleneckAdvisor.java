package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** L1 prioritization over the existing authorized portfolio. Native-catalog
 * station dependencies supplied by the host, not hard-coded crafting recipes. */
public final class BottleneckAdvisor {
 private BottleneckAdvisor(){}
 public record Dependency(String blockedGoal,String prerequisite,int demand){}
 public record Bottleneck(String prerequisite,List<String> blocked,int demand,int urgency){}
 /** Direct recipe station compatibility, not full dependency solvability.
  * If any known alternative can work without a station, it is not an
  * unavoidable station bottleneck. No recipe evidence means no conclusion. */
 public static Set<String> unavoidableStations(RecipeNeedAdvisor.Index index,Collection<String> alternatives,boolean table,boolean furnace){
   Objects.requireNonNull(index);var outputs=List.copyOf(alternatives);
   if(outputs.isEmpty()||outputs.stream().anyMatch(x->index.availableRecipe(x,table,furnace))||
      outputs.stream().noneMatch(x->index.availableRecipe(x,true,true)))return Set.of();
   var required=new TreeSet<String>();
   if(!table&&outputs.stream().noneMatch(x->index.availableRecipe(x,false,true)))required.add("FACILITY:table");
   if(!furnace&&outputs.stream().noneMatch(x->index.availableRecipe(x,true,false)))required.add("FACILITY:furnace");
   return Set.copyOf(required);
 }
 public static List<Bottleneck> advise(Collection<Goal> portfolio,Collection<Dependency> dependencies){
   var keys=new HashSet<String>();for(var g:portfolio)keys.add(g.key());
   var by=new TreeMap<String,Map<String,Integer>>();
   for(var d:dependencies)if(d.demand()>0&&!d.blockedGoal().equals(d.prerequisite())&&keys.contains(d.blockedGoal())&&keys.contains(d.prerequisite()))
     by.computeIfAbsent(d.prerequisite(),k->new TreeMap<>()).merge(d.blockedGoal(),d.demand(),Math::max);
   var out=new ArrayList<Bottleneck>();
   by.forEach((k,v)->{int n=(int)Math.min(1000,v.values().stream().mapToLong(Integer::longValue).sum());out.add(new Bottleneck(k,List.copyOf(v.keySet()),n,Math.min(32,8+4*n)));});
   return List.copyOf(out);
 }
}
