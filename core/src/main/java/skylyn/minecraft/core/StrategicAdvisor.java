package skylyn.minecraft.core;
import java.util.*;
/** L1 explicit preference ordering; no implicit fallback for unknown estimates. */
public final class StrategicAdvisor {
 public enum Status { SELECTED, STALE, NO_CANDIDATE, INSUFFICIENT_EVIDENCE, CONSTRAINT_BLOCKED, AMBIGUOUS }
 public record Option(String direction,CandidateAdvisor.Assessment assessment){public Option{Objects.requireNonNull(direction);Objects.requireNonNull(assessment);}}
 public record Advice(UUID decision,long version,List<Option> options){public Advice{Objects.requireNonNull(decision);options=List.copyOf(options);}}
 public record Choice(Status status,Optional<Option> selected){ }
 public static Choice choose(StrategicDecision d,Knowledge.Result<Advice> advice,Knowledge.Scope current,long now,List<CandidateAdvisor.Metric> preferences){
  if(!d.current(current,now)||!advice.applicable(current,now))return empty(Status.STALE);
  if(advice.kind()!=Knowledge.Kind.ADVICE||!(advice.status()==Knowledge.Status.CONFIRMED||advice.status()==Knowledge.Status.ESTIMATED)||advice.value().isEmpty()||advice.evidence().isEmpty())return empty(Status.INSUFFICIENT_EVIDENCE);
  if(!advice.value().get().decision().equals(d.id())||advice.value().get().version()!=d.version())return empty(Status.STALE);
  if(d.acceptance()!=StrategicDecision.Acceptance.CURRENT_STATE)return empty(Status.INSUFFICIENT_EVIDENCE);
  var eligible=new ArrayList<Option>();boolean unknown=false,blocked=false;
  for(var o:advice.value().get().options()){
   if(!d.permitsDirection(o.direction()))continue;
   var a=o.assessment();var s=a.candidate().state();
   if(!s.conditions().containsAll(d.desiredConditions())||!d.desiredStock().entrySet().stream().allMatch(e->s.stock().getOrDefault(e.getKey(),0L)>=e.getValue()))continue;
   boolean missing=false,violates=false;
   for(var e:d.limits().entrySet()){
    var estimate=a.totals().get(e.getKey());
    if(estimate==null)missing=true;else if(estimate.range().high()>e.getValue())violates=true;
   }
   if(violates){blocked=true;continue;}
   if(missing||preferences.stream().anyMatch(m->!a.totals().containsKey(m))){unknown=true;continue;}
   eligible.add(o);
  }
  if(eligible.isEmpty())return empty(unknown?Status.INSUFFICIENT_EVIDENCE:blocked?Status.CONSTRAINT_BLOCKED:Status.NO_CANDIDATE);
  // Explicit pessimistic lexicographic preference. Equal scores remain ambiguous.
  Comparator<Option> cmp=(a,b)->{for(var m:preferences){int c=Double.compare(a.assessment().totals().get(m).range().high(),b.assessment().totals().get(m).range().high());if(c!=0)return c;}return 0;};
  eligible.sort(cmp);
  if(eligible.size()>1&&cmp.compare(eligible.get(0),eligible.get(1))==0)return empty(Status.AMBIGUOUS);
  return new Choice(Status.SELECTED,Optional.of(eligible.get(0)));
 }
 private static Choice empty(Status s){return new Choice(s,Optional.empty());}
}
