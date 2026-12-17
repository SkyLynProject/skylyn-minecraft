package skylyn.minecraft.core;
import java.util.*;
/** Bounded forward search over a deliberately restricted crafting model.
 * No world mutations, resource reservations, or implicit station acquisition.
 */
public final class ProductionAdvisor {
 public enum Status { FOUND, NOT_FOUND, BUDGET_EXHAUSTED }
 public record Step(String recipe,List<String> consumed,String output,int count){public Step{consumed=List.copyOf(consumed);}}
 public record Answer(Status status,List<Step> steps,int expanded,String revision){public Answer{steps=List.copyOf(steps);}}
 private record Node(Map<String,Integer> stock,List<Step> steps){}
 public static Answer find(RuleCatalog rules,Map<String,Integer> stock,Set<String> stations,String goal,int quantity,int budget){
   if(quantity<1||budget<1||budget>10000||stock.values().stream().anyMatch(v->v<0))throw new IllegalArgumentException();
   stations=Set.copyOf(stations);
   var queue=new ArrayDeque<Node>();var seen=new HashSet<Map<String,Integer>>();
   var initial=Map.copyOf(stock);queue.add(new Node(initial,List.of()));seen.add(initial);
   int expanded=0;int[] work={budget*32};
   while(!queue.isEmpty()){
     if(Thread.currentThread().isInterrupted()||expanded>=budget||work[0]<=0)return new Answer(Status.BUDGET_EXHAUSTED,List.of(),expanded,rules.revision());
     var n=queue.remove();expanded++;
     if(n.stock.getOrDefault(goal,0)>=quantity)return new Answer(Status.FOUND,n.steps,expanded,rules.revision());
     for(var recipe:rules.recipes()){
       if(--work[0]<=0)return new Answer(Status.BUDGET_EXHAUSTED,List.of(),expanded,rules.revision());
       if(!stations.contains(recipe.station())||recipe.inputs().size()>9)continue;
       var choices=new ArrayList<String>();
       var next=new HashMap<>(n.stock);
       if(!consume(recipe.inputs(),0,next,choices,work))continue;
       if(next.getOrDefault(recipe.output(),0)>Integer.MAX_VALUE-recipe.count())continue;
       next.merge(recipe.output(),recipe.count(),Integer::sum);
       var frozen=Map.copyOf(next);
       if(seen.add(frozen)){
         var steps=new ArrayList<>(n.steps);steps.add(new Step(recipe.id(),choices,recipe.output(),recipe.count()));
         queue.add(new Node(frozen,List.copyOf(steps)));
       }
     }
   }
   return new Answer(work[0]<=0?Status.BUDGET_EXHAUSTED:Status.NOT_FOUND,List.of(),expanded,rules.revision());
 }
 private static boolean consume(List<RuleCatalog.Ingredient> inputs,int i,Map<String,Integer> stock,List<String> choices,int[] work){
   if(i==inputs.size())return true;
   var in=inputs.get(i);
   for(String key:in.alternatives().stream().sorted().toList()){
     if(--work[0]<=0||Thread.currentThread().isInterrupted()){work[0]=0;return false;}
     int old=stock.getOrDefault(key,0);if(old<in.count())continue;
     if(old==in.count())stock.remove(key);else stock.put(key,old-in.count());
     choices.add(key);
     if(consume(inputs,i+1,stock,choices,work))return true;
     choices.remove(choices.size()-1);stock.put(key,old);
   }
   return false;
 }
}
