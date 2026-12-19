package skylyn.minecraft.core;
import java.util.*;
/** L2: one bounded group haul, both endpoints locked against other group transfers.
 * The source quantity claim is managed separately by WarehouseLedger. */
public final class RelayReservations {
 public record Lease(UUID id,UUID actor,UUID source,UUID destination,long expires){}
 private Lease active;
 public Optional<Lease> reserve(UUID actor,UUID source,UUID destination,long now,long expires){
  if(source.equals(destination)||expires<now||current(now).isPresent())return Optional.empty();
  active=new Lease(UUID.randomUUID(),actor,source,destination,expires);return Optional.of(active);
 }
 public Optional<Lease> current(long now){if(active!=null&&now>active.expires())active=null;return Optional.ofNullable(active);}
 public boolean valid(Lease lease,long now){return current(now).filter(lease::equals).isPresent();}
 public boolean locked(UUID store,long now){return current(now).filter(x->x.source().equals(store)||x.destination().equals(store)).isPresent();}
 public void release(Lease lease){if(Objects.equals(active,lease))active=null;}
 public void invalidate(UUID store){if(active!=null&&(active.source().equals(store)||active.destination().equals(store)))active=null;}
}
