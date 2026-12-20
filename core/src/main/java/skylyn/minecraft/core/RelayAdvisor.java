package skylyn.minecraft.core;
import java.util.*;
/** Advice only: two owned stores, fresh observations and an empty destination slot. */
public final class RelayAdvisor {
 private RelayAdvisor(){}
 public record Store(UUID id,String role,boolean fresh,int emptySlots,Map<String,Integer> stock){
  public Store{Objects.requireNonNull(id);Objects.requireNonNull(role);stock=Map.copyOf(stock);if(emptySlots<0||stock.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();}
 }
 public record Proposal(UUID source,UUID destination,String category,String item,int quantity){}
 public static List<Proposal> advise(Collection<Store> stores){
  var out=new ArrayList<Proposal>();
  for(var from:stores)for(var to:stores){
   String category=WarehouseNetwork.category(from.role());
   if(from.id().equals(to.id())||!from.fresh()||!to.fresh()||from.emptySlots()>0||to.emptySlots()<2
     ||!category.equals(WarehouseNetwork.category(to.role()))||!Set.of("materials","minerals").contains(category))continue;
   for(var item:from.stock().entrySet()){
    int gap=item.getValue()-to.stock().getOrDefault(item.getKey(),0);
    if(gap>=16)out.add(new Proposal(from.id(),to.id(),category,item.getKey(),Math.min(16,gap/2)));
   }
  }
  return out.stream().sorted(Comparator.comparingInt(Proposal::quantity).reversed().thenComparing(Proposal::item)
    .thenComparing(Proposal::source).thenComparing(Proposal::destination)).limit(8).toList();
 }
}
