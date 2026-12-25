package skylyn.minecraft.core;
import java.util.*;
/** Caller-owned recovery budget for a single admitted resource task. Quantities are
 * observed newly spawned drops, not promised loot. A missing identity is never substituted. */
public final class ResourceRecovery {
 private final Map<UUID,Integer> pending=new LinkedHashMap<>();
 private int recovered;
 private final Set<UUID> seen=new HashSet<>(),deferred=new HashSet<>();
 public boolean add(UUID drop,int observed){
   Objects.requireNonNull(drop);
   if(observed<=0||pending.size()>=32||seen.contains(drop))return false;
   seen.add(drop);pending.put(drop,Math.min(16,observed));return true;
 }
 public Map<UUID,Integer> pending(){return Map.copyOf(pending);}
 /** Unrecovered identities survive a productive intermediate slice.
  * Do not repeatedly chase them between every two cuts. A later final
  * recovery after more work can reconsider their actual live positions. */
 public Map<UUID,Integer> freshPending(){
   var out=new LinkedHashMap<>(pending);deferred.forEach(out::remove);return Map.copyOf(out);
 }
 public void deferPending(){deferred.addAll(pending.keySet());}
 public int recovered(){return recovered;}
 public int allowance(){return Math.max(0,16-recovered);}
 public void closeSlice(int confirmed){
   if(confirmed<0||confirmed>allowance()||confirmed>pending.values().stream().mapToInt(Integer::intValue).sum())throw new IllegalArgumentException();
   recovered+=confirmed;pending.clear();deferred.clear();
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
 public void discardPending(){pending.clear();deferred.clear();}
 public boolean shouldRecover(int removedSincePickup,boolean onPlatform){
   var fresh=freshPending();
   return allowance()>0&&!onPlatform&&!fresh.isEmpty()&&(removedSincePickup>=2||fresh.values().stream().mapToInt(Integer::intValue).sum()>=allowance());
 }
 /** Recover mineral drops before another cut or approach; the first real
  * pickup is more valuable than several uncollected blocks. */
 public boolean shouldRecoverMineral(boolean onPlatform){
   return allowance()>0&&!onPlatform&&!freshPending().isEmpty();
 }
 public void reset(){pending.clear();seen.clear();deferred.clear();recovered=0;}
}
