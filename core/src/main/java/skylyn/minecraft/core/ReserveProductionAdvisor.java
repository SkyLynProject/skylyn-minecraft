package skylyn.minecraft.core;
import java.util.*;
public final class ReserveProductionAdvisor {
 public record Result(Optional<EffectProductionAdvisor.Plan> plan,Optional<AcquisitionAdvisor.Source> source,boolean limited){}
 public static Result find(RuleCatalog catalog,Map<String,Integer> actual,Set<String> stations,
 Collection<EffectProductionAdvisor.Resource> foods,List<AcquisitionAdvisor.Source> sources,Map<String,Integer> effects){
  var known=new HashMap<>(effects);var goals=new TreeMap<String,EffectProductionAdvisor.Resource>();
  for(var f:foods){known.put(f.item(),f.effect());goals.put(f.item(),f);}
  for(var s:sources)s.restorative().ifPresent(f->{known.put(f.item(),f.effect());goals.put(f.item(),f);});
  long baseline=ReserveAdvisor.units(actual,known);
  var rules=new HashMap<String,RuleCatalog.Recipe>();for(var r:catalog.recipes())rules.put(r.id(),r);
  boolean limited=goals.size()>32;int count=0;
  EffectProductionAdvisor.Plan best=null;long gain=0;
  for(var f:goals.values()){
   if(count++>=32||Thread.currentThread().isInterrupted()){limited=true;break;}
   var answer=ProductionAdvisor.find(ProductionScope.relevant(catalog,f.item()),actual,stations,f.item(),Math.addExact(actual.getOrDefault(f.item(),0),1),128);
   if(answer.status()==ProductionAdvisor.Status.BUDGET_EXHAUSTED)limited=true;
   if(answer.status()!=ProductionAdvisor.Status.FOUND)continue;
   var stock=new HashMap<>(actual);
   for(var step:answer.steps()){
    var rule=rules.get(step.recipe());
    for(int i=0;i<step.consumed().size();i++)stock.merge(step.consumed().get(i),-rule.inputs().get(i).count(),Math::addExact);
    stock.merge(step.output(),step.count(),Math::addExact);
   }
   long delta=ReserveAdvisor.units(stock,known)-baseline;
   if(delta>0&&(best==null||delta>gain)){best=new EffectProductionAdvisor.Plan(f,answer.steps());gain=delta;}
  }
  if(best!=null)return new Result(Optional.of(best),Optional.empty(),limited);
  // Direct restorative sources only; indirect reserve acquisition deferred.
  var direct=sources.stream().filter(s->s.restorative().isPresent()).sorted(Comparator.<AcquisitionAdvisor.Source>comparingInt(s->s.restorative().orElseThrow().effect()).reversed().thenComparing(AcquisitionAdvisor.Source::id)).findFirst();
  return new Result(Optional.empty(),direct,limited);
 }
}
