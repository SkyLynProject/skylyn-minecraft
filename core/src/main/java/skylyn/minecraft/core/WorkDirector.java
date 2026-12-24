package skylyn.minecraft.core;
import java.util.*;
/** Local ranking of L0 supplied feasible offers. M61 uses this within L3 task scope.
 * Domain priorities express needs, not a game progression script. */
public final class WorkDirector {
 public enum Kind { DEFEND, EVADE, EAT, ACQUIRE_FOOD, ACQUIRE, PICKUP, PRODUCE, FACILITY, HAUL, INSPECT, SEED_GATHER, TILL, PLANT, HARVEST, ROAD, LIGHT, SCOUT, REPLANT, FEED_ANIMAL }
 public record Offer(Kind kind,String target,double benefit,double effort,boolean observed,boolean authorized){
   public Offer {Objects.requireNonNull(kind); Objects.requireNonNull(target);if(!Double.isFinite(benefit)||!Double.isFinite(effort)||effort<0)throw new IllegalArgumentException();}
   public String identity(){return kind+":"+target;}
 }
 public record Decision(Offer offer,double score){}
 public static Optional<Decision> choose(Collection<Offer> offers,Set<String> cooling){
   return choose(offers,cooling,o->o.benefit/(1+o.effort));
 }
 public static Optional<Decision> choose(Collection<Offer> offers,Set<String> cooling,java.util.function.ToDoubleFunction<Offer> score){
   return offers.stream().filter(o->o.observed&&o.authorized&&!cooling.contains(o.identity())&&o.benefit>0)
     .map(o->new Decision(o,score.applyAsDouble(o))).filter(d->Double.isFinite(d.score())&&d.score()>0)
     .max(Comparator.comparingDouble(Decision::score).thenComparing(d->d.offer.identity()));
 }
 /** Bounded semantic sampling of an already ordered candidate list.
  * Preserves order inside each kind. No admission or ownership is inferred. */
 public static <T> List<T> diversePrefix(List<T> ordered,java.util.function.Function<T,String> kind,int limit){
   if(limit<0)throw new IllegalArgumentException("limit");
   var groups=new LinkedHashMap<String,ArrayDeque<T>>();
   for(T value:ordered)groups.computeIfAbsent(Objects.requireNonNull(kind.apply(value)),k->new ArrayDeque<>()).add(value);
   var result=new ArrayList<T>();
   while(!groups.isEmpty()&&result.size()<limit){
     for(var it=groups.values().iterator();it.hasNext()&&result.size()<limit;){
       var queue=it.next();result.add(queue.removeFirst());if(queue.isEmpty())it.remove();
     }
   }
   return List.copyOf(result);
 }
 /** L2 short-lived execution claims; persistent responsibilities are held by SettlementCommitments. */
 public static final class Ledger {
   public record Task(UUID id,UUID actor,Offer offer,String exclusive,long issued){}
   private final Map<UUID,Task> tasks=new HashMap<>();private final Map<String,UUID> claims=new HashMap<>();private final Map<String,Task> dropClaims=new HashMap<>();
   public Optional<Task> start(UUID actor,Offer offer,String exclusive,long now){
     if(tasks.containsKey(actor)||!offer.observed()||!offer.authorized()||!free(exclusive))return Optional.empty();
     var t=new Task(UUID.randomUUID(),actor,offer,exclusive,now);tasks.put(actor,t);if(exclusive!=null)claims.put(exclusive,actor);return Optional.of(t);
   }
   public Optional<Task> current(UUID a){return Optional.ofNullable(tasks.get(a));}
   public boolean free(String key){return key==null||!claims.containsKey(key)&&!dropClaims.containsKey(key);}
   /** Reserve an additional observed resource for the same admitted local task. */
   public boolean extend(Task t,String key){
     if(key==null||!t.equals(tasks.get(t.actor))||!free(key))return false;
     if(claims.values().stream().filter(t.actor::equals).count()>=8)return false;
     claims.put(key,t.actor);return true;
   }
   public boolean releaseExtra(Task t,String key){
     return key!=null&&!Objects.equals(t.exclusive,key)&&t.equals(tasks.get(t.actor))&&claims.remove(key,t.actor);
   }
   /** Separate bounded drop claims do not consume the eight block-position claims. */
   public boolean reserveDrop(Task t,String key){
     if(key==null||!t.equals(tasks.get(t.actor))||!free(key)||dropClaims.values().stream().filter(t::equals).count()>=32)return false;
     dropClaims.put(key,t);return true;
   }
   public boolean ownsDrop(Task t,String key){return t!=null&&t.equals(tasks.get(t.actor))&&t.equals(dropClaims.get(key));}
   public boolean releaseDrop(Task t,String key){return t!=null&&t.equals(tasks.get(t.actor))&&dropClaims.remove(key,t);}
   public void releaseDrops(Task t){dropClaims.entrySet().removeIf(e->e.getValue().equals(t));}
   public boolean finish(Task t){if(!t.equals(tasks.get(t.actor)))return false;releaseDrops(t);tasks.remove(t.actor);claims.entrySet().removeIf(e->e.getValue().equals(t.actor));return true;}
 }
}
