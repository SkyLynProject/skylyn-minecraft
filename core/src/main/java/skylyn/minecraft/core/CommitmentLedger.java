package skylyn.minecraft.core;
import java.util.*;
/** L2 single-owner-thread ledger. Claims are logical reservations, not native authority. */
public final class CommitmentLedger {
 public enum Status { WAITING, ACTIVE, BLOCKED, PAUSED, ACCEPTED, REVOKED }
 public record Task(UUID id,StrategicDecision decision,Set<String> claims,Set<UUID> actors,Status status,long generation,Map<String,Long> progress,String reason){
  public Task{Objects.requireNonNull(id);Objects.requireNonNull(decision);claims=Set.copyOf(claims);actors=Set.copyOf(actors);Objects.requireNonNull(status);progress=Map.copyOf(progress);Objects.requireNonNull(reason);}
 }
 private final Map<UUID,Task> tasks=new LinkedHashMap<>();
 private final Map<String,UUID> resources=new HashMap<>();
 private final Map<UUID,UUID> members=new HashMap<>();
 private final Set<UUID> recoveryPending=new HashSet<>();
 private final Set<UUID> effects=new HashSet<>();
 private final DecisionRegister decisions;
 public record Checkpoint(List<Task> tasks,Set<UUID> effects){
  public Checkpoint{tasks=List.copyOf(tasks);effects=Set.copyOf(effects);}
 }
 public Checkpoint checkpoint(){return new Checkpoint(snapshot(),effects);}
 public static CommitmentLedger recover(DecisionRegister decisions,Checkpoint checkpoint){
  var ledger=new CommitmentLedger(decisions);
  for(var t:checkpoint.tasks()){
   if(t.generation()<0||t.generation()>=Long.MAX_VALUE-1||t.actors().isEmpty()||t.progress().values().stream().anyMatch(v->v<=0)||ledger.tasks.containsKey(t.id()))throw new IllegalArgumentException("invalid checkpoint");
   boolean terminal=t.status()==Status.ACCEPTED||t.status()==Status.REVOKED;
   if(!terminal)ledger.recoveryPending.add(t.id());
   ledger.tasks.put(t.id(),new Task(t.id(),t.decision(),t.claims(),t.actors(),terminal?t.status():Status.PAUSED,t.generation()+1,t.progress(),terminal?t.reason():"recovery requires fresh validation"));
  }
  ledger.effects.addAll(checkpoint.effects());return ledger;
 }

