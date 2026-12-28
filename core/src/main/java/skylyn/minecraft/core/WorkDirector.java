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
   private static final class Active {
     final Task task;
     final Set<String> blocks=new HashSet<>(),drops=new HashSet<>();
     Active(Task task){this.task=task;}
   }
   private final Map<UUID,Active> tasks=new HashMap<>();
   // One reverse index preserves cross-category exclusivity. Bounded
   // per-task key sets avoid scanning other actors' reservations.
   private final Map<String,Task> claims=new HashMap<>();
   private Active active(Task t){
     if(t==null)return null;
     var entry=tasks.get(t.actor());return entry!=null&&t.equals(entry.task)?entry:null;
   }
   public Optional<Task> start(UUID actor,Offer offer,String exclusive,long now){
     if(tasks.containsKey(actor)||!offer.observed()||!offer.authorized()||!free(exclusive))return Optional.empty();
     var t=new Task(UUID.randomUUID(),actor,offer,exclusive,now);var entry=new Active(t);
     tasks.put(actor,entry);
     if(exclusive!=null){entry.blocks.add(exclusive);claims.put(exclusive,t);}
     return Optional.of(t);
   }
   public Optional<Task> current(UUID a){var entry=tasks.get(a);return entry==null?Optional.empty():Optional.of(entry.task);}
   public boolean free(String key){return key==null||!claims.containsKey(key);}
   /** Reserve an additional observed resource for the same admitted local task. */
   public boolean extend(Task t,String key){
     var entry=active(t);
     if(entry==null||key==null||!free(key)||entry.blocks.size()>=8)return false;
     entry.blocks.add(key);claims.put(key,t);return true;
   }
   public boolean releaseExtra(Task t,String key){
     var entry=active(t);
     if(entry==null||key==null||Objects.equals(t.exclusive(),key)||!entry.blocks.remove(key))return false;
     return claims.remove(key,t);
   }
   /** Separate bounded drop claims do not consume the eight block-position claims. */
   public boolean reserveDrop(Task t,String key){
     var entry=active(t);
     if(entry==null||key==null||!free(key)||entry.drops.size()>=32)return false;
     entry.drops.add(key);claims.put(key,t);return true;
   }
   public boolean ownsDrop(Task t,String key){var entry=active(t);return entry!=null&&entry.drops.contains(key)&&t.equals(claims.get(key));}
   public boolean releaseDrop(Task t,String key){
     var entry=active(t);
     return entry!=null&&entry.drops.remove(key)&&claims.remove(key,t);
   }
   public void releaseDrops(Task t){
     var entry=active(t);if(entry==null)return;
     for(var key:entry.drops)claims.remove(key,t);
     entry.drops.clear();
   }
   public boolean finish(Task t){
     var entry=active(t);if(entry==null)return false;
     releaseDrops(t);
     for(var key:entry.blocks)claims.remove(key,t);
     tasks.remove(t.actor(),entry);return true;
   }
 }
}
