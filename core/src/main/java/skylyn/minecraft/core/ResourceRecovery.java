package skylyn.minecraft.core;
import java.util.*;
/** Caller-owned recovery budget for a single admitted resource task. Quantities are
 * observed newly spawned drops, not promised loot. A missing identity is never substituted. */
public final class ResourceRecovery {
 private final Map<UUID,Integer> pending=new LinkedHashMap<>();
 private int recovered;
 public boolean add(UUID drop,int observed){
   Objects.requireNonNull(drop);
   if(observed<=0||pending.size()>=32||pending.containsKey(drop))return false;
   pending.put(drop,Math.min(16,observed));return true;
 }
 public Map<UUID,Integer> pending(){return Map.copyOf(pending);}
 public int recovered(){return recovered;}
 public int allowance(){return Math.max(0,16-recovered);}
 public void closeSlice(int confirmed){
   if(confirmed<0||confirmed>allowance()||confirmed>pending.values().stream().mapToInt(Integer::intValue).sum())throw new IllegalArgumentException();
   recovered+=confirmed;pending.clear();
 }
 public boolean shouldRecover(int removedSincePickup,boolean onPlatform){
   return allowance()>0&&!onPlatform&&!pending.isEmpty()&&(removedSincePickup>=2||pending.values().stream().mapToInt(Integer::intValue).sum()>=allowance());
 }
 public void reset(){pending.clear();recovered=0;}
}
