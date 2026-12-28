package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L3 target admission, coordinated on the server thread. No authority to create tasks.
 * Conservative spatial separation when a resource object's exact boundary is unknown. */
public final class LocalTargetClaims {
 public enum Kind { TREE, SURVEY }
 public record Claim(UUID actor,UUID task,Kind kind,Set<Cell> footprint){}
 private final Map<UUID,Claim> active=new HashMap<>();
 private final Map<Cell,Long> failed=new LinkedHashMap<>();
 private static boolean overlaps(Kind kind,Cell a,Cell b){
   long x=Math.abs((long)a.x()-b.x()),z=Math.abs((long)a.z()-b.z()),y=Math.abs((long)a.y()-b.y());
   return kind==Kind.TREE?x<=2&&z<=2&&y<=12:x<=4&&z<=4&&y<=4;
 }
 public boolean available(UUID actor,Kind kind,Collection<Cell> footprint,long now){
   if(footprint.isEmpty()||footprint.size()>64)return false;
   if(kind==Kind.TREE&&footprint.stream().anyMatch(p->failed.getOrDefault(p,Long.MIN_VALUE)>now))return false;
   return active.values().stream().filter(c->!c.actor().equals(actor)&&c.kind()==kind)
     .noneMatch(c->c.footprint().stream().anyMatch(a->footprint.stream().anyMatch(b->overlaps(kind,a,b))));
 }
 public boolean claim(UUID actor,UUID task,Kind kind,Collection<Cell> footprint,long now){
   if(active.containsKey(actor)||!available(actor,kind,footprint,now))return false;
   active.put(actor,new Claim(actor,task,kind,Set.copyOf(footprint)));return true;
 }
 public boolean extend(UUID actor,UUID task,Cell p,long now){
   var c=active.get(actor);if(c==null||!c.task().equals(task))return false;
   if(c.footprint().contains(p))return true;
   var cells=new HashSet<>(c.footprint());cells.add(p);
   if(!available(actor,c.kind(),cells,now))return false;
   active.put(actor,new Claim(actor,task,c.kind(),Set.copyOf(cells)));return true;
 }
 public boolean owns(UUID actor,UUID task,Cell p){var c=active.get(actor);return c!=null&&c.task().equals(task)&&c.footprint().contains(p);}
 /** Exact task release for a provisional admission; a stale task may not
  * release the next task's footprint. Actor-wide release remains for revocation. */
 public boolean release(UUID actor,UUID task){
   var c=active.get(actor);return c!=null&&Objects.equals(c.task(),task)&&active.remove(actor,c);
 }
 public void release(UUID actor){active.remove(actor);}
 public boolean retryResource(Cell p,long now){return failed.getOrDefault(p,Long.MIN_VALUE)<=now;}
 public void failed(Cell p,long now){failed.remove(p);failed.put(p,now+300);while(failed.size()>512)failed.remove(failed.keySet().iterator().next());}
 /** Connected observed log component only. Partial observations may split a real tree.
  * The spatial exclusion buffer handles nearby disconnected fragments conservatively. */
 public static Set<Cell> tree(Cell start,Set<Cell> logs){
   var out=new LinkedHashSet<Cell>();var queue=new ArrayDeque<Cell>();out.add(start);queue.add(start);
   while(!queue.isEmpty()&&out.size()<64){
     var p=queue.removeFirst();
     for(int dx=-1;dx<=1&&out.size()<64;dx++)for(int dy=-1;dy<=1&&out.size()<64;dy++)for(int dz=-1;dz<=1&&out.size()<64;dz++){
       var q=p.offset(dx,dy,dz);
       if(Math.abs((long)q.x()-start.x())>4||Math.abs((long)q.z()-start.z())>4||Math.abs((long)q.y()-start.y())>12)continue;
       if(logs.contains(q)&&out.add(q))queue.add(q);
     }
   }
   return Set.copyOf(out);
 }
}
