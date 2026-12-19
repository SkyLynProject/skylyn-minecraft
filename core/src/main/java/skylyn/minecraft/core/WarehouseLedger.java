package skylyn.minecraft.core;
import java.util.*;
/** L2: last confirmed observations and short exclusive quantity reservations.
 * Observation is not permission. The host must revalidate identity, source, capacity and authority. */
public final class WarehouseLedger {
 public record Snapshot(UUID store,long at,Map<String,Integer> stock){
  public Snapshot{Objects.requireNonNull(store);stock=Map.copyOf(stock);if(stock.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException();}
 }
 public record Claim(UUID id,UUID store,String item,UUID actor,UUID mission,int quantity,long expires){}
 private final Map<UUID,Snapshot> snapshots=new HashMap<>();
 private final Map<UUID,Claim> claims=new HashMap<>();
 public void observe(UUID store,Map<String,Integer> stock,long now){
  var old=snapshots.get(store);if(old==null||now>=old.at())snapshots.put(store,new Snapshot(store,now,stock));
 }
 public Optional<Snapshot> snapshot(UUID store){return Optional.ofNullable(snapshots.get(store));}
 public boolean fresh(UUID store,long now,long age){var s=snapshots.get(store);return s!=null&&now>=s.at()&&now-s.at()<=age;}
 public void expire(long now){claims.values().removeIf(c->now>c.expires());}
 public int reserved(UUID store,String item,long now){expire(now);return claims.values().stream().filter(c->c.store().equals(store)&&c.item().equals(item)).mapToInt(Claim::quantity).sum();}
 public int available(UUID store,String item,long now,long age){
  if(!fresh(store,now,age))return 0;return Math.max(0,snapshots.get(store).stock().getOrDefault(item,0)-reserved(store,item,now));
 }
 public Optional<Claim> reserve(UUID store,String item,UUID actor,UUID mission,int quantity,long now,long expires,long age){
  if(quantity<1||expires<now||available(store,item,now,age)<quantity||claims.values().stream().anyMatch(c->c.actor().equals(actor)))return Optional.empty();
  var c=new Claim(UUID.randomUUID(),store,item,actor,mission,quantity,expires);claims.put(c.id(),c);return Optional.of(c);
 }
 public boolean current(Claim c,long now){expire(now);return c!=null&&c.equals(claims.get(c.id()));}
 /** Native stock rechecked on arrival, including promises to other actors. */
 public boolean admission(Claim c,int actual,long now){
  return current(c,now)&&actual>=reserved(c.store(),c.item(),now);
 }
 /** Actual source and destination deltas must agree. No second use of an effect or expired claim. */
 public boolean confirm(Claim c,int actualBefore,int actualAfter,int destinationIncrease,long now){
  if(!admission(c,actualBefore,now)||actualAfter<0||destinationIncrease<=0||destinationIncrease>c.quantity()||actualBefore-actualAfter!=destinationIncrease)return false;
  claims.remove(c.id());var old=snapshots.get(c.store());
  if(old!=null){var stock=new HashMap<>(old.stock());if(actualAfter==0)stock.remove(c.item());else stock.put(c.item(),actualAfter);observe(c.store(),stock,now);}
  return true;
 }
 public void release(Claim c){if(c!=null)claims.remove(c.id(),c);}
 public void releaseActor(UUID actor){claims.values().removeIf(c->c.actor().equals(actor));}
 public void invalidate(UUID store){snapshots.remove(store);claims.values().removeIf(c->c.store().equals(store));}
}
