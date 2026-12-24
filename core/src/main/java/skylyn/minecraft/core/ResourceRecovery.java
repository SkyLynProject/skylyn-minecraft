package skylyn.minecraft.core;
import java.util.*;
/** Caller-owned recovery budget for a single admitted resource task. Quantities are
 * observed newly spawned drops, not promised loot. A missing identity is never substituted. */
public final class ResourceRecovery {
 private final Map<UUID,Integer> pending=new LinkedHashMap<>();
 private int recovered;
 private final Set<UUID> seen=new HashSet<>();
 public boolean add(UUID drop,int observed){
   Objects.requireNonNull(drop);
   if(observed<=0||pending.size()>=32||seen.contains(drop))return false;
   seen.add(drop);pending.put(drop,Math.min(16,observed));return true;
 }
 public Map<UUID,Integer> pending(){return Map.copyOf(pending);}
 public int recovered(){return recovered;}
 public int allowance(){return Math.max(0,16-recovered);}
 public void closeSlice(int confirmed){
   if(confirmed<0||confirmed>allowance()||confirmed>pending.values().stream().mapToInt(Integer::intValue).sum())throw new IllegalArgumentException();
   recovered+=confirmed;pending.clear();
 }
 /** Exact native transfers retain outstanding identities after a partial slice. */
 public void closeSliceExact(Map<UUID,Integer> confirmed){
   int total=0;
   for(var e:confirmed.entrySet()){
     if(e.getValue()<=0||e.getValue()>pending.getOrDefault(e.getKey(),0))throw new IllegalArgumentException("unattributed pickup");
     total=Math.addExact(total,e.getValue());
   }
   if(total>allowance())throw new IllegalArgumentException("recovery allowance");
   recovered+=total;
   confirmed.forEach((id,n)->pending.computeIfPresent(id,(k,v)->v==n?null:v-n));
 }
 /** Ends this local recovery attempt, without asserting that unresolved drops disappeared. */
 public void discardPending(){pending.clear();}
 public boolean shouldRecover(int removedSincePickup,boolean onPlatform){
   return allowance()>0&&!onPlatform&&!pending.isEmpty()&&(removedSincePickup>=2||pending.values().stream().mapToInt(Integer::intValue).sum()>=allowance());
 }
 public void reset(){pending.clear();seen.clear();recovered=0;}
}
