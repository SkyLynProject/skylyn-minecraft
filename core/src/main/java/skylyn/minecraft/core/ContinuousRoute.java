package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Local route consumption rules, independent of world mutation. */
public final class ContinuousRoute {
 private ContinuousRoute(){}
 /** Traverse a straight, level continuation as soon as feet enter the intermediate cell.
  * A turn, height change, final target or airborne actor still requires centered arrival. */
 public static boolean advance(Cell origin,Cell step,Cell next,Cell actual,boolean grounded,boolean centered){
   if(!grounded||!step.equals(actual))return false;
   if(centered)return true;
   if(next==null||origin.y()!=step.y()||step.y()!=next.y())return false;
   int dx=step.x()-origin.x(),dz=step.z()-origin.z();
   return Math.abs(dx)+Math.abs(dz)==1&&next.x()-step.x()==dx&&next.z()-step.z()==dz;
 }
 /** A short axis-aligned candidate, NOT proof of passability. Caller must verify every edge. */
 public static List<Cell> corridor(Cell start,Cell goal,boolean xFirst,int maxSteps){
   if(maxSteps<1||start.y()!=goal.y())return List.of();
   long length=Math.abs((long)goal.x()-start.x())+Math.abs((long)goal.z()-start.z());
   if(length==0||length>maxSteps)return List.of();
   var path=new ArrayList<Cell>();int x=start.x(),z=start.z();path.add(start);
   while(x!=goal.x()||z!=goal.z()){
     if(x!=goal.x()&&(xFirst||z==goal.z()))x+=Integer.compare(goal.x(),x);else z+=Integer.compare(goal.z(),z);
     path.add(new Cell(x,start.y(),z));
   }
   return List.copyOf(path);
 }
 /** Bounded prefix toward a same-height goal; host validates visibility, standing and hazards. */
 public static List<Cell> prefix(Cell start,Cell goal,boolean xFirst,int limit){
   if(limit<1||start.y()!=goal.y()||start.equals(goal))return List.of();
   var path=new ArrayList<Cell>();int x=start.x(),z=start.z();path.add(start);
   for(int i=0;i<limit&&(x!=goal.x()||z!=goal.z());i++){
     if(x!=goal.x()&&(xFirst||z==goal.z()))x+=Integer.compare(goal.x(),x);else z+=Integer.compare(goal.z(),z);
     path.add(new Cell(x,start.y(),z));
   }
   return List.copyOf(path);
 }
 /** Only a currently owned native move may protect its requested destination
  * and the immediate in-flight step. Historical target/receipt data is not a lease. */
 public static boolean protectsCut(Cell cut,Cell target,Cell step,boolean active){
   if(!active||cut==null)return false;
   var above=cut.offset(0,1,0);
   return cut.equals(target)||above.equals(target)||cut.equals(step)||above.equals(step);
 }
 /** Bounded evidence from confirmed native edges of one movement job, not a planned route. */
 public static final class StepTrace {
   private final int limit;private final ArrayDeque<Cell> cells=new ArrayDeque<>();
   public StepTrace(int limit){if(limit<2)throw new IllegalArgumentException();this.limit=limit;}
   public void clear(){cells.clear();}
   public void observed(Cell from,Cell to){
     Objects.requireNonNull(from);Objects.requireNonNull(to);
     if(Math.abs((long)from.x()-to.x())+Math.abs((long)from.z()-to.z())!=1||Math.abs((long)from.y()-to.y())>1){clear();return;}
     if(!from.equals(cells.peekLast())){clear();cells.add(from);}
     cells.add(to);while(cells.size()>limit)cells.removeFirst();
   }
   public List<Cell> snapshot(){return List.copyOf(cells);}
 }
 /** Short-lived exclusive next-cell reservation; it grants no movement authority. */
 public static final class Reservations {
   private record Lease(UUID actor,long until){}
   private final Map<String,Lease> cells=new HashMap<>();
   public boolean acquire(String key,UUID actor,long now,long until){
     if(until<now)throw new IllegalArgumentException();
     var prior=cells.get(key);
     if(prior!=null&&prior.until>=now&&!prior.actor.equals(actor))return false;
     cells.put(key,new Lease(actor,until));return true;
   }
   public boolean free(String key,UUID actor,long now){
     var prior=cells.get(key);return prior==null||prior.until<now||prior.actor.equals(actor);
   }
   public void release(String key,UUID actor){var prior=cells.get(key);if(prior!=null&&prior.actor.equals(actor))cells.remove(key);}
   public void expire(long now){cells.values().removeIf(v->v.until<now);}
 }
}
