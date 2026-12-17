package skylyn.minecraft.core;
import java.util.*;
/** L0 bounded backward-guided search with forward inventory simulation.
 * Conditions are supplied evidence, never inferred permissions. No host effects.
 */
public final class DependencySolver {
 public record Step(String mechanism,Map<String,Integer> inputs,Map<String,Integer> outputs){
  public Step {inputs=Map.copyOf(inputs);outputs=Map.copyOf(outputs);}
 }
 public record Candidate(List<Step> steps,Map<String,Long> finalInventory){
  public Candidate {steps=List.copyOf(steps);finalInventory=Map.copyOf(finalInventory);}
 }
 public record Result(List<Candidate> candidates,Set<String> unresolvedConditions,boolean budgetLimited,int visited){
  public Result {candidates=List.copyOf(candidates);unresolvedConditions=Set.copyOf(unresolvedConditions);}
 }
 private record Node(Map<String,Long> stock,List<Step> steps){}
 public static Result solve(Collection<CapabilityKnowledge.Mechanism> mechanisms,String effect,int quantity,Map<String,Integer> inventory,Set<String> conditions,int maxNodes,int maxDepth,int maxCandidates){
  if(quantity<1||maxNodes<1||maxDepth<0||maxCandidates<1||inventory.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();
  var ordered=new ArrayList<>(mechanisms);ordered.sort(Comparator.comparing(CapabilityKnowledge.Mechanism::id));
  new CapabilityKnowledge(ordered);
  // Backward relevance closure: only mechanisms producing a relevant resource.
  var relevant=new HashSet<String>();relevant.add(effect);
  boolean changed;
  do{changed=false;for(var m:ordered)if(m.outputs().keySet().stream().anyMatch(relevant::contains))changed|=relevant.addAll(m.inputs().keySet());}while(changed);
  var usable=new ArrayList<CapabilityKnowledge.Mechanism>();var unresolved=new TreeSet<String>();
  for(var m:ordered)if(m.outputs().keySet().stream().anyMatch(relevant::contains)){
   var missing=new TreeSet<>(m.conditions());missing.removeAll(conditions);
   if(missing.isEmpty())usable.add(m);else unresolved.addAll(missing);
  }
  var initial=new TreeMap<String,Long>();inventory.forEach((k,v)->{if(v>0)initial.put(k,v.longValue());});
  var queue=new ArrayDeque<Node>();var seen=new HashSet<Map<String,Long>>();
  var start=Map.copyOf(initial);queue.add(new Node(start,List.of()));seen.add(start);
  var results=new ArrayList<Candidate>();int visited=0;boolean limited=false;
  while(!queue.isEmpty()){
   if(visited>=maxNodes||results.size()>=maxCandidates){limited=true;break;}
   var n=queue.remove();visited++;
   if(n.stock().getOrDefault(effect,0L)>=quantity){results.add(new Candidate(n.steps(),n.stock()));continue;}
   if(n.steps().size()>=maxDepth){limited=true;continue;}
   for(var m:usable){
    if(m.inputs().entrySet().stream().anyMatch(e->n.stock().getOrDefault(e.getKey(),0L)<e.getValue()))continue;
    var next=new TreeMap<>(n.stock());
    m.inputs().forEach((k,v)->next.compute(k,(key,old)->old-v==0?null:old-v));
    m.outputs().forEach((k,v)->next.merge(k,v.longValue(),Math::addExact));
    var frozen=Map.copyOf(next);
    if(seen.contains(frozen))continue;
    if(seen.size()>=maxNodes){limited=true;continue;}
    seen.add(frozen);
    var steps=new ArrayList<>(n.steps());steps.add(new Step(m.id(),m.inputs(),m.outputs()));
    queue.add(new Node(frozen,List.copyOf(steps)));
   }
  }
  return new Result(results,unresolved,limited,visited);
 }
}
