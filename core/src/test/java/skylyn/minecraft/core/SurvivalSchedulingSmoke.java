package skylyn.minecraft.core;
import java.util.*;
public class SurvivalSchedulingSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Knowledge.Result<NeedAdvisor.Observation> obs(Knowledge.Scope s,long tick,String metric,double value){
  return new Knowledge.Result<>(new Knowledge.Query(UUID.randomUUID(),s,metric,tick),Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new NeedAdvisor.Observation("actor",metric,value)),List.of(new Knowledge.Evidence("test",Knowledge.Kind.OBSERVATION,metric,tick)),List.of(),true,tick);
 }
 public static void main(String[] args){
  var actor=UUID.randomUUID();var scope=new Knowledge.Scope("test","world",actor,1);
  var hunger=new NeedAdvisor.Target(UUID.randomUUID(),"actor","hunger",NeedAdvisor.Relation.AT_LEAST,16,20,5);
  var safety=new NeedAdvisor.Target(UUID.randomUUID(),"actor","exposure",NeedAdvisor.Relation.AT_MOST,0,1,10);
  var objectives=List.of(new NeedScheduler.Objective(hunger,"nutrition",Map.of(),Set.of("fed"),Set.of("self")),new NeedScheduler.Objective(safety,"safety",Map.of(),Set.of("clear"),Set.of("self")));
  var reg=new DecisionRegister();var ledger=new CommitmentLedger(reg);var scheduler=new NeedScheduler(reg,ledger);
  var delegated=Set.of(hunger.id(),safety.id());
  var first=scheduler.tick(scope,1,100,delegated,objectives,Map.of(hunger.id(),obs(scope,1,"hunger",5),safety.id(),obs(scope,1,"exposure",0)),true).task().orElseThrow();
  var generation=ledger.get(first).orElseThrow().generation();
  check(ledger.recordEffect(first,generation,actor,UUID.randomUUID(),Map.of("intermediate",1L),scope,1));
  var second=scheduler.tick(scope,2,100,delegated,objectives,Map.of(hunger.id(),obs(scope,2,"hunger",5),safety.id(),obs(scope,2,"exposure",1)),true).task().orElseThrow();
  check(!first.equals(second)&&ledger.get(first).orElseThrow().status()==CommitmentLedger.Status.PAUSED);
  check(!ledger.recordEffect(first,generation,actor,UUID.randomUUID(),Map.of("intermediate",1L),scope,2));
  check(ledger.snapshot().stream().filter(t->t.status()==CommitmentLedger.Status.ACTIVE).count()==1);
  var g=ledger.get(second).orElseThrow().generation();
  var acceptance=new Knowledge.Result<>(new Knowledge.Query(UUID.randomUUID(),scope,"clear",3),Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new CommitmentLedger.AcceptanceObservation(second,g,"actor",new ConditionSolver.State(Map.of(),Set.of("clear")))),List.of(new Knowledge.Evidence("test",Knowledge.Kind.OBSERVATION,"clear",3)),List.of(),true,3);
  check(ledger.accept(second,g,acceptance,scope,3));
  var resumed=scheduler.tick(scope,3,100,delegated,objectives,Map.of(hunger.id(),obs(scope,3,"hunger",5),safety.id(),obs(scope,3,"exposure",0)),true);
  check(resumed.status()==NeedScheduler.Status.ACTIVE&&resumed.task().orElseThrow().equals(first));
  check(ledger.get(first).orElseThrow().generation()>generation&&ledger.get(first).orElseThrow().progress().get("intermediate")==1L);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(1,0,false,true,true,20,20,0,0))==SafetyAdvisor.Action.DEFEND);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(1,0,false,false,true,20,20,0,0))==SafetyAdvisor.Action.RETREAT);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(1,0,false,true,true,5,20,0,0))==SafetyAdvisor.Action.RETREAT);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(1,0,false,true,true,20,20,0,3))==SafetyAdvisor.Action.RETREAT);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(1,1,false,true,true,20,20,0,0))==SafetyAdvisor.Action.EVADE_PROJECTILE);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(0,0,true,false,true,20,20,0,0))==SafetyAdvisor.Action.HOLD_UNCERTAIN);
  check(SafetyAdvisor.choose(new SafetyAdvisor.Observation(0,0,false,false,true,20,20,0,0))==SafetyAdvisor.Action.CLEAR);
 }
}
