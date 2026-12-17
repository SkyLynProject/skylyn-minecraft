package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.Terrain.Cell;
/** L0 advisory search. No host objects, no authority, no execution. */
public final class RouteSearch {
 public enum Status { FOUND, NOT_FOUND, BUDGET_EXHAUSTED, INSUFFICIENT_EVIDENCE }
 public record Answer(Status status,List<Cell> path,int expanded){
   public Answer {path=List.copyOf(path);}
 }
 private record Node(Cell cell,int g,long f){}
 private static long distance(Cell a,Cell b){return Math.abs((long)a.x()-b.x())+Math.abs((long)a.z()-b.z());}
 public static Answer find(Terrain terrain,Cell start,Cell goal,int budget){
   if(!terrain.allows(start)||!terrain.allows(goal))return new Answer(Status.INSUFFICIENT_EVIDENCE,List.of(),0);
   var open=new PriorityQueue<Node>(Comparator.comparingLong(Node::f).thenComparingInt(Node::g));
   var costs=new HashMap<Cell,Integer>();var parents=new HashMap<Cell,Cell>();
   open.add(new Node(start,0,distance(start,goal)));costs.put(start,0);
   int expanded=0;
   while(!open.isEmpty()){
     if(Thread.currentThread().isInterrupted()||expanded>=budget)return new Answer(Status.BUDGET_EXHAUSTED,List.of(),expanded);
     Node n=open.remove();if(n.g()!=costs.get(n.cell()))continue;
     expanded++;
     if(n.cell().equals(goal)){
       var path=new ArrayList<Cell>();for(Cell c=goal;c!=null;c=parents.get(c))path.add(c);
       Collections.reverse(path);return new Answer(Status.FOUND,path,expanded);
     }
     for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
       Cell c=new Cell(n.cell().x()+d[0],n.cell().z()+d[1]);int g=n.g()+1;
       if(!terrain.allows(c)||g>=costs.getOrDefault(c,Integer.MAX_VALUE))continue;
       costs.put(c,g);parents.put(c,n.cell());open.add(new Node(c,g,g+distance(c,goal)));
     }
   }
   return new Answer(Status.NOT_FOUND,List.of(),expanded);
 }
}
