package skylyn.minecraft.core;
import java.util.*;
/** L2 pool of bounded hauls. One actor and each physical store endpoint
 * are exclusive; independent endpoints can operate concurrently.
 * Source quantity remains owned by WarehouseLedger. */
public final class RelayReservations {
 public record Lease(UUID id,UUID actor,UUID source,UUID destination,long expires){}
 private final Map<UUID,Lease> leases=new LinkedHashMap<>();
 private final int capacity;
 private int admissionLimit;
 public RelayReservations(){this(1);}
 public RelayReservations(int capacity){if(capacity<1||capacity>16)throw new IllegalArgumentException();this.capacity=capacity;this.admissionLimit=capacity;}
 public int capacity(){return capacity;}
 public int admissionLimit(){return admissionLimit;}
 public void setAdmissionLimit(int limit){if(limit<0||limit>capacity)throw new IllegalArgumentException("admission limit");admissionLimit=limit;}
 public List<Lease> active(long now){leases.values().removeIf(l->now>l.expires());return List.copyOf(leases.values());}
 public boolean available(UUID actor,UUID source,UUID destination,long now){
  Objects.requireNonNull(actor);Objects.requireNonNull(source);Objects.requireNonNull(destination);
  var current=active(now);
  return !source.equals(destination)&&current.size()<admissionLimit&&current.stream().noneMatch(l->l.actor().equals(actor)||
    l.source().equals(source)||l.destination().equals(source)||l.source().equals(destination)||l.destination().equals(destination));
 }
 public Optional<Lease> reserve(UUID actor,UUID source,UUID destination,long now,long expires){
  if(now<0||expires<now||!available(actor,source,destination,now))return Optional.empty();
  var l=new Lease(UUID.randomUUID(),actor,source,destination,expires);leases.put(l.id(),l);return Optional.of(l);
 }
 /** Compatibility projection only; callers that allocate use available(). */
 public Optional<Lease> current(long now){return active(now).stream().findFirst();}
 public boolean valid(Lease lease,long now){active(now);return lease!=null&&lease.equals(leases.get(lease.id()));}
 public boolean retains(Lease lease,HaulTicket haul,long now){
  return valid(lease,now)&&haul!=null&&lease.actor().equals(haul.actor())&&
   lease.source().equals(haul.source())&&lease.destination().equals(haul.destination())&&
   (haul.state()==HaulTicket.State.RESERVED||haul.state()==HaulTicket.State.IN_TRANSIT);
 }
 public boolean locked(UUID store,long now){return active(now).stream().anyMatch(x->x.source().equals(store)||x.destination().equals(store));}
 public void release(Lease lease){if(lease!=null)leases.remove(lease.id(),lease);}
 public void invalidate(UUID store){leases.values().removeIf(x->x.source().equals(store)||x.destination().equals(store));}
}
