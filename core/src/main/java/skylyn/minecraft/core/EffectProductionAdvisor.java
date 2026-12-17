package skylyn.minecraft.core;
import java.util.*;
/** Bounded comparison of production paths to resources with a known restorative effect. */
public final class EffectProductionAdvisor {
 public record Resource(String item,int effect,int duration){
  public Resource{Objects.requireNonNull(item);if(effect<=0||duration<=0)throw new IllegalArgumentException();}
 }
 public record Plan(Resource resource,List<ProductionAdvisor.Step> steps){
  public Plan{steps=List.copyOf(steps);}
 }
 public record Result(Optional<Plan> plan,boolean limited,int searched){}
 public static Result find(RuleCatalog catalog,Map<String,Integer> stock,Set<String> stations,
   Collection<Resource> resources,int current,int target,int maximum,int maxGoals,int perGoalBudget){
  if(current<0||current>maximum||target<0||target>maximum||maxGoals<1||maxGoals>32||perGoalBudget<1||perGoalBudget>256)throw new IllegalArgumentException();
  if(current>=target)return new Result(Optional.empty(),false,0);
  Comparator<Resource> benefit=Comparator.<Resource>comparingLong(r->Math.max(0L,(long)target-current-r.effect()))
   .thenComparingLong(r->Math.max(0L,(long)current+r.effect()-maximum));
  var ordered=resources.stream().distinct().sorted(benefit.thenComparingInt(Resource::duration).thenComparing(Resource::item)).toList();
  Comparator<Plan> rank=Comparator.<Plan>comparingLong(r->Math.max(0L,(long)target-current-r.resource().effect()))
   .thenComparingInt(r->r.steps().size()).thenComparingLong(r->Math.max(0L,(long)current+r.resource().effect()-maximum))
   .thenComparingInt(r->r.resource().duration()).thenComparing(r->r.resource().item());
  Plan best=null;boolean limited=ordered.size()>maxGoals;int searched=0;
  for(var r:ordered){
   if(searched>=maxGoals||Thread.currentThread().isInterrupted()){limited=true;break;}
   searched++;
   var answer=ProductionAdvisor.find(ProductionScope.relevant(catalog,r.item()),stock,stations,r.item(),1,perGoalBudget);
   if(answer.status()==ProductionAdvisor.Status.BUDGET_EXHAUSTED)limited=true;
   if(answer.status()!=ProductionAdvisor.Status.FOUND)continue;
   var plan=new Plan(r,answer.steps());if(best==null||rank.compare(plan,best)<0)best=plan;
  }
  return new Result(Optional.ofNullable(best),limited,searched);
 }
}