 public CommitmentLedger(DecisionRegister decisions){this.decisions=Objects.requireNonNull(decisions);}
 public Optional<Task> get(UUID id){return Optional.ofNullable(tasks.get(id));}
 public List<Task> snapshot(){return List.copyOf(tasks.values());}
 public boolean commit(UUID id,StrategicDecision d,Set<String> claims,Set<UUID> actors,Knowledge.Scope scope,long now){
  if(tasks.containsKey(id)||!decisions.current(d,scope,now)||actors.isEmpty()||tasks.values().stream().anyMatch(t->t.decision().id().equals(d.id())&&t.status()!=Status.REVOKED&&t.status()!=Status.ACCEPTED))return false;
  tasks.put(id,new Task(id,d,claims,actors,Status.WAITING,0,Map.of(),""));return true;
 }
 public boolean rebindRecovered(UUID id,StrategicDecision revised,Knowledge.Scope scope,long now){
  var t=tasks.get(id);
  if(t==null||!recoveryPending.contains(id)||t.status()!=Status.PAUSED||!decisions.current(revised,scope,now))return false;
  var old=t.decision();
  if(!old.id().equals(revised.id())||revised.version()<=old.version()||!old.scope().world().equals(scope.world())||!old.object().equals(revised.object())||!old.purpose().equals(revised.purpose())||!old.desiredStock().equals(revised.desiredStock())||!old.desiredConditions().equals(revised.desiredConditions())||old.acceptance()!=revised.acceptance())return false;
  tasks.put(id,new Task(id,revised,t.claims(),t.actors(),Status.PAUSED,t.generation()+1,t.progress(),"revalidated decision; claims require reacquisition"));
  recoveryPending.remove(id);return true;
 }
 public boolean activate(UUID id,Knowledge.Scope scope,long now){
  var t=tasks.get(id);if(t==null||recoveryPending.contains(id)||!(t.status()==Status.WAITING||t.status()==Status.PAUSED||t.status()==Status.BLOCKED)||!decisions.current(t.decision(),scope,now))return false;
  if(t.claims().stream().anyMatch(resources::containsKey)||t.actors().stream().anyMatch(members::containsKey))return false;
  t.claims().forEach(k->resources.put(k,id));t.actors().forEach(k->members.put(k,id));replace(t,Status.ACTIVE,t.progress(),"");return true;
 }
 private void replace(Task t,Status s,Map<String,Long> progress,String reason){
  tasks.put(t.id(),new Task(t.id(),t.decision(),t.claims(),t.actors(),s,Math.incrementExact(t.generation()),progress,reason));
 }
 private void release(Task t){t.claims().forEach(k->resources.remove(k,t.id()));t.actors().forEach(k->members.remove(k,t.id()));}
 public boolean suspend(UUID id,boolean blocked,String reason){
  var t=tasks.get(id);if(t==null||t.status()!=Status.ACTIVE)return false;
  release(t);replace(t,blocked?Status.BLOCKED:Status.PAUSED,t.progress(),reason);return true;
 }
 public boolean revoke(UUID id,String reason){
  var t=tasks.get(id);if(t==null||t.status()==Status.ACCEPTED||t.status()==Status.REVOKED)return false;
  release(t);replace(t,Status.REVOKED,t.progress(),reason);return true;
 }
 public boolean recordEffect(UUID id,long generation,UUID actor,UUID effect,Map<String,Long> observedDelta,Knowledge.Scope scope,long now){
  var t=tasks.get(id);if(t==null||t.status()!=Status.ACTIVE||t.generation()!=generation||!t.actors().contains(actor)||!decisions.current(t.decision(),scope,now)||effects.contains(effect)||observedDelta.isEmpty()||observedDelta.values().stream().anyMatch(v->v<=0))return false;
  var progress=new HashMap<>(t.progress());observedDelta.forEach((k,v)->progress.merge(k,v,Math::addExact));
  effects.add(effect);
  tasks.put(id,new Task(id,t.decision(),t.claims(),t.actors(),t.status(),t.generation(),progress,t.reason()));return true;
 }
 public record AcceptanceObservation(UUID task,long generation,String object,ConditionSolver.State state){}
 public boolean accept(UUID id,long generation,Knowledge.Result<AcceptanceObservation> observation,Knowledge.Scope scope,long now){
  var t=tasks.get(id);if(t==null||t.status()!=Status.ACTIVE||t.generation()!=generation||!decisions.current(t.decision(),scope,now)||!observation.applicable(scope,now)||observation.kind()!=Knowledge.Kind.OBSERVATION||observation.status()!=Knowledge.Status.CONFIRMED||observation.value().isEmpty()||observation.evidence().isEmpty())return false;
  var d=t.decision();var o=observation.value().get();if(!id.equals(o.task())||generation!=o.generation()||!d.object().equals(o.object()))return false;var s=o.state();
  if(d.acceptance()!=StrategicDecision.Acceptance.CURRENT_STATE||!s.conditions().containsAll(d.desiredConditions())||!d.desiredStock().entrySet().stream().allMatch(e->s.stock().getOrDefault(e.getKey(),0L)>=e.getValue()))return false;
  release(t);replace(t,Status.ACCEPTED,t.progress(),"observed acceptance");return true;
 }
 public void reconcile(Knowledge.Scope scope,long now){
  for(var t:snapshot())if(t.decision().scope().equals(scope)&&!decisions.current(t.decision(),scope,now))revoke(t.id(),"decision no longer current");
 }
}
