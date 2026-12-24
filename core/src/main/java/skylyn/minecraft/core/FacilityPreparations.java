package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L2 advisory custody of actually observed intermediate products.
 * Reconciliation never grants authority, moves stock, or credits an effect.
 * Stable role/site requests survive member leases. One physical unit can
 * account for at most one request; disappeared stock/member/site drops custody. */
public final class FacilityPreparations {
 public record Request(String role,String item,Cell site){}
 public record Carrier(UUID actor,Map<String,Integer> stock,Set<String> eligibleRoles,String activeRole){
   public Carrier{Objects.requireNonNull(actor);stock=Map.copyOf(stock);eligibleRoles=Set.copyOf(eligibleRoles);}
 }
 public record Binding(Request request,UUID actor){}
 private Map<String,Binding> bindings=Map.of();
 public Optional<Binding> binding(String role){return Optional.ofNullable(bindings.get(role));}
 public Map<String,Binding> snapshot(){return bindings;}
 private static boolean has(Request r,Carrier c,Map<UUID,Map<String,Integer>> remaining){
   return c.eligibleRoles().contains(r.role())&&remaining.get(c.actor()).getOrDefault(r.item(),0)>0;
 }
 private static void bind(Request r,Carrier c,Map<String,Binding> next,Map<UUID,Map<String,Integer>> remaining){
   remaining.get(c.actor()).merge(r.item(),-1,Integer::sum);next.put(r.role(),new Binding(r,c.actor()));
 }
 public void reconcile(List<Request> requests,Collection<Carrier> carriers){
   var next=new LinkedHashMap<String,Binding>();var remaining=new HashMap<UUID,Map<String,Integer>>();
   var byActor=new TreeMap<UUID,Carrier>();
   for(var c:carriers){
     if(byActor.putIfAbsent(c.actor(),c)!=null)throw new IllegalArgumentException("duplicate carrier");
     remaining.put(c.actor(),new HashMap<>(c.stock()));
   }
   var roles=new HashSet<String>();
   for(var r:requests)if(!roles.add(r.role()))throw new IllegalArgumentException("duplicate request");
   // A current owner with the actual product has made progress. Preserve
   // that unit before considering idle opportunities.
   for(var r:requests)byActor.values().stream().filter(c->r.role().equals(c.activeRole())&&has(r,c,remaining)).findFirst().ifPresent(c->bind(r,c,next,remaining));
   // Retain a still-real previous binding even after the priority order or
   // individual mission changes. It must still match the same role/item/site.
   for(var r:requests)if(!next.containsKey(r.role())){
     var old=bindings.get(r.role());var c=old==null?null:byActor.get(old.actor());
     if(old!=null&&old.request().equals(r)&&c!=null&&has(r,c,remaining))bind(r,c,next,remaining);
   }
   for(var r:requests)if(!next.containsKey(r.role())){
     byActor.values().stream().filter(c->has(r,c,remaining))
       .sorted(Comparator.comparingInt((Carrier c)->c.activeRole()==null?0:1).thenComparing(Carrier::actor))
       .findFirst().ifPresent(c->bind(r,c,next,remaining));
   }
   bindings=Map.copyOf(next);
 }
}
