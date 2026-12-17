package skylyn.minecraft.core;
import java.util.*;
/** L0: partition observed yield into renewal inputs and disposable surplus. */
public final class RenewalAdvisor {
 public record Result(boolean renewable,Map<String,Integer> reinvestment,Map<String,Integer> surplus,Map<String,Integer> missing){
  public Result{reinvestment=Map.copyOf(reinvestment);surplus=Map.copyOf(surplus);missing=Map.copyOf(missing);}
 }
 public static Result partition(Map<String,Integer> yield,Map<String,Integer> required){
  if(required.isEmpty()||required.values().stream().anyMatch(v->v<=0)||yield.values().stream().anyMatch(v->v<0))throw new IllegalArgumentException();
  var surplus=new HashMap<>(yield);var missing=new HashMap<String,Integer>();
  required.forEach((k,v)->{int n=yield.getOrDefault(k,0);if(n<v)missing.put(k,v-n);else surplus.put(k,n-v);});
  surplus.values().removeIf(v->v==0);
  return missing.isEmpty()?new Result(true,required,surplus,Map.of()):new Result(false,Map.of(),Map.of(),missing);
 }
}
