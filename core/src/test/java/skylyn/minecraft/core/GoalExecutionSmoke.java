package skylyn.minecraft.core;
import java.util.*;
public class GoalExecutionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  UUID actor=UUID.randomUUID(),task=UUID.randomUUID();
  var scope=new Knowledge.Scope("test","world",actor,1);
  var d=new StrategicDecision(UUID.randomUUID(),1,scope,"resource goal","inventory",Map.of("product",1),Set.of(),"mechanism-search",Set.of(),Map.of(),Map.of(),1,Map.of(),100,StrategicDecision.Acceptance.CURRENT_STATE);
  var reg=new DecisionRegister();reg.submit(d);var ledger=new CommitmentLedger(reg);
  check(ledger.commit(task,d,Set.of("inventory"),Set.of(actor),scope,1)&&ledger.activate(task,scope,1));
  var runtime=new GoalExecution(ledger,new IntentRuntime(ledger,reg));
  var rules=List.of(new ConditionSolver.Mechanism("convert",Map.of("raw",1),Map.of("intermediate",1),Set.of(),Set.of(),Set.of()),new ConditionSolver.Mechanism("finish",Map.of("intermediate",1),Map.of("product",1),Set.of(),Set.of(),Set.of()));
  class Host implements IntentRuntime.Host {
   Map<String,Long> stock=Map.of("raw",1L);int calls;
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command cmd){var m=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);for(var k:AdmissionPolicy.Check.values())m.put(k,AdmissionPolicy.State.VERIFIED);return m;}
   public boolean submit(IntentRuntime.Command cmd){calls++;stock=cmd.operation().equals("convert")?Map.of("intermediate",1L):Map.of("product",1L);return true;}
   Knowledge.Result<GoalExecution.Observation> observe(long tick){return new Knowledge.Result<>(new Knowledge.Query(UUID.randomUUID(),scope,"stock",tick),Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new GoalExecution.Observation(new ConditionSolver.State(stock,Set.of()),actor,"inventory")),List.of(new Knowledge.Evidence("simulated host",Knowledge.Kind.OBSERVATION,"stock",tick)),List.of(),true,tick);}
  }
  var h=new Host();
  check(runtime.advance(task,actor,h.observe(1),rules,scope,1,h).status()==GoalExecution.Status.AWAITING_OBSERVATION);
  check(h.calls==1&&!runtime.reconcile(task,1));
  check(runtime.advance(task,actor,h.observe(2),rules,scope,2,h).status()==GoalExecution.Status.AWAITING_OBSERVATION&&h.calls==1);
  check(runtime.reconcile(task,2));
  check(runtime.advance(task,actor,h.observe(2),rules,scope,2,h).status()==GoalExecution.Status.AWAITING_OBSERVATION&&h.calls==2);
  check(runtime.reconcile(task,3));
  check(runtime.advance(task,actor,h.observe(3),rules,scope,3,h).status()==GoalExecution.Status.ACCEPTED);
  check(ledger.get(task).orElseThrow().status()==CommitmentLedger.Status.ACCEPTED);
  System.out.println("GoalExecutionSmoke OK");
 }
}
