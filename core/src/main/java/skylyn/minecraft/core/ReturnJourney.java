package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Task-local reverse traversal of previously traveled edges. Each step remains a hint,
 * not a navigability proof. Caller admits and verifies actual movement. */
public final class ReturnJourney {
 public static final int MAX_LEGS=32;
 private final Cell anchor;
 private final Set<Cell> visited=new HashSet<>();
 private record Edge(Cell from,Cell to){}
 private final Set<Edge> failed=new HashSet<>();
 private Cell expected,current;private int legs;
 private UUID traceProject;private List<Cell> traceGeometry=List.of();private ContinuousRoute.StepTrace mineTrace;
 /** Optional diagnostic trace across adjacent native jobs of this return only.
  * A different project, route, or actual start cannot inherit old evidence. */
 public Optional<ContinuousRoute.StepTrace> mineTrace(UUID project,List<Cell> geometry,Cell origin){
   Objects.requireNonNull(project);Objects.requireNonNull(geometry);Objects.requireNonNull(origin);
   var prior=mineTrace==null?List.<Cell>of():mineTrace.snapshot();
   if(!project.equals(traceProject)||!geometry.equals(traceGeometry)||!prior.isEmpty()&&!prior.get(prior.size()-1).equals(origin))clearMineTrace();
   if(mineTrace==null){
     if(geometry.size()<2||!geometry.get(geometry.size()-1).equals(origin))return Optional.empty();
     traceProject=project;traceGeometry=List.copyOf(geometry);mineTrace=new ContinuousRoute.StepTrace(MineSitePlan.MAX_SECTIONS+1);
   }
   return Optional.of(mineTrace);
 }
 private void clearMineTrace(){if(mineTrace!=null)mineTrace.clear();mineTrace=null;traceProject=null;traceGeometry=List.of();}
 public ReturnJourney(Cell anchor,Cell start){this.anchor=Objects.requireNonNull(anchor);current=Objects.requireNonNull(start);visited.add(current);}
 public static boolean needed(Cell anchor,Cell at){return (long)anchor.y()-at.y()>=4;}
 public static boolean near(Cell anchor,Cell at){
   return at.y()>=anchor.y()-1L&&at.y()<=anchor.y()+2L&&Math.abs((long)at.x()-anchor.x())<=12&&Math.abs((long)at.z()-anchor.z())<=12;
 }
 public boolean arrived(Cell at){return near(anchor,at);}
 public boolean available(Cell p){return legs<MAX_LEGS&&!visited.contains(p);}
 public boolean begin(Cell from,Cell next,Predicate<Cell> permitted){
   if(expected!=null||!current.equals(from)||!available(next)||failed.contains(new Edge(from,next))||!permitted.test(next)
     ||Math.abs((long)from.x()-next.x())+Math.abs((long)from.z()-next.z())!=1||Math.abs((long)from.y()-next.y())>1)return false;
   expected=next;legs++;return true;
 }
 public boolean observe(Cell actual,boolean movementConfirmed){
   if(expected==null||!movementConfirmed||!expected.equals(actual))return false;
   visited.add(actual);current=actual;expected=null;return true;
 }
 public void cancelPending(){expected=null;clearMineTrace();}
 /** A native failed traversal is not retried unchanged. A verified geometry
  * mutation may reopen this exact edge; a request alone cannot do so. */
 public void rejectPending(){if(expected!=null){failed.add(new Edge(current,expected));expected=null;}clearMineTrace();}
 public void repaired(Cell next){failed.remove(new Edge(current,next));}
 public int legs(){return legs;}
 public Cell expected(){return expected;}
}
