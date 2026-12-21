package skylyn.minecraft.core;
import java.util.*;
/** L2 owner-thread organization obligation for a fixed, delegated facility site.
 * A mission is an attachment, never the task identity. Terminal stubs are not evicted.
 * This slice is session-local; no checkpoint is an authorization. */
public final class FacilityCommitment {
 public enum State { WAITING, ACTIVE, PAUSED, ACCEPTED, REVOKED, UNCERTAIN }
 public record Stub(UUID id,String role,String item,PlacementInteraction.Site site,State state,UUID actor,UUID mission,UUID effect,String reason){}
 private final Map<UUID,Stub> stubs=new LinkedHashMap<>();
 private final Map<String,UUID> current=new HashMap<>();
 private final Set<UUID> effects=new HashSet<>();
 public Optional<Stub> current(String role){return Optional.ofNullable(current.get(role)).map(stubs::get);}
 public List<Stub> snapshot(){return List.copyOf(stubs.values());}
 public Map<String,UUID> currentIds(){return Map.copyOf(current);}
 /** Detached historical restoration. Active execution at a checkpoint is conservatively
  * uncertain; no old mission or operation can be submitted by this method. */
 public static FacilityCommitment restore(List<Stub> saved,Map<String,UUID> roles){
   var result=new FacilityCommitment();
   if(saved.size()>4096||roles.size()>16)throw new IllegalArgumentException("task archive bounds");
   for(var t:saved){
     Objects.requireNonNull(t.id());Objects.requireNonNull(t.site());Objects.requireNonNull(t.state());
     if(t.role().isBlank()||t.item().isBlank()||t.reason()==null)throw new IllegalArgumentException("task archive");
     var state=t.state()==State.ACTIVE?State.UNCERTAIN:t.state();
     if(state==State.ACCEPTED&&t.effect()==null)throw new IllegalArgumentException("missing accepted effect");
     if(t.effect()!=null&&!result.effects.add(t.effect()))throw new IllegalArgumentException("duplicate effect");
     var detached=new Stub(t.id(),t.role(),t.item(),t.site(),state,null,null,t.effect(),
       t.state()==State.ACTIVE?"checkpoint active; effect not reconciled":t.reason());
     if(result.stubs.putIfAbsent(t.id(),detached)!=null)throw new IllegalArgumentException("duplicate task");
   }
   for(var e:roles.entrySet()){
     var t=result.stubs.get(e.getValue());
     if(t==null||!t.role().equals(e.getKey()))throw new IllegalArgumentException("invalid current role");
     result.current.put(e.getKey(),e.getValue());
   }
   return result;
 }
 /** An explicit current sponsor decision can end an unresolved obligation without
  * attributing a past effect. A new task must still observe and pass host admission. */
 public boolean resolveAbsent(String role,PlacementInteraction.Site site,boolean explicit,boolean actualAir){
   var t=current(role).orElse(null);
   if(!explicit||!actualAir||t==null||!t.site().equals(site)||t.state()!=State.UNCERTAIN)return false;
   replace(t,State.REVOKED,null,null,t.effect(),"explicit absent-site reconciliation; past effect unknown");
   current.remove(role,t.id());return true;
 }
 public Optional<Stub> ensure(String role,String item,PlacementInteraction.Site site){
   var old=current(role).orElse(null);
   if(old!=null)return old.item().equals(item)&&old.site().equals(site)?Optional.of(old):Optional.empty();
   if(stubs.size()>=4096)return Optional.empty();
   var t=new Stub(UUID.randomUUID(),role,item,site,State.WAITING,null,null,null,"delegated site");
   stubs.put(t.id(),t);current.put(role,t.id());return Optional.of(t);
 }
 private Stub replace(Stub t,State state,UUID actor,UUID mission,UUID effect,String reason){
   var n=new Stub(t.id(),t.role(),t.item(),t.site(),state,actor,mission,effect,reason);stubs.put(t.id(),n);return n;
 }
 public boolean available(String role){return current(role).filter(t->t.state()==State.WAITING||t.state()==State.PAUSED).isPresent();}
 public Optional<Stub> attach(String role,UUID actor,UUID mission){
   var t=current(role).orElse(null);
   if(t==null||!available(role)||stubs.values().stream().anyMatch(x->x.state()==State.ACTIVE&&(actor.equals(x.actor())||mission.equals(x.mission()))))return Optional.empty();
   return Optional.of(replace(t,State.ACTIVE,actor,mission,null,"mission attached"));
 }
 public boolean owns(UUID task,UUID actor,UUID mission,PlacementInteraction.Site site){
   var t=stubs.get(task);return t!=null&&t.state()==State.ACTIVE&&actor.equals(t.actor())&&mission.equals(t.mission())&&site.equals(t.site());
 }
 public boolean detach(UUID task,UUID mission,String reason){
   var t=stubs.get(task);if(t==null||t.state()!=State.ACTIVE||!mission.equals(t.mission()))return false;
   replace(t,State.PAUSED,t.actor(),t.mission(),null,reason);return true;
 }
 /** Actual receipt and current organization registration must both be true. */
 public boolean accept(UUID task,UUID actor,UUID mission,PlacementInteraction.Receipt receipt,boolean registered){
   var t=stubs.get(task);
   if(t==null||!registered||!owns(task,actor,mission,t.site())||!receipt.confirmed()||receipt.admission()!=PlacementInteraction.Admission.ADMITTED||receipt.nativeStatus()!=PlacementInteraction.NativeStatus.APPLIED||effects.contains(receipt.operation()))return false;
   var a=receipt.after().orElse(null);
   if(a==null||!a.site().equals(t.site())||!a.block().equals(t.item())||!a.item().equals(t.item())||!a.scope().actor().equals(actor)||!a.scope().mission().equals(mission)||!a.scope().organizationTask().equals(task)||!a.scope().lease().equals(receipt.operation()))return false;
   effects.add(receipt.operation());replace(t,State.ACCEPTED,null,null,receipt.operation(),"registered confirmed host effect");return true;
 }
 public boolean uncertain(UUID task,UUID mission,UUID operation){
   var t=stubs.get(task);if(t==null||(t.state()!=State.ACTIVE&&t.state()!=State.PAUSED)||!mission.equals(t.mission()))return false;
   replace(t,State.UNCERTAIN,null,null,operation,"host effect unresolved");return true;
 }
 /** Only actual, authorized observation of loss can open a new obligation.
  * Retain original accepted stub, including its receipt. */
 public boolean observedLoss(String role,PlacementInteraction.Site site){
   var t=current(role).orElse(null);
   if(t==null||t.state()!=State.ACCEPTED||!t.site().equals(site))return false;
   current.remove(role,t.id());return true;
 }
 public void revokeAll(String reason){
   for(var t:List.copyOf(stubs.values()))if(t.state()==State.ACTIVE||t.state()==State.PAUSED||t.state()==State.WAITING)replace(t,State.REVOKED,null,null,t.effect(),reason);
 }
}
