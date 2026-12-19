package skylyn.minecraft.core;
import java.util.*;
/** L1 policy over L0 supplied feasible offers. No world access or action submission.
 * Domain priorities express needs, not a game progression script. */
public final class WorkDirector {
 public enum Kind { DEFEND, EVADE, EAT, ACQUIRE_FOOD, ACQUIRE, PRODUCE, FACILITY, HAUL, ROAD, LIGHT, SCOUT }
 public record Offer(Kind kind,String target,double benefit,double effort,boolean observed,boolean authorized){
   public Offer {Objects.requireNonNull(kind); Objects.requireNonNull(target);if(!Double.isFinite(benefit)||!Double.isFinite(effort)||effort<0)throw new IllegalArgumentException();}
   public String identity(){return kind+":"+target;}
 }
 public record Decision(Offer offer,double score){}
 public static Optional<Decision> choose(Collection<Offer> offers,Set<String> cooling){
   return offers.stream().filter(o->o.observed&&o.authorized&&!cooling.contains(o.identity())&&o.benefit>0)
     .map(o->new Decision(o,o.benefit/(1+o.effort)))
     .max(Comparator.comparingDouble(Decision::score).thenComparing(d->d.offer.identity()));
 }
 /** L2 owns one active responsibility per actor and an exclusive target claim when needed. */
 public static final class Ledger {
   public record Task(UUID id,UUID actor,Offer offer,String exclusive,long issued){}
   private final Map<UUID,Task> tasks=new HashMap<>();private final Map<String,UUID> claims=new HashMap<>();
   public Optional<Task> start(UUID actor,Offer offer,String exclusive,long now){
     if(tasks.containsKey(actor)||!offer.observed()||!offer.authorized()||(exclusive!=null&&claims.containsKey(exclusive)))return Optional.empty();
     var t=new Task(UUID.randomUUID(),actor,offer,exclusive,now);tasks.put(actor,t);if(exclusive!=null)claims.put(exclusive,actor);return Optional.of(t);
   }
   public Optional<Task> current(UUID a){return Optional.ofNullable(tasks.get(a));}
   public boolean free(String key){return key==null||!claims.containsKey(key);}
   public boolean finish(Task t){if(!t.equals(tasks.get(t.actor)))return false;tasks.remove(t.actor);if(t.exclusive!=null)claims.remove(t.exclusive,t.actor);return true;}
 }
}
