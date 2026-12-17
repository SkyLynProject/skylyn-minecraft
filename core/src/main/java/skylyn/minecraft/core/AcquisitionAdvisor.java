package skylyn.minecraft.core;
import java.util.*;
/** Counterfactual resource acquisition. Expected yield is a hypothesis, not observed stock. */
public final class AcquisitionAdvisor {
 public record Source(String id,String item,Optional<EffectProductionAdvisor.Resource> restorative){
  public Source{Objects.requireNonNull(id);Objects.requireNonNull(item);Objects.requireNonNull(restorative);if(restorative.isPresent()&&!restorative.get().item().equals(item))throw new IllegalArgumentException();}
 }
 public record Result(Optional<Source> next,boolean limited){}
 public static Result find(RuleCatalog catalog,Map<String,Integer> actual,Set<String> stations,
  Collection<EffectProductionAdvisor.Resource> foods,List<Source> sources,int current,int target,int maximum){
  if(sources.size()>16)throw new IllegalArgumentException("source budget");
  var ordered=sources.stream().sorted(Comparator.comparing(Source::id)).toList();
  if(ordered.stream().map(Source::id).distinct().count()!=ordered.size())throw new IllegalArgumentException("duplicate source");
  var hypothetical=new HashMap<>(actual);var goals=new HashMap<String,EffectProductionAdvisor.Resource>();
  for(var food:foods)goals.put(food.item(),food);
  for(var source:ordered){hypothetical.merge(source.item(),1,Math::addExact);source.restorative().ifPresent(r->goals.put(r.item(),r));}
  var answer=EffectProductionAdvisor.find(catalog,hypothetical,stations,goals.values(),current,target,maximum,32,128);
  if(answer.plan().isEmpty())return new Result(Optional.empty(),answer.limited());
  var plan=answer.plan().get();var stock=new HashMap<>(actual);var rules=new HashMap<String,RuleCatalog.Recipe>();
  for(var r:catalog.recipes())rules.put(r.id(),r);
  for(var step:plan.steps()){
   var rule=rules.get(step.recipe());if(rule==null||rule.inputs().size()!=step.consumed().size())return new Result(Optional.empty(),true);
   for(int i=0;i<step.consumed().size();i++){
    String item=step.consumed().get(i);int count=rule.inputs().get(i).count(),have=stock.getOrDefault(item,0);
    if(have<count)return new Result(ordered.stream().filter(s->s.item().equals(item)).findFirst(),answer.limited());
    stock.put(item,have-count);
   }
   stock.merge(step.output(),step.count(),Math::addExact);
  }
  if(stock.getOrDefault(plan.resource().item(),0)<1)return new Result(ordered.stream().filter(s->s.item().equals(plan.resource().item())).findFirst(),answer.limited());
  return new Result(Optional.empty(),answer.limited());
 }
}
