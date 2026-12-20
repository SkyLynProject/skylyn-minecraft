package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;

/** L2 bounded requests for actual warehouse deposits, not shared stock reservations.
 * A deposit is not proof of requester receipt or completion of a production mission. */
public final class MaterialDemandBoard {
 public record Need(UUID mission,UUID requester,UUID store,String item,String category,int quantity,long issued,long expires){
  public Need{
   Objects.requireNonNull(mission);Objects.requireNonNull(requester);Objects.requireNonNull(store);Objects.requireNonNull(item);Objects.requireNonNull(category);
   if(item.isBlank()||category.isBlank()||quantity<1||quantity>16||issued<0||expires<=issued)throw new IllegalArgumentException();
  }
 }
 private final Map<UUID,Need> needs=new LinkedHashMap<>();
 private final Set<UUID> requested=new HashSet<>();
 public boolean canRequest(UUID mission){return needs.size()<16&&!requested.contains(mission)&&requested.size()<64;}
 public boolean request(Need n){
  if(!canRequest(n.mission()))return false;
  needs.put(n.mission(),n);requested.add(n.mission());return true;
 }
 public List<Need> snapshot(long now,Predicate<Need> live){return needs.values().stream().filter(n->now>=n.issued()&&now<=n.expires()&&live.test(n)).toList();}
 public List<Need> active(long now,Predicate<Need> live){
  needs.values().removeIf(n->now<n.issued()||now>n.expires()||!live.test(n));
  return List.copyOf(needs.values());
 }
 public boolean waiting(UUID mission,long now,Predicate<Need> live){
  return active(now,live).stream().anyMatch(n->n.mission().equals(mission));
 }
 public Optional<Need> match(UUID donor,UUID store,String item,String category,long now,Predicate<Need> live){
  return active(now,live).stream().filter(n->!n.requester().equals(donor)&&n.store().equals(store)&&n.item().equals(item)&&n.category().equals(category))
   .min(Comparator.comparingLong(Need::issued).thenComparing(Need::mission));
 }
 public int deposited(UUID mission,UUID donor,UUID store,String item,String category,int debit,int credit,long now,Predicate<Need> live){
  active(now,live);var n=needs.get(mission);
  if(n==null||n.requester().equals(donor)||!n.store().equals(store)||!n.item().equals(item)||!n.category().equals(category)||debit<=0||debit!=credit)return 0;
  int applied=Math.min(n.quantity(),credit);
  if(applied==n.quantity())needs.remove(mission);
  else needs.put(mission,new Need(n.mission(),n.requester(),n.store(),n.item(),n.category(),n.quantity()-applied,n.issued(),n.expires()));
  return applied;
 }
 public void close(UUID mission){needs.remove(mission);requested.remove(mission);}
}
