package skylyn.minecraft.core;
import java.util.*;
/** L0 advice from observed slot capacity, never from remote inventory reads. */
public final class WarehouseCapacityAdvisor {
 private WarehouseCapacityAdvisor(){}
 public record Capacity(int empty,int slots,Map<String,Integer> mergeRoom){
  public Capacity{if(empty<0||slots<empty||slots>108)throw new IllegalArgumentException();mergeRoom=Map.copyOf(mergeRoom);}
  public int room(String item,int stackLimit){return Math.max(0,empty*Math.max(0,stackLimit)+mergeRoom.getOrDefault(item,0));}
 }
 public record Store(String role,boolean fresh,Capacity capacity,double distance,boolean available){
  public Store{Objects.requireNonNull(role);Objects.requireNonNull(capacity);}
 }
 public record Deposit(Store store,int quantity,double score){}
 public static List<Deposit> rank(Collection<Store> stores,String category,String item,int requested,int stackLimit){
  if(requested<=0||stackLimit<=0)return List.of();
  return stores.stream().filter(s->s.fresh()&&s.available()&&WarehouseNetwork.category(s.role()).equals(category)&&Double.isFinite(s.distance())&&s.distance()>=0)
   .map(s->new Deposit(s,Math.min(requested,s.capacity().room(item,stackLimit)),0))
   .filter(d->d.quantity()>0)
   .map(d->new Deposit(d.store(),d.quantity(),d.quantity()*1.0/requested*8+Math.min(d.quantity(),d.store().capacity().mergeRoom().getOrDefault(item,0))*.15-d.store().distance()*.45))
   .sorted(Comparator.comparingDouble(Deposit::score).reversed().thenComparing(d->d.store().role())).toList();
 }
 /** Travel may resolve stale capacity evidence, but known lack of room
  * for an actually carried surplus item cannot justify a deposit trip.
  * This is a hint, not permission or a commitment to accept cargo. */
 public static boolean mayApproachForDeposit(Store store,String category,String item,int requested,int stackLimit){
  return requested>0&&stackLimit>0&&store.available()&&WarehouseNetwork.category(store.role()).equals(category)
    &&(!store.fresh()||store.capacity().room(item,stackLimit)>0);
 }
 /** An overflow is justified only when every existing category store has fresh evidence
  * and a real pending item cannot fit in any of them. Bound to three stores/category. */
 public static Optional<String> expansion(Collection<Store> stores,String category,String item,int stackLimit){
  var group=stores.stream().filter(s->WarehouseNetwork.category(s.role()).equals(category)).toList();
  if(group.isEmpty()||group.size()>=3||group.stream().anyMatch(s->!s.fresh()||s.capacity().room(item,stackLimit)>0))return Optional.empty();
  var roles=new HashSet<String>();group.forEach(s->roles.add(s.role()));
  for(int n=2;n<=3;n++)if(!roles.contains(category+"#"+n))return Optional.of(category+"#"+n);
  return Optional.empty();
 }
}
