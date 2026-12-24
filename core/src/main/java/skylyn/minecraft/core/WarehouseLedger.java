package skylyn.minecraft.core;
import java.util.*;
/** L2: last confirmed observations and short exclusive quantity reservations.
 * Observation is not permission. The host must revalidate identity, source, capacity and authority. */
public final class WarehouseLedger {
 public record Snapshot(UUID store,long at,Map<String,Integer> stock){
  public Snapshot{Objects.requireNonNull(store);stock=Map.copyOf(stock);if(stock.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException();}
 }
 public record Claim(UUID id,UUID store,String item,UUID actor,UUID mission,int quantity,long expires){}
 /** Stable task-level demand. Deposited stock is protected until actual withdrawal,
  * expiry, observed source loss or explicit cancellation. History is not a source of stock. */
 public record Dependency(UUID id,UUID task,UUID store,String item,int required,int deposited,int received,long expires,UUID actor,UUID mission,String state){
   public int held(){return state.equals("OPEN")?deposited-received:0;}
   public int missing(){return Math.max(0,required-deposited);}
 }
 private final Map<UUID,Dependency> dependencies=new LinkedHashMap<>();
 private final Map<UUID,UUID> openByTask=new HashMap<>();
 private final Set<UUID> depositEffects=new HashSet<>();
 private List<Dependency> open(){return openByTask.values().stream().map(dependencies::get).toList();}
 private final Map<UUID,UUID> dependencyClaims=new HashMap<>();
 public List<Dependency> dependencies(){return List.copyOf(dependencies.values());}
 public void restoreHistory(List<Dependency> saved){
   if(!dependencies.isEmpty()||saved.size()>4096)throw new IllegalArgumentException("dependency archive");
   for(var d:saved){
     if(d.required()<1||d.required()>16||d.received()<0||d.deposited()<d.received()||d.deposited()>d.required()||d.expires()<0)throw new IllegalArgumentException("dependency quantities");
     var historical=new Dependency(d.id(),d.task(),d.store(),d.item(),d.required(),d.deposited(),d.received(),d.expires(),null,null,
       d.state().equals("OPEN")?"RECOVERY_REVIEW":d.state());
     if(dependencies.putIfAbsent(d.id(),historical)!=null)throw new IllegalArgumentException("duplicate dependency");
   }
 }
 public void releaseAllForDormancy(){
   for(var d:open())end(d,"DORMANT_REVIEW");
   claims.clear();dependencyClaims.clear();
 }
 public Optional<Dependency> dependency(UUID task,long now){
   expire(now);return Optional.ofNullable(openByTask.get(task)).map(dependencies::get);
 }
 private Dependency change(Dependency d,int deposited,int received,UUID actor,UUID mission,String state){
   var n=new Dependency(d.id(),d.task(),d.store(),d.item(),d.required(),deposited,received,d.expires(),actor,mission,state);
   dependencies.put(n.id(),n);if(!state.equals("OPEN"))openByTask.remove(d.task(),d.id());return n;
 }
 public Optional<Dependency> request(UUID task,UUID store,String item,int quantity,long now,long expires){
   var old=dependency(task,now);
   if(old.isPresent())return old.filter(d->d.store().equals(store)&&d.item().equals(item));
   if(quantity<1||quantity>16||expires<=now||dependencies.size()>=4096)return Optional.empty();
   var d=new Dependency(UUID.randomUUID(),task,store,item,quantity,0,0,expires,null,null,"OPEN");
   dependencies.put(d.id(),d);openByTask.put(task,d.id());return Optional.of(d);
 }
 public boolean attach(UUID task,UUID actor,UUID mission,long now){
   var d=dependency(task,now).orElse(null);
   if(d==null||actor==null||mission==null||d.mission()!=null&&(!d.mission().equals(mission)||!Objects.equals(d.actor(),actor)))return false;
   change(d,d.deposited(),d.received(),actor,mission,"OPEN");return true;
 }
 public void detach(UUID mission){
   for(var d:open())if(d.state().equals("OPEN")&&mission.equals(d.mission())){
     releaseDependencyClaims(d.id());change(d,d.deposited(),d.received(),null,null,"OPEN");
   }
 }
 private void releaseDependencyClaims(UUID id){
   for(var e:List.copyOf(dependencyClaims.entrySet()))if(e.getValue().equals(id)){claims.remove(e.getKey());dependencyClaims.remove(e.getKey());}
 }
 private void end(Dependency d,String reason){
   releaseDependencyClaims(d.id());change(d,d.deposited(),d.received(),null,null,reason);
 }
 public void cancelTask(UUID task,String reason){
   for(var d:open())if(d.state().equals("OPEN")&&d.task().equals(task))end(d,reason);
 }
 public Optional<Dependency> forMember(UUID actor,UUID mission,UUID store,String item,long now){
   expire(now);return open().stream().filter(d->d.state().equals("OPEN")&&actor.equals(d.actor())&&Objects.equals(mission,d.mission())&&store.equals(d.store())&&item.equals(d.item())).findFirst();
 }
 public Optional<Dependency> donorNeed(UUID actor,UUID store,String item,long now){
   return donorNeed(actor,store,item,now,d->d.actor()!=null);
 }
 /** Caller proves the durable task still exists and may receive supplies.
  * A vacant task holds actual stock, not an invented requester or mission. */
 public Optional<Dependency> donorNeed(UUID actor,UUID store,String item,long now,java.util.function.Predicate<Dependency> taskLive){
   expire(now);return open().stream().filter(d->d.state().equals("OPEN")&&!actor.equals(d.actor())&&store.equals(d.store())&&item.equals(d.item())&&d.missing()>0&&taskLive.test(d))
     .min(Comparator.comparingLong(Dependency::expires).thenComparing(Dependency::id));
 }
 /** Called only after verified native deposit and full observed source snapshot. */
 public int deposit(UUID dependency,UUID donor,UUID effect,int debit,int credit,long now,long age){
   return deposit(dependency,donor,effect,debit,credit,now,age,d->d.actor()!=null);
 }
 /** The same ledger/receipt transaction also supports a detached durable task.
  * No caller may infer task eligibility from stock or deposit alone. */
 public int deposit(UUID dependency,UUID donor,UUID effect,int debit,int credit,long now,long age,java.util.function.Predicate<Dependency> taskLive){
   expire(now);var d=dependencies.get(dependency);
   if(d==null||!d.state().equals("OPEN")||donor.equals(d.actor())||!taskLive.test(d)||debit<=0||debit!=credit||effect==null||depositEffects.contains(effect)||depositEffects.size()>=65536)return 0;
   int n=Math.min(Math.min(d.missing(),credit),available(d.store(),d.item(),now,age));
   depositEffects.add(effect);
   if(n>0)change(d,d.deposited()+n,d.received(),d.actor(),d.mission(),"OPEN");
   return n;
 }
 private int held(UUID store,String item){return open().stream().filter(d->d.store().equals(store)&&d.item().equals(item)).mapToInt(Dependency::held).sum();}
 public int prospective(UUID task,UUID store,String item,long now,long age){
   var d=dependency(task,now).orElse(null);
   if(d==null||d.mission()!=null||!store.equals(d.store())||!item.equals(d.item())||!fresh(store,now,age))return 0;
   return snapshots.get(store).stock().getOrDefault(item,0)>=reserved(store,item,now)?d.held():0;
 }
 public int availableFor(UUID store,String item,UUID actor,UUID mission,long now,long age){
   int ordinary=available(store,item,now,age);
   var d=forMember(actor,mission,store,item,now).orElse(null);
   if(d==null||!fresh(store,now,age)||claims.values().stream().anyMatch(c->actor.equals(c.actor())))return ordinary;
   return snapshots.get(store).stock().getOrDefault(item,0)>=held(store,item)+ordinaryReserved(store,item)?d.held()+ordinary:ordinary;
 }
 public Optional<Claim> reserveFor(UUID store,String item,UUID actor,UUID mission,int quantity,long now,long expires,long age){
   var d=forMember(actor,mission,store,item,now).orElse(null);
   if(d==null||d.held()==0)return reserve(store,item,actor,mission,quantity,now,expires,age);
   int n=Math.min(quantity,d.held());
   if(n<1||expires<now||availableFor(store,item,actor,mission,now,age)<n||claims.values().stream().anyMatch(c->c.actor().equals(actor)))return Optional.empty();
   var c=new Claim(UUID.randomUUID(),store,item,actor,mission,n,Math.min(expires,d.expires()));
   claims.put(c.id(),c);dependencyClaims.put(c.id(),d.id());return Optional.of(c);
 }
 public Optional<UUID> dependencyFor(Claim c){return c==null?Optional.empty():Optional.ofNullable(dependencyClaims.get(c.id()));}
 private int ordinaryReserved(UUID store,String item){return claims.values().stream().filter(c->c.store().equals(store)&&c.item().equals(item)&&!dependencyClaims.containsKey(c.id())).mapToInt(Claim::quantity).sum();}
 public record Provenance(UUID observer,UUID generation,long at){}
 private final Map<UUID,Provenance> provenance=new HashMap<>();
 public Optional<Provenance> provenance(UUID store){return Optional.ofNullable(provenance.get(store));}
 public void observe(UUID store,Map<String,Integer> stock,long now,UUID observer,UUID generation){
   var old=snapshots.get(store);
   if(old!=null&&now<old.at())return;
   observe(store,stock,now);provenance.put(store,new Provenance(observer,generation,now));
 }
 private final Map<UUID,Snapshot> snapshots=new HashMap<>();
 private final Map<UUID,Claim> claims=new HashMap<>();
 public void observe(UUID store,Map<String,Integer> stock,long now){
  var old=snapshots.get(store);if(old!=null&&now<old.at())return;
  snapshots.put(store,new Snapshot(store,now,stock));
  // A source contradiction is not a new supply. Freeze affected obligations instead of inventing replacements.
  var inconsistent=new HashSet<String>();
  for(var d:open())if(d.state().equals("OPEN")&&d.store().equals(store)&&d.held()>0&&stock.getOrDefault(d.item(),0)<held(store,d.item())+ordinaryReserved(store,d.item()))inconsistent.add(d.item());
  for(var d:open())if(d.state().equals("OPEN")&&d.store().equals(store)&&inconsistent.contains(d.item()))end(d,"SOURCE_CHANGED");
 }
 public Optional<Snapshot> snapshot(UUID store){return Optional.ofNullable(snapshots.get(store));}
 public boolean fresh(UUID store,long now,long age){var s=snapshots.get(store);return s!=null&&now>=s.at()&&now-s.at()<=age;}
 public void expire(long now){
  claims.values().removeIf(c->now>c.expires());dependencyClaims.keySet().retainAll(claims.keySet());
  for(var d:open())if(d.state().equals("OPEN")&&now>d.expires())end(d,"EXPIRED");
 }
 public int reserved(UUID store,String item,long now){expire(now);return ordinaryReserved(store,item)+held(store,item);}
 public int available(UUID store,String item,long now,long age){
  if(!fresh(store,now,age))return 0;return Math.max(0,snapshots.get(store).stock().getOrDefault(item,0)-reserved(store,item,now));
 }
 public Optional<Claim> reserve(UUID store,String item,UUID actor,UUID mission,int quantity,long now,long expires,long age){
  if(quantity<1||expires<now||available(store,item,now,age)<quantity||claims.values().stream().anyMatch(c->c.actor().equals(actor)))return Optional.empty();
  var c=new Claim(UUID.randomUUID(),store,item,actor,mission,quantity,expires);claims.put(c.id(),c);return Optional.of(c);
 }
 public boolean current(Claim c,long now){expire(now);return c!=null&&c.equals(claims.get(c.id()));}
 /** Native stock rechecked on arrival, including promises to other actors. */
 public boolean admission(Claim c,int actual,long now){
  if(!current(c,now)||actual<reserved(c.store(),c.item(),now))return false;
  var id=dependencyClaims.get(c.id());if(id==null)return true;
  var d=dependencies.get(id);return d!=null&&d.state().equals("OPEN")&&Objects.equals(c.actor(),d.actor())&&Objects.equals(c.mission(),d.mission())&&d.held()>=c.quantity();
 }
 /** Actual source and destination deltas must agree. No second use of an effect or expired claim. */
 public boolean confirm(Claim c,int actualBefore,int actualAfter,int destinationIncrease,long now){
  if(!admission(c,actualBefore,now)||actualAfter<0||destinationIncrease<=0||destinationIncrease>c.quantity()||actualBefore-actualAfter!=destinationIncrease)return false;
  var id=dependencyClaims.remove(c.id());claims.remove(c.id());
  if(id!=null){var d=dependencies.get(id);int received=d.received()+destinationIncrease;
    change(d,d.deposited(),received,d.actor(),d.mission(),received==d.required()?"RECEIVED":"OPEN");}
  var old=snapshots.get(c.store());
  if(old!=null){var stock=new HashMap<>(old.stock());if(actualAfter==0)stock.remove(c.item());else stock.put(c.item(),actualAfter);observe(c.store(),stock,now);}
  return true;
 }
 public void release(Claim c){if(c!=null&&claims.remove(c.id(),c))dependencyClaims.remove(c.id());}
 public void releaseActor(UUID actor){claims.values().removeIf(c->c.actor().equals(actor));dependencyClaims.keySet().retainAll(claims.keySet());}
 public void invalidate(UUID store){provenance.remove(store);snapshots.remove(store);claims.values().removeIf(c->c.store().equals(store));dependencyClaims.keySet().retainAll(claims.keySet());for(var d:open())if(d.state().equals("OPEN")&&d.store().equals(store))end(d,"STORE_INVALID");}
}
