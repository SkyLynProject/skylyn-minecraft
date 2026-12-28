package skylyn.minecraft.core;

import java.util.*;
import java.util.function.Predicate;

/** L0 bounded farm hints. A hint may spend a local probe slot only if its
 * current cheap evidence meets the mandatory prerequisites. No permission
 * or execution credit is inferred; full native soil validation follows. */
public final class FarmProbeAdvisor {
 private FarmProbeAdvisor(){}
 public static <T> List<T> selectHints(Collection<T> candidates,Predicate<T> plausible,
                                        Comparator<T> order,int cursor,int localSlots){
   if(localSlots<0)throw new IllegalArgumentException("localSlots");
   int cap=Math.min(8,localSlots);
   if(cap==0)return List.of();
   var eligible=new ArrayList<T>();
   for(var candidate:new LinkedHashSet<>(candidates))if(plausible.test(candidate))eligible.add(candidate);
   eligible.sort(order);
   if(eligible.isEmpty())return List.of();
   int start=Math.floorMod(cursor,eligible.size());
   var selected=new ArrayList<T>();
   for(int i=0;i<Math.min(cap,eligible.size());i++)selected.add(eligible.get((start+i)%eligible.size()));
   return List.copyOf(selected);
 }
 /** Memoization is for one synchronous decision only. Never keep this
  * predicate in a worker or group, or use it for a mutation permit. */
 public static <T> Predicate<T> decisionMemo(Predicate<T> observe){
   Objects.requireNonNull(observe);
   var observed=new HashMap<T,Boolean>();
   return value->observed.computeIfAbsent(value,observe::test);
 }
}
