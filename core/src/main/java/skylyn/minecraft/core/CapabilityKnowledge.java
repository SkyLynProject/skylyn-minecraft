package skylyn.minecraft.core;
import java.util.*;
/** Descriptive mechanism index; candidates are not executable plans or commitments. */
public final class CapabilityKnowledge {
 public record Mechanism(String id,Map<String,Integer> inputs,Map<String,Integer> outputs,
                         Set<String> conditions,String executor){
  public Mechanism {Objects.requireNonNull(id);Objects.requireNonNull(executor);
   inputs=Map.copyOf(inputs);outputs=Map.copyOf(outputs);conditions=Set.copyOf(conditions);
   if(outputs.isEmpty()||inputs.values().stream().anyMatch(n->n<=0)||outputs.values().stream().anyMatch(n->n<=0))
    throw new IllegalArgumentException("quantity");
  }
 }
 public record Candidate(Mechanism mechanism,long repetitions,Map<String,Long> missing,Set<String> unresolved){
  public Candidate {missing=Map.copyOf(missing);unresolved=Set.copyOf(unresolved);}
 }
 private final List<Mechanism> mechanisms;
 public CapabilityKnowledge(Collection<Mechanism> mechanisms){
  this.mechanisms=List.copyOf(mechanisms);var ids=new HashSet<String>();
  for(var m:this.mechanisms)if(!ids.add(m.id()))throw new IllegalArgumentException("duplicate mechanism");
 }
 /** One-step backward query. Conditions are not assumed true. No recursive planning yet. */
 public List<Candidate> candidates(String effect,int quantity,Map<String,Integer> inventory,Set<String> knownConditions){
  if(quantity<=0||inventory.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();
  var result=new ArrayList<Candidate>();
  for(var m:mechanisms){
   Integer output=m.outputs().get(effect);if(output==null)continue;
   long times=(quantity+(long)output-1)/output;
   var missing=new TreeMap<String,Long>();
   m.inputs().forEach((key,n)->{long deficit=times*n-inventory.getOrDefault(key,0);if(deficit>0)missing.put(key,deficit);});
   var unresolved=new TreeSet<>(m.conditions());unresolved.removeAll(knownConditions);
   result.add(new Candidate(m,times,missing,unresolved));
  }
  return List.copyOf(result);
 }
}
