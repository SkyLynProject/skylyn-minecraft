package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 bounded local alternatives to a failed native route. A proposal is not a
 * movement receipt or a grant. Replan after every actual edit/ground transition. */
public final class TerrainRouteAdvisor {
 private TerrainRouteAdvisor(){}
 public record Step(Cell next,TerrainStepAdvisor.Advice advice,int effectTicks){
   public Step{Objects.requireNonNull(next);Objects.requireNonNull(advice);if(effectTicks<0)throw new IllegalArgumentException();}
 }
 public static double distance(Cell at,Cell goal,boolean ascend){
   return Math.abs((long)at.x()-goal.x())+Math.abs((long)at.z()-goal.z())
     +(ascend?3:2)*Math.abs((long)at.y()-goal.y());
 }
 public static List<Step> rank(Cell from,Cell goal,boolean ascend,Collection<Step> choices,Set<Cell> excluded){
   double before=distance(from,goal,ascend);
   return choices.stream().filter(s->!excluded.contains(s.next())&&
       Math.abs((long)from.x()-s.next().x())+Math.abs((long)from.z()-s.next().z())==1&&
       Math.abs((long)from.y()-s.next().y())<=1&&distance(s.next(),goal,ascend)<before&&
       (!ascend||s.next().y()>=from.y())&&
       Set.of(TerrainStepAdvisor.Kind.WALK,TerrainStepAdvisor.Kind.FILL,TerrainStepAdvisor.Kind.CLEAR).contains(s.advice().kind()))
     .sorted(Comparator.comparingDouble((Step s)->s.effectTicks()+12*distance(s.next(),goal,ascend))
       .thenComparingInt(s->s.next().x()).thenComparingInt(s->s.next().z()).thenComparingInt(s->s.next().y())).toList();
 }
 /** L3 task-local guard against route/mutation replay. One attempt per origin/next pair,
  * a bounded number of interventions and explicit arrival confirmation. */
 public static final class Budget {
   private final int limit;private int attempts;
   private record Edge(Cell from,Cell to){}
   private final Set<Edge> tried=new HashSet<>();
   public Budget(int limit){if(limit<1||limit>32)throw new IllegalArgumentException();this.limit=limit;}
   public boolean available(Cell from,Cell to){return attempts<limit&&!tried.contains(new Edge(from,to));}
   public boolean begin(Cell from,Cell to){if(!available(from,to))return false;tried.add(new Edge(from,to));attempts++;return true;}
   public int attempts(){return attempts;}
   public boolean exhausted(){return attempts>=limit;}
   public void reset(){attempts=0;tried.clear();}
 }
}
