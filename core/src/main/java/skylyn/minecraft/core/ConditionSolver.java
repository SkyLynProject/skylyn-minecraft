package skylyn.minecraft.core;
import java.util.*;
/** L0 hypothetical state search. Conditions are not authority or observed effects. */
public final class ConditionSolver {
 public record Mechanism(String id,Map<String,Integer> inputs,Map<String,Integer> outputs,Set<String> requires,Set<String> establishes,Set<String> invalidates){
  public Mechanism {Objects.requireNonNull(id);inputs=Map.copyOf(inputs);outputs=Map.copyOf(outputs);requires=Set.copyOf(requires);if(inputs.values().stream().anyMatch(v->v<1)||outputs.values().stream().anyMatch(v->v<1))throw new IllegalArgumentException("quantity");establishes=Set.copyOf(establishes);invalidates=Set.copyOf(invalidates);
   if(!Collections.disjoint(establishes,invalidates))throw new IllegalArgumentException("conflicting effects");}
 }
 public record State(Map<String,Long> stock,Set<String> conditions){
  public State {stock=Map.copyOf(stock);conditions=Set.copyOf(conditions);}
 }
 public record Candidate(List<String> steps,State state){public Candidate{steps=List.copyOf(steps);}}
 public record Result(List<Candidate> candidates,Set<String> missingConditions,boolean limited,int visited){
  public Result{candidates=List.copyOf(candidates);missingConditions=Set.copyOf(missingConditions);}
 }
 public static Result solve(Collection<Mechanism> rules,Map<String,Integer> goal,Set<String> goalConditions,Map<String,Integer> inventory,Set<String> initialConditions,int nodes,int depth,int limit){
  if(nodes<1||depth<0||limit<1||goal.values().stream().anyMatch(v->v<1)||inventory.values().stream().anyMatch(v->v<0))throw new IllegalArgumentException();
  var ordered=new ArrayList<>(rules);ordered.sort(Comparator.comparing(Mechanism::id));
  if(ordered.stream().map(Mechanism::id).distinct().count()!=ordered.size())throw new IllegalArgumentException("duplicate id");
  var resources=new HashSet<>(goal.keySet());var conditions=new HashSet<>(goalConditions);
  boolean changed;
  do{changed=false;for(var m:ordered)if(!Collections.disjoint(m.outputs().keySet(),resources)||!Collections.disjoint(m.establishes(),conditions)){
   changed|=resources.addAll(m.inputs().keySet());changed|=conditions.addAll(m.requires());
  }}while(changed);
  var relevant=ordered.stream().filter(m->!Collections.disjoint(m.outputs().keySet(),resources)||!Collections.disjoint(m.establishes(),conditions)).toList();
  var stock=new TreeMap<String,Long>();inventory.forEach((k,v)->{if(v>0)stock.put(k,v.longValue());});
  var start=new State(stock,initialConditions);var queue=new ArrayDeque<Candidate>();queue.add(new Candidate(List.of(),start));
  var seen=new HashSet<State>();seen.add(start);var results=new ArrayList<Candidate>();var missing=new TreeSet<String>();
  boolean limited=false;int visited=0;
  while(!queue.isEmpty()){
   if(visited>=nodes||results.size()>=limit){limited=true;break;}
   var n=queue.remove();visited++;var s=n.state();
   if(s.conditions().containsAll(goalConditions)&&goal.entrySet().stream().allMatch(e->s.stock().getOrDefault(e.getKey(),0L)>=e.getValue())){results.add(n);continue;}
   if(n.steps().size()>=depth){limited=true;continue;}
   for(var m:relevant){
    var r=m;
    if(!s.conditions().containsAll(r.requires())){for(var k:r.requires())if(!s.conditions().contains(k))missing.add(k);continue;}
    if(r.inputs().entrySet().stream().anyMatch(e->s.stock().getOrDefault(e.getKey(),0L)<e.getValue()))continue;
    var next=new TreeMap<>(s.stock());r.inputs().forEach((k,v)->next.compute(k,(key,old)->old-v==0?null:old-v));
    r.outputs().forEach((k,v)->next.merge(k,v.longValue(),Math::addExact));
    var facts=new HashSet<>(s.conditions());facts.removeAll(m.invalidates());facts.addAll(m.establishes());
    var state=new State(next,facts);if(seen.contains(state))continue;
    if(seen.size()>=nodes){limited=true;continue;}seen.add(state);
    var steps=new ArrayList<>(n.steps());steps.add(r.id());queue.add(new Candidate(steps,state));
   }
  }
  return new Result(results,missing,limited,visited);
 }
}
