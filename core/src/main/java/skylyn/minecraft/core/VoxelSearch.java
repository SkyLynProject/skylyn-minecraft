package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class VoxelSearch {
 public record Answer(RouteSearch.Status status,List<Cell> path,int expanded){public Answer{path=List.copyOf(path);}}
 private record Node(Cell cell,int cost,long score){}
 private static long h(Cell a,Cell b){return Math.max(Math.abs((long)a.y()-b.y()),Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z()));}
 private static long targetDistance(Cell a,Cell b){return Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z())+2L*Math.abs((long)a.y()-b.y());}
 private static List<Cell> path(Cell goal,Map<Cell,Cell> parent){
   var result=new ArrayList<Cell>();for(Cell c=goal;c!=null;c=parent.get(c))result.add(c);
   Collections.reverse(result);return result;
 }
 public static Answer find(VoxelTerrain t,Cell start,Cell goal,int budget){
   if(!t.occupiable(start)||!t.stand(goal))return new Answer(RouteSearch.Status.INSUFFICIENT_EVIDENCE,List.of(),0);
   var q=new PriorityQueue<Node>(Comparator.comparingLong(Node::score));
   var costs=new HashMap<Cell,Integer>();var parent=new HashMap<Cell,Cell>();
   q.add(new Node(start,0,h(start,goal)));costs.put(start,0);int n=0;
   while(!q.isEmpty()){
     if(Thread.currentThread().isInterrupted()||n>=budget)return new Answer(RouteSearch.Status.BUDGET_EXHAUSTED,List.of(),n);
     var v=q.remove();if(v.cost()!=costs.get(v.cell()))continue;n++;
     if(v.cell().equals(goal))return new Answer(RouteSearch.Status.FOUND,path(goal,parent),n);
     for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})for(int dy=-1;dy<=1;dy++){
       Cell c=v.cell().offset(d[0],dy,d[1]);int g=v.cost()+MovementCost.edge(v.cell(),c);
       if(!t.edge(v.cell(),c)||g>=costs.getOrDefault(c,Integer.MAX_VALUE))continue;
       costs.put(c,g);parent.put(c,v.cell());q.add(new Node(c,g,g+h(c,goal)));
     }
   }
   return new Answer(RouteSearch.Status.NOT_FOUND,List.of(),n);
 }

 /**
  * Finds a route to the requested destination when it is known, or to the best
  * reachable observed frontier that makes measurable progress toward it.
  * Unknown terrain is never treated as open space. The caller should take the
  * returned path, observe again at its endpoint, and submit a fresh snapshot.
  */
 public static Answer findTowardFrontier(VoxelTerrain t,Cell start,Cell goal,int budget){
   return findTowardFrontier(t,start,goal,budget,Set.of());
 }
 public static Answer findTowardFrontier(VoxelTerrain t,Cell start,Cell goal,int budget,Set<Cell> visitedWaypoints){
   if(!t.occupiable(start)||budget<1)return new Answer(RouteSearch.Status.INSUFFICIENT_EVIDENCE,List.of(),0);
   var q=new PriorityQueue<Node>(Comparator.comparingLong(Node::score).thenComparingInt(Node::cost));
   var costs=new HashMap<Cell,Integer>();var parent=new HashMap<Cell,Cell>();
   q.add(new Node(start,0,h(start,goal)));costs.put(start,0);
   Cell best=null;long bestScore=Long.MAX_VALUE;long startDistance=targetDistance(start,goal);boolean emergencyEgress=t.threatened(start);int expanded=0;
   while(!q.isEmpty()){
     if(Thread.currentThread().isInterrupted()||expanded>=budget)return new Answer(RouteSearch.Status.BUDGET_EXHAUSTED,List.of(),expanded);
     var v=q.remove();if(v.cost()!=costs.get(v.cell()))continue;expanded++;
     if(v.cell().equals(goal)&&t.stand(goal))return new Answer(RouteSearch.Status.FOUND,path(goal,parent),expanded);
     if(emergencyEgress&&v.cost()>0&&!t.threatened(v.cell()))return new Answer(RouteSearch.Status.FOUND,path(v.cell(),parent),expanded);
     long distance=targetDistance(v.cell(),goal);
     boolean progress=!t.threatened(v.cell())&&distance<startDistance;
     boolean detourFrontier=!t.threatened(v.cell())&&isFrontier(t,v.cell())&&distance<=startDistance+8;
     if(v.cost()>0&&!visitedWaypoints.contains(v.cell())&&(progress||detourFrontier)){
       long score=distance*1024L+v.cost();
       if(score<bestScore){best=v.cell();bestScore=score;}
     }
     for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})for(int dy=-1;dy<=1;dy++){
       Cell next=v.cell().offset(d[0],dy,d[1]);int cost=v.cost()+MovementCost.edge(v.cell(),next);
       if(!t.edge(v.cell(),next)||cost>=costs.getOrDefault(next,Integer.MAX_VALUE))continue;
       costs.put(next,cost);parent.put(next,v.cell());q.add(new Node(next,cost,cost+h(next,goal)));
     }
   }
   if(best==null)return new Answer(RouteSearch.Status.INSUFFICIENT_EVIDENCE,List.of(),expanded);
   return new Answer(RouteSearch.Status.FOUND,path(best,parent),expanded);
 }
 private static boolean isFrontier(VoxelTerrain t,Cell c){
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}})for(int dy=-1;dy<=1;dy++){
     Cell next=c.offset(d[0],dy,d[1]);
     if(!t.observed(next)||!t.observed(next.offset(0,1,0))||!t.observed(next.offset(0,-1,0)))return true;
   }
   return false;
 }
}
