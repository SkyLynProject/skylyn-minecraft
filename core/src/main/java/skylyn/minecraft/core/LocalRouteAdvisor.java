package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/**
 * L0 bounded route tool. Its caller supplies fresh edge evidence; it neither reads
 * a host world nor issues movement. A prefix is advice, not an arrival receipt.
 */
public final class LocalRouteAdvisor {
 private LocalRouteAdvisor(){}
 @FunctionalInterface public interface EdgeEvidence { boolean traversable(Cell from,Cell to); }
 public record Advice(List<Cell> path,boolean goalReached,int probes){
   public Advice{path=List.copyOf(path);}
 }
 private record Node(Cell cell,int cost,int depth,long estimate,Node parent){}
 private static long distance(Cell a,Cell b){
   return Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z())+Math.abs((long)a.y()-b.y());
 }
 private static List<Cell> path(Node end){
   var out=new ArrayList<Cell>();for(Node n=end;n!=null;n=n.parent())out.add(n.cell());
   Collections.reverse(out);return out;
 }
 public static Advice plan(Cell start,Cell goal,int probeBudget,int maxSteps,Set<Cell> excludedEnds,EdgeEvidence evidence){
   Objects.requireNonNull(start);Objects.requireNonNull(goal);Objects.requireNonNull(excludedEnds);Objects.requireNonNull(evidence);
   if(probeBudget<1||maxSteps<1||start.equals(goal))return new Advice(List.of(),start.equals(goal),0);
   var q=new PriorityQueue<Node>(Comparator.comparingLong(Node::estimate).thenComparingInt(Node::cost));
   var costs=new HashMap<Cell,Integer>();
   costs.put(start,0);q.add(new Node(start,0,0,distance(start,goal),null));
   Node best=null;long initial=distance(start,goal),bestDistance=initial;int bestCost=Integer.MAX_VALUE,probes=0;
   // Strict progress for prefixes. Detours remain available if they lead to a better endpoint.
   while(!q.isEmpty()){
     var n=q.remove();if(n.cost()!=costs.get(n.cell()))continue;
     if(n.cell().equals(goal))return new Advice(path(n),true,probes);
     long d=distance(n.cell(),goal);
     if(!n.cell().equals(start)&&!excludedEnds.contains(n.cell())&&d<initial&&(d<bestDistance||d==bestDistance&&n.cost()<bestCost)){
       best=n;bestDistance=d;bestCost=n.cost();
     }
     if(n.depth()>=maxSteps||probes>=probeBudget)continue;
     for(int[] dir:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
       for(int dy:new int[]{0,1,-1}){
         if(probes>=probeBudget)break;
         var next=n.cell().offset(dir[0],dy,dir[1]);int cost=n.cost()+MovementCost.edge(n.cell(),next);
         if(cost>=costs.getOrDefault(next,Integer.MAX_VALUE))continue;
         probes++;
         if(!evidence.traversable(n.cell(),next))continue;
         costs.put(next,cost);
         q.add(new Node(next,cost,n.depth()+1,cost+distance(next,goal),n));
       }
     }
   }
   return new Advice(best==null?List.of():path(best),false,probes);
 }
}
