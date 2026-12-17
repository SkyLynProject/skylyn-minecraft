package skylyn.minecraft.core;
import java.util.*;
/** Bounded backward production search. Acquisition sources are evidence, not permission. */
public final class ResourcePlanner {
 public record Source(String id,String item,int count,String tool){public Source{if(count<1||count>64)throw new IllegalArgumentException();}}
 public record Action(String kind,String rule,String item,int count){}
 public record Answer(String status,List<Action> actions,Map<String,Integer> remaining){public Answer{actions=List.copyOf(actions);remaining=Map.copyOf(remaining);}}
 private static final class State {
   Map<String,Integer> stock;List<Action> actions;
   State(Map<String,Integer> s){stock=new HashMap<>(s);actions=new ArrayList<>();}
   State copy(){var n=new State(stock);n.actions.addAll(actions);return n;}
   void adopt(State n){stock=n.stock;actions=n.actions;}
 }
 public static Answer plan(RuleCatalog rules,List<Source> sources,Map<String,Integer> stock,Set<String> stations,String goal,int count,int budget){
   if(count<1||count>64||budget<1||budget>100000||stock.values().stream().anyMatch(x->x<0||x>1000000))throw new IllegalArgumentException();
   var s=new State(stock);int[] work={budget};
   boolean ok=ensure(rules,List.copyOf(sources),Set.copyOf(stations),s,goal,count,new HashSet<>(),work,0);
   return new Answer(ok?"FOUND":work[0]<=0?"BUDGET_EXHAUSTED":"NOT_FOUND",ok?s.actions:List.of(),ok?s.stock:stock);
 }
 private static boolean ensure(RuleCatalog rules,List<Source> sources,Set<String> stations,State s,String item,int count,Set<String> path,int[] work,int depth){
   if(s.stock.getOrDefault(item,0)>=count)return true;
   if(--work[0]<=0||Thread.currentThread().isInterrupted()){work[0]=0;return false;}
   if(depth>=32||!path.add(item))return false;
   try{
     for(var src:sources){
       if(--work[0]<=0)return false;
       if(!src.item.equals(item))continue;
       var n=s.copy();
       if(!src.tool.isEmpty()&&!ensure(rules,sources,stations,n,src.tool,1,path,work,depth+1))continue;
       while(n.stock.getOrDefault(item,0)<count){
         if(--work[0]<=0)return false;
         n.stock.merge(item,src.count,Math::addExact);n.actions.add(new Action("ACQUIRE",src.id,item,src.count));
       }
       s.adopt(n);return true;
     }
     for(var recipe:rules.recipes()){
       if(--work[0]<=0)return false;
       if(recipe.count()>64||!recipe.output().equals(item)||!stations.contains(recipe.station()))continue;
       var n=s.copy();boolean ok=true;
       while(n.stock.getOrDefault(item,0)<count){
         if(--work[0]<=0)return false;
         if(!inputs(rules,sources,stations,n,recipe.inputs(),0,path,work,depth)){ok=false;break;}
         n.stock.merge(item,recipe.count(),Math::addExact);n.actions.add(new Action("CRAFT",recipe.id(),item,recipe.count()));
       }
       if(ok){s.adopt(n);return true;}
     }
     return false;
   }finally{path.remove(item);}
 }
 private static boolean inputs(RuleCatalog rules,List<Source> sources,Set<String> stations,State s,List<RuleCatalog.Ingredient> ins,int i,Set<String> path,int[] work,int depth){
   if(i==ins.size())return true;
   if(i>=64)return false;
   var in=ins.get(i);
   for(String key:in.alternatives().stream().sorted().toList()){
     if(--work[0]<=0)return false;
     var n=s.copy();
     if(!ensure(rules,sources,stations,n,key,in.count(),path,work,depth+1))continue;
     n.stock.compute(key,(k,v)->v==in.count()?null:v-in.count());
     if(inputs(rules,sources,stations,n,ins,i+1,path,work,depth)){s.adopt(n);return true;}
   }
   return false;
 }
}
