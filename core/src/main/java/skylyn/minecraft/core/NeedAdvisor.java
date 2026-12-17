package skylyn.minecraft.core;
import java.util.*;
/** L1 need discovery from externally supplied desired-state constraints and scoped observations. */
public final class NeedAdvisor {
 public enum Relation { AT_LEAST, AT_MOST }
 public enum Status { SATISFIED, DEFICIT, UNKNOWN, STALE }
 public record Target(UUID id,String object,String metric,Relation relation,double threshold,double scale,int priority){
  public Target{Objects.requireNonNull(id);Objects.requireNonNull(object);Objects.requireNonNull(metric);Objects.requireNonNull(relation);
   if(!Double.isFinite(threshold)||!Double.isFinite(scale)||scale<=0)throw new IllegalArgumentException();}
 }
 public record Observation(String object,String metric,double value){
  public Observation{Objects.requireNonNull(object);Objects.requireNonNull(metric);if(!Double.isFinite(value))throw new IllegalArgumentException();}
 }
 public record Need(Target target,Status status,OptionalDouble gap,OptionalDouble severity,List<Knowledge.Evidence> evidence,Knowledge.Scope scope,long observedAt,long validUntil){
  public Need{evidence=List.copyOf(evidence);}
 }
 public static Need assess(Target t,Knowledge.Result<Observation> r,Knowledge.Scope scope,long now){
  if(!r.applicable(scope,now))return unknown(t,Status.STALE);
  if(r.kind()!=Knowledge.Kind.OBSERVATION||r.status()!=Knowledge.Status.CONFIRMED||r.value().isEmpty())return unknown(t,Status.UNKNOWN);
  var o=r.value().get();if(!t.object().equals(o.object())||!t.metric().equals(o.metric()))return unknown(t,Status.UNKNOWN);
  double gap=Math.max(0,t.relation()==Relation.AT_LEAST?t.threshold()-o.value():o.value()-t.threshold());
  double severity=gap/t.scale();
  if(!Double.isFinite(gap)||!Double.isFinite(severity))return unknown(t,Status.UNKNOWN);
  return new Need(t,gap==0?Status.SATISFIED:Status.DEFICIT,OptionalDouble.of(gap),OptionalDouble.of(severity),r.evidence(),scope,r.query().tick(),r.validUntil());
 }
 private static Need unknown(Target t,Status s){return new Need(t,s,OptionalDouble.empty(),OptionalDouble.empty(),List.of(),null,0,0);}
}
