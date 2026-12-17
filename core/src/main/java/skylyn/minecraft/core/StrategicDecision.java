package skylyn.minecraft.core;
import java.util.*;
/** L1 immutable decision contract. Does not grant host authority. */
public record StrategicDecision(UUID id,long version,Knowledge.Scope scope,String purpose,String object,
 Map<String,Integer> desiredStock,Set<String> desiredConditions,String direction,Set<String> alternatives,
 Map<String,String> fixed,Map<String,Set<String>> delegated,int priority,
 Map<CandidateAdvisor.Metric,Double> limits,long expires,Acceptance acceptance){
 public enum Acceptance { CURRENT_STATE, CUMULATIVE_EFFECT }
 public StrategicDecision{
  Objects.requireNonNull(id);Objects.requireNonNull(scope);Objects.requireNonNull(acceptance);
  if(version<1||expires<0||purpose==null||purpose.isBlank()||object==null||object.isBlank()||direction==null||direction.isBlank())throw new IllegalArgumentException();
  desiredStock=Map.copyOf(desiredStock);desiredConditions=Set.copyOf(desiredConditions);
  if(desiredStock.isEmpty()&&desiredConditions.isEmpty()||desiredStock.values().stream().anyMatch(v->v<1))throw new IllegalArgumentException("goal");
  alternatives=Set.copyOf(alternatives);fixed=Map.copyOf(fixed);
  var copy=new HashMap<String,Set<String>>();delegated.forEach((k,v)->{if(v.isEmpty())throw new IllegalArgumentException("empty delegation");copy.put(k,Set.copyOf(v));});delegated=Map.copyOf(copy);
  if(!Collections.disjoint(fixed.keySet(),delegated.keySet()))throw new IllegalArgumentException("ambiguous parameter");
  limits=Map.copyOf(limits);if(limits.values().stream().anyMatch(v->!Double.isFinite(v)||v<0))throw new IllegalArgumentException("limit");
 }
 public boolean permitsDirection(String value){return direction.equals(value)||alternatives.contains(value);}
 public boolean permitsParameter(String key,String value){return fixed.containsKey(key)?fixed.get(key).equals(value):delegated.getOrDefault(key,Set.of()).contains(value);}
 public boolean current(Knowledge.Scope current,long now){return scope.equals(current)&&now>=0&&now<=expires;}
}
