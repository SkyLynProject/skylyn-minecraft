package skylyn.minecraft.core;
import java.util.*;

/** L0 pure forward simulation of a caller-selected capability sequence.
 * No discovery, task allocation, native invocation or inference of unknown conditions. */
public final class CapabilitySequence {
 public record Action(String id,Map<String,Integer> consumes,Map<String,Integer> produces,
   Set<String> requires,Set<String> establishes,Set<String> invalidates){
  public Action{
   Objects.requireNonNull(id);consumes=quantities(consumes);produces=quantities(produces);
   requires=Set.copyOf(requires);establishes=Set.copyOf(establishes);invalidates=Set.copyOf(invalidates);
   if(id.isBlank()||!Collections.disjoint(establishes,invalidates))throw new IllegalArgumentException();
  }
  private static Map<String,Integer> quantities(Map<String,Integer> m){
   m=Map.copyOf(m);if(m.values().stream().anyMatch(n->n<=0))throw new IllegalArgumentException();return m;
  }
 }
 public record Trace(boolean feasible,int checked,Map<String,Integer> stock,Set<String> facts,
   Map<String,Integer> heldRequired,String blocker){
  public Trace{stock=Map.copyOf(stock);facts=Set.copyOf(facts);heldRequired=Map.copyOf(heldRequired);}
 }
 public static Trace verify(List<Action> actions,Map<String,Integer> stock,Set<String> facts){
  if(actions.size()>64||stock.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();
  var current=new HashMap<>(stock);var known=new HashSet<>(facts);
  var initial=new HashMap<>(stock);var required=new HashMap<String,Integer>();int checked=0;
  for(var a:actions){
   if(!known.containsAll(a.requires()))return new Trace(false,checked,current,known,required,"condition:"+a.id());
   if(a.consumes().entrySet().stream().anyMatch(e->current.getOrDefault(e.getKey(),0)<e.getValue()))
     return new Trace(false,checked,current,known,required,"resource:"+a.id());
   for(var e:a.consumes().entrySet()){
    int fromInitial=Math.min(e.getValue(),initial.getOrDefault(e.getKey(),0));
    if(fromInitial>0){initial.merge(e.getKey(),-fromInitial,Integer::sum);required.merge(e.getKey(),fromInitial,Integer::sum);}
    current.merge(e.getKey(),-e.getValue(),Integer::sum);
   }
   for(var e:a.produces().entrySet())current.merge(e.getKey(),e.getValue(),Math::addExact);
   known.removeAll(a.invalidates());known.addAll(a.establishes());checked++;
  }
  return new Trace(true,checked,current,known,required,"");
 }
 /** Check a native receipt against independent before/after stock. Excess output is permitted,
  * but a missing input debit or missing output cannot advance a sequence. */
 public static boolean observed(Action action,Map<String,Integer> before,Map<String,Integer> after){
  var keys=new HashSet<>(action.consumes().keySet());keys.addAll(action.produces().keySet());
  for(var k:keys){
   long debit=action.consumes().getOrDefault(k,0),credit=action.produces().getOrDefault(k,0);
   long delta=(long)after.getOrDefault(k,0)-before.getOrDefault(k,0);
   if(before.getOrDefault(k,0)<debit||after.getOrDefault(k,0)<0)return false;
   if(credit==0?delta!=-debit:debit>0?delta!=credit-debit:delta<credit)return false;
  }
  return !keys.isEmpty();
 }
}
