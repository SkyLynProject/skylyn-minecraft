package skylyn.minecraft.core;
import java.util.*;
public class CandidateAdvisorSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static CandidateAdvisor.Estimate e(double a,double b){return new CandidateAdvisor.Estimate(new CandidateAdvisor.Range(a,b),List.of(new Knowledge.Evidence("fixture",Knowledge.Kind.INFERENCE,"synthetic estimate",1)));}
 public static void main(String[] args){
  var time=CandidateAdvisor.Metric.SERIAL_TICKS;var risk=CandidateAdvisor.Metric.RISK_EXPOSURE;
  var state=new ConditionSolver.State(Map.of("goal",1L),Set.of());
  var fast=new ConditionSolver.Candidate(List.of("fast"),state);
  var slow=new ConditionSolver.Candidate(List.of("slow","slow"),state);
  var unknown=new ConditionSolver.Candidate(List.of("unknown"),state);
  var estimates=Map.of("fast",Map.of(time,e(1,2),risk,e(5,6)),"slow",Map.of(time,e(3,4),risk,e(1,2)));
  var a=CandidateAdvisor.assess(fast,Map.of("raw",1),estimates);
  var b=CandidateAdvisor.assess(slow,Map.of("raw",1),estimates);
  var u=CandidateAdvisor.assess(unknown,Map.of(),estimates);
  check(b.totals().get(time).range().high()==8);
  check(b.netStock().get("raw")==-1&&b.netStock().get("goal")==1);
  check(CandidateAdvisor.dominates(a,b,Set.of(time)));
  check(!CandidateAdvisor.dominates(a,b,Set.of(time,risk)));
  check(CandidateAdvisor.frontier(List.of(a,b,u),Set.of(time,risk)).size()==3);
  check(u.unknown().contains(time)&&!CandidateAdvisor.dominates(a,u,Set.of(time)));
  check(CandidateAdvisor.assess(new ConditionSolver.Candidate(List.of(),state),Map.of("goal",1),Map.of()).totals().get(time).range().high()==0);
  System.out.println("CandidateAdvisorSmoke OK");
 }
}
