package skylyn.minecraft.core;
import java.util.*;
/** L3 condition/constraint and execution-binding state, not a task allocator.
 * Host-specific admissibility and verified effects are inputs, never inferred here. */
public final class MissionIntent {
 public enum Form { OPEN, EXACT }
 public enum Effect { TEMPORARY_TERRAIN, TERRAIN_MODIFICATION }
 public enum Relation { DEPENDENCY, TARGET, OTHER }
 public enum State { READY, RUNNING, BLOCKED, INTERRUPTED, UNCERTAIN, SATISFIED, CLOSED }
 public enum Feedback { OBSERVED, BLOCKED, INTERRUPTED, UNKNOWN }
 public record Constraint(Form form,String target,Set<WorkDirector.Kind> forbidden,Set<Effect> forbiddenEffects){
   public Constraint{
     Objects.requireNonNull(form);forbidden=Set.copyOf(forbidden);forbiddenEffects=Set.copyOf(forbiddenEffects);
     if(form==Form.EXACT&&(target==null||target.isBlank())||form==Form.OPEN&&target!=null)throw new IllegalArgumentException("target");
   }
   public boolean permits(WorkDirector.Kind kind,String actualTarget,Relation relation,Set<Effect> effects){
     if(forbidden.contains(kind)||effects.stream().anyMatch(forbiddenEffects::contains)||relation==Relation.OTHER)return false;
     return form==Form.OPEN||relation==Relation.DEPENDENCY||Objects.equals(target,actualTarget);
   }
 }
 public record Binding(UUID lease,WorkDirector.Kind kind,String target){}
 public record Condition(String key,int required,int observed,long at){
   public Condition{if(key.isBlank()||required<1||observed<0||at<0)throw new IllegalArgumentException();}
   public int missing(){return Math.max(0,required-observed);}
 }
 private final UUID id=UUID.randomUUID(),mission;
 private final Constraint constraint;
 private final Map<String,Condition> conditions=new LinkedHashMap<>();
 private State state=State.READY;
 private Binding active;
 private final Set<UUID> usedLeases=new HashSet<>();
 private String reason="";
 private long blockedAt=-1;
 private int revision;
 public MissionIntent(UUID mission,Constraint constraint){this.mission=Objects.requireNonNull(mission);this.constraint=Objects.requireNonNull(constraint);}
 public UUID id(){return id;} public UUID mission(){return mission;} public Constraint constraint(){return constraint;}
 public State state(){return state;} public String reason(){return reason;} public long blockedAt(){return blockedAt;} public int revision(){return revision;}
 public List<Condition> conditions(){return List.copyOf(conditions.values());}
 public Optional<Binding> active(){return Optional.ofNullable(active);}
 public boolean permits(WorkDirector.Kind kind,String target,Relation relation,Set<Effect> effects){
   return state!=State.CLOSED&&state!=State.SATISFIED&&state!=State.UNCERTAIN&&constraint.permits(kind,target,relation,effects);
 }
 public boolean observe(String key,int required,int actual,long now){
   if(state==State.CLOSED||state==State.SATISFIED||state==State.UNCERTAIN)return false;
   var next=new Condition(key,required,actual,now);var old=conditions.get(key);
   if(old!=null&&(now<old.at()||required!=old.required())||old==null&&conditions.size()>=32)return false;
   conditions.put(key,next);
   if(old==null||old.observed()!=actual){revision++;return true;}return false;
 }
 /** The active prerequisites are not a historical list of every ingredient ever consumed.
  * Replace only the caller-owned condition namespace using a current revalidated plan. */
 public void replaceConditions(String prefix,Map<String,Integer> required,Map<String,Integer> actual,long now){
   if(prefix.isBlank()||state==State.CLOSED||state==State.SATISFIED||state==State.UNCERTAIN)return;
   if(conditions.values().stream().anyMatch(c->c.key().startsWith(prefix)&&c.at()>now))return;
   var next=new LinkedHashMap<String,Condition>();
   for(var c:conditions.values())if(!c.key().startsWith(prefix))next.put(c.key(),c);
   for(var e:new TreeMap<>(required).entrySet()){
     if(next.size()>=32)break;
     if(e.getValue()>0)next.put(prefix+e.getKey(),new Condition(prefix+e.getKey(),e.getValue(),actual.getOrDefault(e.getKey(),0),now));
   }
   boolean changed=next.size()!=conditions.size()||next.values().stream().anyMatch(c->{var old=conditions.get(c.key());return old==null||old.required()!=c.required()||old.observed()!=c.observed();});
   conditions.clear();conditions.putAll(next);if(changed)revision++;
 }
 public boolean begin(UUID lease,WorkDirector.Kind kind,String target,Relation relation){
   if(active!=null||lease==null||usedLeases.size()>=128||usedLeases.contains(lease)||!permits(kind,target,relation,Set.of()))return false;
   usedLeases.add(lease);
   active=new Binding(lease,kind,target);state=State.RUNNING;reason="";blockedAt=-1;return true;
 }
 public boolean owns(UUID lease){return state==State.RUNNING&&active!=null&&active.lease().equals(lease);}
 /** One terminal observation for the exact current execution; a late result cannot change a new binding. */
 public boolean feedback(UUID lease,Feedback feedback,String reason,long now){
   if(!owns(lease))return false;
   active=null;this.reason=Objects.requireNonNull(reason);
   state=switch(feedback){case OBSERVED->State.READY;case BLOCKED->State.BLOCKED;case UNKNOWN->State.UNCERTAIN;case INTERRUPTED->State.INTERRUPTED;};
   blockedAt=state==State.BLOCKED?now:-1;revision++;return true;
 }
 public void blocked(String reason,long now){
   if(active!=null||state==State.CLOSED||state==State.SATISFIED||state==State.UNCERTAIN)return;
   if(state!=State.BLOCKED)blockedAt=now;state=State.BLOCKED;this.reason=reason;
 }
 /** Only existing L2 acceptance supplies terminal completion. Conditions alone never do. */
 public void close(boolean accepted,String reason){
   if(state==State.CLOSED||state==State.SATISFIED||accepted&&(active!=null||state==State.UNCERTAIN))return;
   active=null;state=accepted?State.SATISFIED:State.CLOSED;this.reason=reason;revision++;
 }
}
