package skylyn.minecraft.core;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Optional;

/** Bounded, owner-thread, session-local evidence. No authority to execute actions. */
public final class CombatEvidence {
 public record Snapshot(UUID task,UUID actor,UUID target,long startTick,long endTick,
  String status,int attempts,int observedHits,float damageDealt,float damageTaken,
  int pursuits,int guardStarts,int additionalThreats,boolean threatSaturated,
  int projectiles,boolean projectileSaturated) {
  public Snapshot withStatus(String next,long tick){
   return new Snapshot(task,actor,target,startTick,tick,next,attempts,observedHits,
    damageDealt,damageTaken,pursuits,guardStarts,additionalThreats,threatSaturated,projectiles,projectileSaturated);
  }
 }
 private final int capacity;
 private final LinkedHashMap<UUID,Snapshot> latest=new LinkedHashMap<>();
 public CombatEvidence(int capacity){if(capacity<1)throw new IllegalArgumentException();this.capacity=capacity;}
 public void record(Snapshot snapshot){
  latest.remove(snapshot.actor());latest.put(snapshot.actor(),snapshot);
  while(latest.size()>capacity)latest.remove(latest.keySet().iterator().next());
 }
 public boolean update(UUID actor,UUID task,String status,long tick){
  var old=latest.get(actor);
  if(old==null||!old.task().equals(task)||tick<old.endTick())return false;
  record(old.withStatus(status,tick));return true;
 }
 public Optional<Snapshot> latest(UUID actor){return Optional.ofNullable(latest.get(actor));}
 public void clear(){latest.clear();}
}
