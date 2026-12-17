package skylyn.minecraft.core;
import java.util.*;
/** Session-local exclusive source designation; not proof of ownership or native legality. */
public final class ResourceOfferLedger {
 public record Offer(UUID id,UUID source,UUID recipient,Knowledge.Scope scope,long expires){
  public Offer{Objects.requireNonNull(id);Objects.requireNonNull(source);Objects.requireNonNull(recipient);Objects.requireNonNull(scope);if(!recipient.equals(scope.observer())||expires<0)throw new IllegalArgumentException();}
 }
 private final Map<UUID,Offer> sources=new HashMap<>();
 private final int capacity;
 public ResourceOfferLedger(int capacity){if(capacity<1)throw new IllegalArgumentException();this.capacity=capacity;}
 public boolean designate(Offer offer,long now){
  expire(now);if(now<0||offer.expires()<now||sources.size()>=capacity||sources.containsKey(offer.source()))return false;
  sources.put(offer.source(),offer);return true;
 }
 public boolean current(Offer offer,Knowledge.Scope scope,long now){
  return now>=0&&now<=offer.expires()&&offer.scope().equals(scope)&&offer.equals(sources.get(offer.source()));
 }
 public boolean consume(Offer offer,Knowledge.Scope scope,long now){
  return current(offer,scope,now)&&sources.remove(offer.source(),offer);
 }
 public void revokeRecipient(UUID recipient){sources.values().removeIf(o->o.recipient().equals(recipient));}
 public void revokeSource(UUID source){sources.remove(source);}
 public void expire(long now){sources.values().removeIf(o->now>o.expires());}
}
