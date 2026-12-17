package skylyn.minecraft.core;
import java.util.*;
public class StrategicDecisionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var scope=new Knowledge.Scope("rules","world",UUID.randomUUID(),1);
  var time=CandidateAdvisor.Metric.SERIAL_TICKS;
  var d=new StrategicDecision(UUID.randomUUID(),1,scope,"maintain supply","actor",Map.of("food",1),Set.of(),"produce",Set.of("exchange"),Map.of("owner","a"),Map.of("station",Set.of("x","y")),5,Map.of(time,10.0),20,StrategicDecision.Acceptance.CURRENT_STATE);
  check(d.permitsParameter("owner","a")&&!d.permitsParameter("owner","b")&&d.permitsParameter("station","y")&&!d.permitsParameter("other","x"));
  var ev=new Knowledge.Evidence("fixture",Knowledge.Kind.INFERENCE,"estimate",1);
  var state=new ConditionSolver.State(Map.of("food",1L),Set.of());
  var a=CandidateAdvisor.assess(new ConditionSolver.Candidate(List.of("a"),state),Map.of(),Map.of("a",Map.of(time,new CandidateAdvisor.Estimate(new CandidateAdvisor.Range(2,3),List.of(ev)))));
  var b=CandidateAdvisor.assess(new ConditionSolver.Candidate(List.of("b"),state),Map.of(),Map.of("b",Map.of(time,new CandidateAdvisor.Estimate(new CandidateAdvisor.Range(4,5),List.of(ev)))));
  var q=new Knowledge.Query(UUID.randomUUID(),scope,"goal",1);
  var options=List.of(new StrategicAdvisor.Option("produce",a),new StrategicAdvisor.Option("exchange",b));
  var advice=new Knowledge.Result<>(q,Knowledge.Kind.ADVICE,Knowledge.Status.ESTIMATED,Optional.of(new StrategicAdvisor.Advice(d.id(),1,options)),List.of(ev),List.of(),false,10);
  check(StrategicAdvisor.choose(d,advice,scope,2,List.of(time)).selected().orElseThrow().direction().equals("produce"));
  check(StrategicAdvisor.choose(d,advice,scope,2,List.of()).status()==StrategicAdvisor.Status.AMBIGUOUS);
  check(StrategicAdvisor.choose(d,advice,scope,11,List.of(time)).status()==StrategicAdvisor.Status.STALE);
  check(StrategicAdvisor.choose(d,advice,new Knowledge.Scope("rules","world",scope.observer(),2),2,List.of(time)).status()==StrategicAdvisor.Status.STALE);
  check(StrategicAdvisor.choose(d,advice,scope,2,List.of(CandidateAdvisor.Metric.EFFORT)).status()==StrategicAdvisor.Status.INSUFFICIENT_EVIDENCE);
  var revised=new StrategicDecision(d.id(),2,scope,d.purpose(),d.object(),d.desiredStock(),d.desiredConditions(),d.direction(),d.alternatives(),d.fixed(),d.delegated(),d.priority(),d.limits(),d.expires(),d.acceptance());
  check(StrategicAdvisor.choose(revised,advice,scope,2,List.of(time)).status()==StrategicAdvisor.Status.STALE);
  var register=new DecisionRegister();
  check(register.submit(d)==DecisionRegister.Update.ADMITTED);
  check(register.submit(d)==DecisionRegister.Update.DUPLICATE);
  check(register.submit(revised)==DecisionRegister.Update.ADMITTED);
  check(!register.current(d,scope,2)&&register.current(revised,scope,2));
  check(register.submit(d)==DecisionRegister.Update.STALE);
  check(register.revoke(d.id())&&register.submit(revised)==DecisionRegister.Update.REVOKED);
  System.out.println("StrategicDecisionSmoke OK");
 }
}
