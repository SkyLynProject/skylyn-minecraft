package skylyn.minecraft.core;
import java.util.*;
/** Single owner thread. Host checks and native invocation must share that thread. */
public final class IntentRuntime {
 public enum Mode { PRIMARY, EVASION }
 public enum Outcome { STALE, REJECTED, SUBMITTED, NATIVE_REJECTED, UNCONFIRMED }
 public record Intent(UUID id,UUID task,long generation,UUID actor,long revision,String purpose,Set<String> operations,Set<String> targets,long expires){
  public Intent{Objects.requireNonNull(id);Objects.requireNonNull(task);Objects.requireNonNull(actor);Objects.requireNonNull(purpose);operations=Set.copyOf(operations);targets=Set.copyOf(targets);if(revision<1||generation<0||expires<0||purpose.isBlank())throw new IllegalArgumentException();}
 }
 public record Command(UUID id,Intent intent,Mode mode,String operation,String target){
  public Command{Objects.requireNonNull(id);Objects.requireNonNull(intent);Objects.requireNonNull(mode);Objects.requireNonNull(operation);Objects.requireNonNull(target);}
 }
 public record Receipt(Outcome outcome,Optional<AdmissionPolicy.Verdict> verdict){}
 public interface Host {
  Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(Command command);
  boolean submit(Command command);
 }
 private final CommitmentLedger tasks;
 private final DecisionRegister decisions;
 private final Map<UUID,Intent> primary=new HashMap<>(), evasion=new HashMap<>();
 private final Set<UUID> submitted=new HashSet<>();
 public IntentRuntime(CommitmentLedger tasks,DecisionRegister decisions){this.tasks=Objects.requireNonNull(tasks);this.decisions=Objects.requireNonNull(decisions);}
 private boolean live(Intent i,Knowledge.Scope scope,long now){
  var t=tasks.get(i.task()).orElse(null);
  return t!=null&&t.status()==CommitmentLedger.Status.ACTIVE&&t.generation()==i.generation()&&t.actors().contains(i.actor())&&decisions.current(t.decision(),scope,now)&&now>=0&&now<=i.expires();
 }
 public boolean install(Intent i,Knowledge.Scope scope,long now){
  if(!live(i,scope,now))return false;
  var old=primary.get(i.actor());
  if(old!=null&&old.task().equals(i.task())&&old.generation()==i.generation()&&i.revision()<=old.revision())return false;
  primary.put(i.actor(),i);evasion.remove(i.actor());return true;
 }
 public boolean evade(Intent i,Knowledge.Scope scope,long now){
  var base=primary.get(i.actor());
  if(base==null||!live(base,scope,now)||!live(i,scope,now)||!base.task().equals(i.task())||base.generation()!=i.generation()||i.expires()>base.expires()||i.expires()-now>40||!base.operations().containsAll(i.operations())||!base.targets().containsAll(i.targets())||evasion.containsKey(i.actor()))return false;
  evasion.put(i.actor(),i);return true;
 }
 public void finishEvasion(UUID actor){evasion.remove(actor);}
 public Optional<Intent> current(UUID actor,Knowledge.Scope scope,long now){
  var base=primary.get(actor);if(base==null||!live(base,scope,now))return Optional.empty();
  var e=evasion.get(actor);if(e!=null&&live(e,scope,now))return Optional.of(e);
  return Optional.of(base);
 }
 public Receipt execute(Command cmd,Knowledge.Scope scope,long now,Host host){
  var i=cmd.intent();var active=current(i.actor(),scope,now);
  if(active.isEmpty()||!active.get().equals(i)||submitted.contains(cmd.id())||!i.operations().contains(cmd.operation())||!i.targets().contains(cmd.target())||(cmd.mode()==Mode.EVASION)!=i.equals(evasion.get(i.actor())))return new Receipt(Outcome.STALE,Optional.empty());
  var verdict=AdmissionPolicy.evaluate(host.checks(cmd));
  if(!verdict.allowed())return new Receipt(Outcome.REJECTED,Optional.of(verdict));
  if(!current(i.actor(),scope,now).filter(i::equals).isPresent())return new Receipt(Outcome.STALE,Optional.of(verdict));
  if(!submitted.add(cmd.id()))return new Receipt(Outcome.STALE,Optional.of(verdict));
  try{return new Receipt(host.submit(cmd)?Outcome.SUBMITTED:Outcome.NATIVE_REJECTED,Optional.of(verdict));}
  catch(RuntimeException ex){return new Receipt(Outcome.UNCONFIRMED,Optional.of(verdict));}
 }
}
