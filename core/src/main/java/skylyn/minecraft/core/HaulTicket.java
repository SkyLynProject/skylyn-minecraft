package skylyn.minecraft.core;
import java.util.*;
/** L2 ledger for a two-leg haul. Host must revalidate both endpoints, authority,
 * actual native deltas and capacity; no world changes are performed here. */
public final class HaulTicket {
 public enum State { RESERVED, IN_TRANSIT, DELIVERED, CANCELLED, CARGO_HELD, UNCERTAIN }
 private final UUID id=UUID.randomUUID(),actor,source,destination;
 private final String item;private final int quantity;private final long expires;
 private State state=State.RESERVED;private int cargo,delivered;
 public HaulTicket(UUID actor,UUID source,UUID destination,String item,int quantity,long expires){
  this.actor=Objects.requireNonNull(actor);this.source=Objects.requireNonNull(source);
  this.destination=Objects.requireNonNull(destination);this.item=Objects.requireNonNull(item);
  if(source.equals(destination)||quantity<=0||item.isBlank()||expires<0)throw new IllegalArgumentException();
  this.quantity=quantity;this.expires=expires;
 }
 public UUID id(){return id;}public UUID actor(){return actor;}public UUID source(){return source;}public UUID destination(){return destination;}
 public String item(){return item;}public int quantity(){return quantity;}
 public State state(){return state;}public int cargo(){return cargo;}public int delivered(){return delivered;}
 public boolean pickup(long now,boolean authorized,int sourceDebit,int actorCredit){
  if(state!=State.RESERVED)return false;
  if(sourceDebit<0||actorCredit<0||sourceDebit!=actorCredit||sourceDebit>quantity){state=State.UNCERTAIN;return false;}
  if(!authorized||now>expires){if(sourceDebit>0){cargo=actorCredit;state=State.UNCERTAIN;}else cancel();return false;}
  if(sourceDebit==0)return false;
  cargo=actorCredit;state=State.IN_TRANSIT;return true;
 }
 public boolean deliver(long now,boolean authorized,int actorDebit,int destinationCredit){
  if(state!=State.IN_TRANSIT)return false;
  if(actorDebit<0||destinationCredit<0||actorDebit!=destinationCredit||actorDebit>cargo){state=State.UNCERTAIN;return false;}
  if(!authorized||now>expires){if(actorDebit>0){cargo-=actorDebit;state=State.UNCERTAIN;}else cancel();return false;}
  if(actorDebit==0)return false;
  cargo-=actorDebit;delivered+=destinationCredit;
  if(cargo==0)state=State.DELIVERED;return true;
 }
 public void uncertain(){if(state==State.RESERVED||state==State.IN_TRANSIT)state=State.UNCERTAIN;}
 public void cancel(){if(state==State.RESERVED)state=State.CANCELLED;else if(state==State.IN_TRANSIT)state=State.CARGO_HELD;}
 public void expire(long now){if(now>expires)cancel();}
}
