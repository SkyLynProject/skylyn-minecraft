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
 private record Delivered(Need original,int deposited,int received,int receiptGrace,long receiptUntil){}
 private final Map<UUID,Delivered> delivery=new HashMap<>();
 private final Map<UUID,Integer> rounds=new HashMap<>();
 private final Map<UUID,Set<UUID>> receivedEffects=new HashMap<>();
 public boolean canRequest(UUID mission){return delivery.size()<16&&!requested.contains(mission)&&(rounds.containsKey(mission)||rounds.size()<64)&&rounds.getOrDefault(mission,0)<4;}
 public boolean request(Need n){return request(n,0);}
 /** Optional bounded collection grace after an actual deposit; never extends supply authority. */
 public boolean request(Need n,int receiptGrace){
  if(receiptGrace<0||receiptGrace>400)throw new IllegalArgumentException("receipt grace");
  if(!canRequest(n.mission()))return false;
  needs.put(n.mission(),n);requested.add(n.mission());rounds.merge(n.mission(),1,Integer::sum);delivery.put(n.mission(),new Delivered(n,0,0,receiptGrace,n.expires()));return true;
 }
 public List<Need> snapshot(long now,Predicate<Need> live){return needs.values().stream().filter(n->now>=n.issued()&&now<=n.expires()&&live.test(n)).toList();}
 public List<Need> active(long now,Predicate<Need> live){
  // Check the original request even after the final deposit removed it from
  // needs. Invalid authority ends both windows; supply expiry ends only
  // donor work. Actual warehouse goods are never rolled back.
  // The live predicate checks request identity/authority, not remaining quantity.
  for(var it=delivery.entrySet().iterator();it.hasNext();){
    var entry=it.next();var n=entry.getValue().original();
    var d=entry.getValue();
    if(now<n.issued()||!live.test(n)){
      requested.remove(entry.getKey());needs.remove(entry.getKey());it.remove();continue;
    }
    // The original deadline stops new donor work, independently of pickup.
    if(now>n.expires())needs.remove(entry.getKey());
    if(!needs.containsKey(entry.getKey())&&(d.deposited()<=d.received()||now>d.receiptUntil())){
      requested.remove(entry.getKey());it.remove();
    }
  }
  return List.copyOf(needs.values());
 }
 public boolean waiting(UUID mission,long now,Predicate<Need> live){
  return active(now,live).stream().anyMatch(n->n.mission().equals(mission));
 }
 /** Advisory receipt state: a verified deposit is neither a reservation nor an inventory gain. */
 public record Receipt(Need original,int round,int outstanding){
  public Receipt{Objects.requireNonNull(original);if(round<1||round>4||outstanding<1||outstanding>original.quantity())throw new IllegalArgumentException();}
  public boolean sameRequest(Receipt other){return other!=null&&round==other.round()&&original.equals(other.original());}
  public int quantity(int held,int required,int available){
   if(held<0||required<0||available<0)throw new IllegalArgumentException();
   return Math.min(outstanding,Math.min(available,Math.max(0,required-held)));
  }
 }
 public Optional<Receipt> receipt(UUID mission,UUID requester,long now,Predicate<Need> live){
  var d=delivery.get(mission);if(d==null)return Optional.empty();var n=d.original();
  if(!n.requester().equals(requester)||now<n.issued()||now>d.receiptUntil()||!live.test(n)||d.deposited()<=d.received())return Optional.empty();
  return Optional.of(new Receipt(n,rounds.get(mission),d.deposited()-d.received()));
 }
 public Optional<Need> match(UUID donor,UUID store,String item,String category,long now,Predicate<Need> live){
  return active(now,live).stream().filter(n->!n.requester().equals(donor)&&n.store().equals(store)&&n.item().equals(item)&&n.category().equals(category))
   .min(Comparator.comparingLong(Need::issued).thenComparing(Need::mission));
 }
 public int deposited(UUID mission,UUID donor,UUID store,String item,String category,int debit,int credit,long now,Predicate<Need> live){
  active(now,live);var n=needs.get(mission);
  if(n==null||n.requester().equals(donor)||!n.store().equals(store)||!n.item().equals(item)||!n.category().equals(category)||debit<=0||debit!=credit)return 0;
  int applied=Math.min(n.quantity(),credit);
  var d=delivery.get(mission);
  if(d==null)return 0;
  long until=Math.max(d.receiptUntil(),now>Long.MAX_VALUE-d.receiptGrace()?Long.MAX_VALUE:now+d.receiptGrace());
  delivery.put(mission,new Delivered(d.original(),d.deposited()+applied,d.received(),d.receiptGrace(),until));
  if(applied==n.quantity())needs.remove(mission);
  else needs.put(mission,new Need(n.mission(),n.requester(),n.store(),n.item(),n.category(),n.quantity()-applied,n.issued(),n.expires()));
  return applied;
 }
 /** Actual requester receipt of matching warehouse stock. This is not
  * source attribution: ordinary demands do not reserve particular units.
  * Only observed receipts up to confirmed deposits can reopen the request slot. */
 public int received(UUID mission,UUID requester,UUID effect,UUID store,String item,int debit,int credit,long now,Predicate<Need> live){
  active(now,live);var d=delivery.get(mission);if(d==null)return 0;var n=d.original();
  if(!n.requester().equals(requester)||!n.store().equals(store)||!n.item().equals(item)
     ||now<n.issued()||now>d.receiptUntil()||debit<=0||debit!=credit)return 0;
  int applied=Math.min(credit,d.deposited()-d.received());if(applied<=0||effect==null)return 0;
  var effects=receivedEffects.computeIfAbsent(mission,k->new HashSet<>());
  if(effects.size()>=64||!effects.add(effect))return 0;
  int total=d.received()+applied;
  if(total==d.deposited()&&!needs.containsKey(mission)){delivery.remove(mission);requested.remove(mission);}
  else delivery.put(mission,new Delivered(n,d.deposited(),total,d.receiptGrace(),d.receiptUntil()));
  return applied;
 }
 public void close(UUID mission){needs.remove(mission);requested.remove(mission);delivery.remove(mission);rounds.remove(mission);receivedEffects.remove(mission);}
}
