package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** L1 prioritization over the existing authorized portfolio. Native-catalog
 * station dependencies supplied by the host, not hard-coded crafting recipes. */
public final class BottleneckAdvisor {
 private BottleneckAdvisor(){}
 public record Dependency(String blockedGoal,String prerequisite,int demand){}
 public record Bottleneck(String prerequisite,List<String> blocked,int demand,int urgency){}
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
