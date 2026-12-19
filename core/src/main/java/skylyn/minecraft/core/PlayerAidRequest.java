package skylyn.minecraft.core;
import java.util.*;
/** L2 request state; request is permission to deliver, never permission to take player items. */
public final class PlayerAidRequest {
 public enum State { OPEN, FULFILLED, CANCELLED, EXPIRED, UNCERTAIN }
 public record Claim(UUID id,UUID actor,String item,int quantity){}
 private final UUID id=UUID.randomUUID(),player;
 private final String category,exactItem;
 private final int requested;private final long expires;
 private int delivered;private State state=State.OPEN;private Claim claim;
 public PlayerAidRequest(UUID player,String category,String exactItem,int requested,long expires){
  this.player=Objects.requireNonNull(player);this.category=Objects.requireNonNull(category);this.exactItem=exactItem;
  if(requested<1||requested>16||expires<0||category.isBlank()||(exactItem==null&&!category.equals("food"))||(exactItem!=null&&exactItem.isBlank()))throw new IllegalArgumentException();
  this.requested=requested;this.expires=expires;
 }
 public UUID id(){return id;}public UUID player(){return player;}public String category(){return category;}public String exactItem(){return exactItem;}
 public int requested(){return requested;}public int delivered(){return delivered;}public int remaining(){return requested-delivered;}public State state(){return state;}
 public boolean open(long now){if(state==State.OPEN&&now>expires){state=State.EXPIRED;claim=null;}return state==State.OPEN;}
 public boolean matches(String item,String role){return category.equals(role)&&(exactItem==null||exactItem.equals(item));}
 public Optional<Claim> reserve(UUID actor,String item,String role,int qty,long now){
  if(!open(now)||claim!=null||qty<1||qty>remaining()||!matches(item,role))return Optional.empty();
  claim=new Claim(UUID.randomUUID(),Objects.requireNonNull(actor),Objects.requireNonNull(item),qty);return Optional.of(claim);
 }
 public boolean valid(Claim c,long now){return c!=null&&open(now)&&c.equals(claim);}
 public boolean busy(long now){return open(now)&&claim!=null;}
 public boolean confirm(Claim c,UUID recipient,int debit,int credit,long now){
  if(!valid(c,now)||!player.equals(recipient))return false;
  if(debit!=credit||debit<0||debit>c.quantity()){uncertain();return false;}
  if(debit==0)return false;
  delivered+=credit;claim=null;if(delivered==requested)state=State.FULFILLED;return true;
 }
 public void release(Claim c){if(Objects.equals(claim,c))claim=null;}
 public boolean cancel(UUID requester){if(!player.equals(requester)||state!=State.OPEN)return false;state=State.CANCELLED;claim=null;return true;}
 public void uncertain(){if(state==State.OPEN){state=State.UNCERTAIN;claim=null;}}
}
