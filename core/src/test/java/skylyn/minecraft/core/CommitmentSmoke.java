package skylyn.minecraft.core;
import java.util.*;
public class CommitmentSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static StrategicDecision d(Knowledge.Scope s){return new StrategicDecision(UUID.randomUUID(),1,s,"supply","actor",Map.of("food",2),Set.of(),"produce",Set.of(),Map.of(),Map.of(),1,Map.of(),30,StrategicDecision.Acceptance.CURRENT_STATE);}
 public static void main(String[] args){
  var scope=new Knowledge.Scope("r","w",UUID.randomUUID(),1);var reg=new DecisionRegister();var a=d(scope);var b=d(scope);reg.submit(a);reg.submit(b);
  var ledger=new CommitmentLedger(reg);var x=UUID.randomUUID();var y=UUID.randomUUID();var actor=UUID.randomUUID();var effect=UUID.randomUUID();
  check(ledger.commit(x,a,Set.of("chest"),Set.of(actor),scope,1));
  check(!ledger.commit(UUID.randomUUID(),a,Set.of(),Set.of(actor),scope,1));
  check(ledger.commit(y,b,Set.of("chest"),Set.of(actor),scope,1));
  check(ledger.activate(x,scope,1)&&!ledger.activate(y,scope,1));
  check(ledger.recordEffect(x,1,actor,effect,Map.of("food",1L),scope,2));
  check(!ledger.recordEffect(x,1,actor,effect,Map.of("food",1L),scope,2));
  check(ledger.suspend(x,true,"blocked")&&ledger.activate(y,scope,2));
  check(!ledger.recordEffect(x,1,actor,UUID.randomUUID(),Map.of("food",1L),scope,2));
  check(ledger.revoke(y,"takeover")&&ledger.activate(x,scope,3));
  check(ledger.get(x).orElseThrow().progress().get("food")==1);
  var q=new Knowledge.Query(UUID.randomUUID(),scope,"accept",3);
  var ev=new Knowledge.Evidence("fixture",Knowledge.Kind.OBSERVATION,"food 2",3);
  var obs=new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new CommitmentLedger.AcceptanceObservation(x,3,"actor",new ConditionSolver.State(Map.of("food",2L),Set.of()))),List.of(ev),List.of(),true,5);
  check(ledger.accept(x,3,obs,scope,3));
  check(ledger.get(x).orElseThrow().status()==CommitmentLedger.Status.ACCEPTED);
  System.out.println("CommitmentSmoke OK");
 }
}
