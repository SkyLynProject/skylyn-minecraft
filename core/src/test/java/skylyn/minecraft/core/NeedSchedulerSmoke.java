package skylyn.minecraft.core;
import java.util.*;
public class NeedSchedulerSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Knowledge.Result<NeedAdvisor.Observation> obs(Knowledge.Scope s,long tick,double value){
  return new Knowledge.Result<>(new Knowledge.Query(UUID.randomUUID(),s,"energy",tick),Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new NeedAdvisor.Observation("actor","energy",value)),List.of(new Knowledge.Evidence("test",Knowledge.Kind.OBSERVATION,"energy",tick)),List.of(),true,tick);
 }
 public static void main(String[] args){
  var scope=new Knowledge.Scope("test","world",UUID.randomUUID(),1);
  var target=new NeedAdvisor.Target(UUID.randomUUID(),"actor","energy",NeedAdvisor.Relation.AT_LEAST,8,10,5);
  var objective=new NeedScheduler.Objective(target,"maintain energy",Map.of(),Set.of("energy-restored"),Set.of("actor"));
  var reg=new DecisionRegister();var ledger=new CommitmentLedger(reg);var scheduler=new NeedScheduler(reg,ledger);
  var delegated=Set.of(target.id());var objectives=List.of(objective);
  check(scheduler.tick(scope,1,100,delegated,objectives,Map.of(target.id(),obs(scope,1,9))).status()==NeedScheduler.Status.NO_ELIGIBLE);
  var a=scheduler.tick(scope,2,100,delegated,objectives,Map.of(target.id(),obs(scope,2,2)));
  check(a.status()==NeedScheduler.Status.ACTIVE);
  var id=a.task().orElseThrow();
  check(scheduler.tick(scope,3,100,delegated,objectives,Map.of(target.id(),obs(scope,3,3))).task().orElseThrow().equals(id));
  check(ledger.snapshot().size()==1);
  ledger.suspend(id,true,"missing mechanism");
  check(scheduler.tick(scope,4,100,delegated,objectives,Map.of(target.id(),obs(scope,4,1))).status()==NeedScheduler.Status.BLOCKED);
  check(scheduler.tick(scope,5,100,Set.of(),objectives,Map.of()).status()==NeedScheduler.Status.NOT_DELEGATED);
  check(ledger.get(id).orElseThrow().status()==CommitmentLedger.Status.REVOKED);
 }
}
