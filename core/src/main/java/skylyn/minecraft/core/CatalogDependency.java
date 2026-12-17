package skylyn.minecraft.core;
import java.util.*;
/** Bounded relevant recipe expansion. Completeness is relative to captured subset. */
public final class CatalogDependency {
 public record Result(String revision,List<ConditionSolver.Mechanism> mechanisms,boolean complete){
  public Result{mechanisms=List.copyOf(mechanisms);}
 }
 public static Result expand(RuleCatalog catalog,String goal,int budget){
  if(budget<1)throw new IllegalArgumentException();
  var pending=new TreeSet<String>();pending.add(goal);var seen=new HashSet<String>();
  var out=new ArrayList<ConditionSolver.Mechanism>();boolean complete=true;
  while(!pending.isEmpty()){
   String key=pending.pollFirst();if(!seen.add(key))continue;
   if(out.size()>=budget){complete=false;break;}
   var result=RecipeKnowledge.expand(catalog,key,budget-out.size());complete&=result.complete();
   for(var m:result.mechanisms()){
    out.add(new ConditionSolver.Mechanism(m.id(),m.inputs(),m.outputs(),m.conditions(),Set.of(),Set.of()));
    for(var k:m.inputs().keySet())if(!seen.contains(k))pending.add(k);
   }
  }
  return new Result(catalog.revision(),out,complete);
 }
}
