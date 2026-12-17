package skylyn.minecraft.core;
import java.util.*;
/** Exact observed stock transition, not causal attribution. */
public final class InventoryTransition {
 public static boolean matches(Map<String,Integer> before,Map<String,Integer> after,Map<String,Integer> consumed,Map<String,Integer> produced){
  var expected=new HashMap<String,Long>();
  before.forEach((k,v)->{if(v<0)throw new IllegalArgumentException();if(v>0)expected.put(k,v.longValue());});
  for(var e:consumed.entrySet()){
   if(e.getValue()<=0||expected.getOrDefault(e.getKey(),0L)<e.getValue())return false;
   expected.merge(e.getKey(),-(long)e.getValue(),Long::sum);
  }
  for(var e:produced.entrySet()){if(e.getValue()<=0)return false;expected.merge(e.getKey(),e.getValue().longValue(),Long::sum);}
  expected.values().removeIf(v->v==0);
  var actual=new HashMap<String,Long>();after.forEach((k,v)->{if(v<0)throw new IllegalArgumentException();if(v>0)actual.put(k,v.longValue());});
  return expected.equals(actual);
 }
}
