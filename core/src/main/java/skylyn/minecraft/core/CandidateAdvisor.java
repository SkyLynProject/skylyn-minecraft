package skylyn.minecraft.core;
import java.util.*;
/** L0 estimates only. Additive dimensions must share units and scope; no strategic weights. */
public final class CandidateAdvisor {
 public enum Metric { SERIAL_TICKS, EFFORT, RISK_EXPOSURE, ENVIRONMENT_IMPACT, COOPERATION_EFFORT }
 public record Range(double low,double high){
  public Range{if(!Double.isFinite(low)||!Double.isFinite(high)||low<0||high<low)throw new IllegalArgumentException("range");}
  Range plus(Range r){return new Range(low+r.low,high+r.high);}
 }
 public record Estimate(Range range,List<Knowledge.Evidence> evidence){
  public Estimate{Objects.requireNonNull(range);evidence=List.copyOf(evidence);if(evidence.isEmpty())throw new IllegalArgumentException("evidence");}
 }
 public record Assessment(ConditionSolver.Candidate candidate,Map<Metric,Estimate> totals,Set<Metric> unknown,Map<String,Long> netStock){
  public Assessment{totals=Map.copyOf(totals);unknown=Set.copyOf(unknown);netStock=Map.copyOf(netStock);}
 }
 public static Assessment assess(ConditionSolver.Candidate candidate,Map<String,Integer> initial,Map<String,Map<Metric,Estimate>> estimates){
  var totals=new EnumMap<Metric,Estimate>(Metric.class);var unknown=EnumSet.noneOf(Metric.class);
  for(var metric:Metric.values()){
   var range=new Range(0,0);var evidence=new ArrayList<Knowledge.Evidence>();boolean complete=true;
   for(var step:candidate.steps()){
    var e=estimates.getOrDefault(step,Map.of()).get(metric);
    if(e==null){complete=false;break;}range=range.plus(e.range());evidence.addAll(e.evidence());
   }
   if(!complete)unknown.add(metric);
   else{if(evidence.isEmpty())evidence.add(new Knowledge.Evidence("empty-path",Knowledge.Kind.INFERENCE,"zero mechanism applications",0));totals.put(metric,new Estimate(range,evidence));}
  }
  var delta=new TreeMap<String,Long>();initial.forEach((k,v)->delta.put(k,-v.longValue()));
  candidate.state().stock().forEach((k,v)->delta.merge(k,v,Math::addExact));delta.values().removeIf(v->v==0);
  return new Assessment(candidate,totals,unknown,delta);
 }
 /** Conservative interval dominance on requested comparable metrics only. */
 public static boolean dominates(Assessment a,Assessment b,Set<Metric> metrics){
  if(metrics.isEmpty())return false;boolean strict=false;
  for(var m:metrics){
   var x=a.totals().get(m);var y=b.totals().get(m);
   if(x==null||y==null||x.range().high()>y.range().low())return false;
   strict|=x.range().high()<y.range().low();
  }
  return strict;
 }
 public static List<Assessment> frontier(List<Assessment> all,Set<Metric> metrics){
  return all.stream().filter(a->all.stream().noneMatch(b->b!=a&&dominates(b,a,metrics))).toList();
 }
}
