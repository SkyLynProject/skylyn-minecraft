package skylyn.minecraft.core;
import java.util.*;
/** Bounded, single-step replanning experiment. Caller supplies fresh scoped observations and legal mechanisms. */
public final class GoalExecution {
 public enum Status { ACCEPTED, STALE, NO_PLAN, AMBIGUOUS, CONSTRAINT_UNSUPPORTED, REJECTED, AWAITING_OBSERVATION }
 public record Observation(ConditionSolver.State state,UUID actor,String object){}
 public record Result(Status status,Optional<IntentRuntime.Receipt> receipt){}
 private final CommitmentLedger ledger;private final IntentRuntime runtime;
 private final Map<UUID,Long> awaiting=new HashMap<>();
 private long revision;
 public GoalExecution(CommitmentLedger ledger,IntentRuntime runtime){this.ledger=ledger;this.runtime=runtime;}
 private Result result(Status s){return new Result(s,Optional.empty());}
 public Result advance(UUID task,UUID actor,Knowledge.Result<Observation> observation,Collection<ConditionSolver.Mechanism> mechanisms,Knowledge.Scope scope,long now,IntentRuntime.Host host){
  var t=ledger.get(task).orElse(null);
  if(t==null||t.status()!=CommitmentLedger.Status.ACTIVE||!t.actors().contains(actor)||!t.decision().current(scope,now)||!observation.applicable(scope,now)||observation.kind()!=Knowledge.Kind.OBSERVATION||observation.status()!=Knowledge.Status.CONFIRMED||observation.value().isEmpty()||observation.evidence().isEmpty()||!observation.value().get().actor().equals(actor))return result(Status.STALE);
  var d=t.decision();if(!d.object().equals(observation.value().get().object()))return result(Status.STALE);var state=observation.value().get().state();
  if(d.acceptance()!=StrategicDecision.Acceptance.CURRENT_STATE||!d.limits().isEmpty()||!d.fixed().isEmpty()||!d.delegated().isEmpty()||!d.direction().equals("mechanism-search"))return result(Status.CONSTRAINT_UNSUPPORTED);
  long observed=observation.query().tick();
  if(awaiting.containsKey(task)&&observed<=awaiting.get(task))return result(Status.AWAITING_OBSERVATION);
  if(awaiting.containsKey(task))return result(Status.AWAITING_OBSERVATION); // explicit reconciliation required, never blind retry
  var accepted=new Knowledge.Result<>(observation.query(),Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new CommitmentLedger.AcceptanceObservation(task,t.generation(),d.object(),state)),observation.evidence(),observation.assumptions(),observation.complete(),observation.validUntil());
  if(ledger.accept(task,t.generation(),accepted,scope,now))return result(Status.ACCEPTED);
  var stock=new HashMap<String,Integer>();state.stock().forEach((k,v)->stock.put(k,Math.toIntExact(v)));
  var plans=ConditionSolver.solve(mechanisms,d.desiredStock(),d.desiredConditions(),stock,state.conditions(),512,12,8);
  if(plans.candidates().isEmpty())return result(Status.NO_PLAN);
  var first=new HashSet<String>();for(var plan:plans.candidates())if(!plan.steps().isEmpty())first.add(plan.steps().get(0));
  if(first.size()!=1)return result(Status.AMBIGUOUS);
  String op=first.iterator().next();
  var i=new IntentRuntime.Intent(UUID.randomUUID(),task,t.generation(),actor,++revision,d.purpose(),Set.of(op),Set.of(d.object()),now);
  if(!runtime.install(i,scope,now))return result(Status.STALE);
  var receipt=runtime.execute(new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,op,d.object()),scope,now,host);
  if(receipt.outcome()==IntentRuntime.Outcome.SUBMITTED||receipt.outcome()==IntentRuntime.Outcome.UNCONFIRMED){awaiting.put(task,now);return new Result(Status.AWAITING_OBSERVATION,Optional.of(receipt));}
  return new Result(Status.REJECTED,Optional.of(receipt));
 }
 /** Trusted caller confirms prior operation is settled, using fresh observation; not an effect credit. */
 public boolean reconcile(UUID task,long observedAt){var at=awaiting.get(task);if(at==null||observedAt<=at)return false;awaiting.remove(task);return true;}
}
