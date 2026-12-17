package skylyn.minecraft.core;
import java.util.*;
public class NeedArbiterSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static StrategicDecision d(Knowledge.Scope s,int priority){return new StrategicDecision(UUID.randomUUID(),1,s,"maintain","actor",Map.of("resource",1),Set.of(),"candidate",Set.of(),Map.of(),Map.of(),priority,Map.of(),30,StrategicDecision.Acceptance.CURRENT_STATE);}
 public static void main(String[] args){
  var s=new Knowledge.Scope("r","w",UUID.randomUUID(),1);
  var target=new NeedAdvisor.Target(UUID.randomUUID(),"actor","reserve",NeedAdvisor.Relation.AT_LEAST,10,10,1);
  var q=new Knowledge.Query(UUID.randomUUID(),s,"reserve",1);
  var ev=new Knowledge.Evidence("fixture",Knowledge.Kind.OBSERVATION,"reserve 2",1);
  var obs=new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new NeedAdvisor.Observation("actor","reserve",2)),List.of(ev),List.of(),true,10);
  var n=NeedAdvisor.assess(target,obs,s,2);
  check(n.status()==NeedAdvisor.Status.DEFICIT&&n.gap().orElseThrow()==8);
  check(NeedAdvisor.assess(target,obs,s,11).status()==NeedAdvisor.Status.STALE);
  var upper=new NeedAdvisor.Target(UUID.randomUUID(),"actor","reserve",NeedAdvisor.Relation.AT_MOST,3,1,1);
  check(NeedAdvisor.assess(upper,obs,s,2).status()==NeedAdvisor.Status.SATISFIED);
  var a=new GoalArbiter.Proposal(d(s,5),n,Set.of("actor"));
  var b=new GoalArbiter.Proposal(d(s,2),n,Set.of("actor"));
  check(GoalArbiter.choose(List.of(a,b),List.of(),s,2,false).proposal().orElseThrow().equals(a));
  check(GoalArbiter.choose(List.of(a),List.of(b),s,2,false).status()==GoalArbiter.Status.KEEP_COMMITMENT);
  check(GoalArbiter.choose(List.of(a),List.of(b),s,2,true).conflicts().contains(b.decision().id()));
  check(GoalArbiter.choose(List.of(a),List.of(a),s,2,true).status()==GoalArbiter.Status.KEEP_COMMITMENT);
  check(GoalArbiter.choose(List.of(a),List.of(),s,11,true).status()==GoalArbiter.Status.NO_ELIGIBLE);
  check(GoalArbiter.choose(List.of(a,new GoalArbiter.Proposal(d(s,5),n,Set.of())),List.of(),s,2,true).status()==GoalArbiter.Status.AMBIGUOUS);
  System.out.println("NeedArbiterSmoke OK");
 }
}
