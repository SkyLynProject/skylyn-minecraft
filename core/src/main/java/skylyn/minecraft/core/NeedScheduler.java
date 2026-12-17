package skylyn.minecraft.core;
import java.util.*;
/** L1/L2 bridge for explicitly delegated maintenance objectives. No native authority. Single owner thread. */
public final class NeedScheduler {
 public record Objective(NeedAdvisor.Target target,String purpose,Map<String,Integer> stock,Set<String> conditions,Set<String> claims){
  public Objective{Objects.requireNonNull(target);Objects.requireNonNull(purpose);stock=Map.copyOf(stock);conditions=Set.copyOf(conditions);claims=Set.copyOf(claims);if(stock.isEmpty()&&conditions.isEmpty())throw new IllegalArgumentException();}
 }
 public enum Status { ACTIVE, WAITING, BLOCKED, NO_ELIGIBLE, AMBIGUOUS, NOT_DELEGATED, STALE }
 public record Result(Status status,Optional<UUID> task){}
 private record Key(Knowledge.Scope scope,UUID objective){}
 private final Map<Key,UUID> tasks=new HashMap<>();
 private final DecisionRegister decisions;private final CommitmentLedger ledger;
 public NeedScheduler(DecisionRegister decisions,CommitmentLedger ledger){this.decisions=decisions;this.ledger=ledger;}
 public Result tick(Knowledge.Scope scope,long now,long delegationExpires,Set<UUID> delegated,Collection<Objective> objectives,Map<UUID,Knowledge.Result<NeedAdvisor.Observation>> observations){
  return tick(scope,now,delegationExpires,delegated,objectives,observations,false);
 }
 /** Explicit delegation of priority preemption; blocked work is not automatically retried. */
 public Result tick(Knowledge.Scope scope,long now,long delegationExpires,Set<UUID> delegated,Collection<Objective> objectives,Map<UUID,Knowledge.Result<NeedAdvisor.Observation>> observations,boolean preempt){
  ledger.reconcile(scope,now);
  // Epoch/world changes must be explicitly reconciled by caller; do not reuse old scope.
  for(var e:List.copyOf(tasks.entrySet())){
   if(!e.getKey().scope().observer().equals(scope.observer()))continue;
   if(!e.getKey().scope().equals(scope)||now>delegationExpires||!delegated.contains(e.getKey().objective())){
    ledger.revoke(e.getValue(),"delegation invalidated");tasks.remove(e.getKey());
   }
  }
  if(now<0||now>delegationExpires||delegated.isEmpty())return result(Status.NOT_DELEGATED);
  var eligible=new ArrayList<GoalArbiter.Proposal>();var byDecision=new HashMap<UUID,Objective>();
  var existing=new ArrayList<UUID>();var assessed=new HashMap<UUID,NeedAdvisor.Status>();
  for(var o:objectives){
   if(!delegated.contains(o.target().id()))continue;
   var observation=observations.get(o.target().id());
   var need=observation==null?null:NeedAdvisor.assess(o.target(),observation,scope,now);
   var key=new Key(scope,o.target().id());var old=tasks.get(key);
   if(old!=null){
    var t=ledger.get(old).orElseThrow();
    if(t.status()!=CommitmentLedger.Status.ACCEPTED&&t.status()!=CommitmentLedger.Status.REVOKED){existing.add(old);if(need!=null)assessed.put(old,need.status());continue;}
    tasks.remove(key);
   }
   if(need==null||need.status()!=NeedAdvisor.Status.DEFICIT)continue;
   var d=new StrategicDecision(UUID.randomUUID(),1,scope,o.purpose(),o.target().object(),o.stock(),o.conditions(),"mechanism-search",Set.of(),Map.of(),Map.of(),o.target().priority(),Map.of(),delegationExpires,StrategicDecision.Acceptance.CURRENT_STATE);
   eligible.add(new GoalArbiter.Proposal(d,need,o.claims()));byDecision.put(d.id(),o);
  }
  var choice=GoalArbiter.choose(eligible,List.of(),scope,now,false);
  if(!existing.isEmpty()){
   existing.sort(Comparator.<UUID>comparingInt(id->ledger.get(id).orElseThrow().decision().priority()).reversed().thenComparing(UUID::toString));
   var active=existing.stream().filter(id->ledger.get(id).orElseThrow().status()==CommitmentLedger.Status.ACTIVE).findFirst();
   var best=existing.get(0);
   // A new higher-priority deficit can interrupt even a blocked lower-priority task.
   boolean higherNew=preempt&&choice.status()==GoalArbiter.Status.RECOMMEND
     &&choice.proposal().orElseThrow().decision().priority()>ledger.get(best).orElseThrow().decision().priority();
   if(higherNew){
    if(active.isPresent()&&!ledger.suspend(active.get(),false,"delegated higher priority objective"))return result(Status.STALE);
   }else{
    if(active.isPresent())return new Result(Status.ACTIVE,active);
    var t=ledger.get(best).orElseThrow();
    var state=assessed.get(best);
    boolean resume=preempt&&t.status()==CommitmentLedger.Status.PAUSED&&(state==NeedAdvisor.Status.DEFICIT||state==NeedAdvisor.Status.SATISFIED);
    if((t.status()==CommitmentLedger.Status.WAITING||resume)&&ledger.activate(best,scope,now))return new Result(Status.ACTIVE,Optional.of(best));
    return new Result(t.status()==CommitmentLedger.Status.WAITING?Status.WAITING:Status.BLOCKED,Optional.of(best));
   }
  }
  if(choice.status()!=GoalArbiter.Status.RECOMMEND)return result(choice.status()==GoalArbiter.Status.AMBIGUOUS?Status.AMBIGUOUS:Status.NO_ELIGIBLE);
  var selected=choice.proposal().orElseThrow();var d=selected.decision();var o=byDecision.get(d.id());var id=UUID.randomUUID();
  decisions.submit(d);
  if(!ledger.commit(id,d,selected.exclusiveClaims(),Set.of(scope.observer()),scope,now))return result(Status.STALE);
  tasks.put(new Key(scope,o.target().id()),id);
  return new Result(ledger.activate(id,scope,now)?Status.ACTIVE:Status.WAITING,Optional.of(id));
 }
 private static Result result(Status s){return new Result(s,Optional.empty());}
}
