package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Candidate 3x4 roofed work shelter around a real workbench and a service cell.
 * Geometry only: no knowledge of legality, materials, or native reach. */
public final class WorkshopShelter {
 private WorkshopShelter(){}
 public record Plan(Cell table,Cell service,Cell entrance,Cell outside,List<EngineeringProject.Work> work){
   public Plan{work=List.copyOf(work);}
 }
 /** A productive, still finishable shell is an engineering obligation, not
  * an unstarted opportunity. Never revive invalidated or unknown effects. */
 public static boolean retainIncomplete(EngineeringProject project){
   return project!=null&&!project.terminal()&&project.count(EngineeringProject.State.PLACED)>0
     &&project.count(EngineeringProject.State.INVALIDATED)==0&&project.count(EngineeringProject.State.UNCONFIRMED)==0;
 }
 /** Geometry hints only. The host must verify legal stands and actual travel.
  * Interior and entrance are deliberate work faces even when close to a wall. */
 public static List<Cell> serviceFaces(Plan plan,EngineeringProject project,boolean standalone,double eyeHeight){
   if(plan==null||project==null||project.terminal()||!Double.isFinite(eyeHeight)||eyeHeight<=0||eyeHeight>3)return List.of();
   var faces=new ArrayList<>(List.of(plan.service(),plan.entrance(),plan.outside()));
   if(standalone)faces.add(plan.table());
   var pending=project.pending();
   return faces.stream().filter(q->pending.stream().anyMatch(w->{
     var p=w.cell();double dy=p.y()+0.5-q.y()-eyeHeight;
     return Math.pow((double)p.x()-q.x(),2)+dy*dy+Math.pow((double)p.z()-q.z(),2)<=9;
   })).distinct().toList();
 }
 /** Physical shell and access observations, not proof of occupancy or traversal. */
 public static boolean shellAndAccessObserved(Plan plan,EngineeringProject project,Map<Cell,String> observed,Set<Cell> stands,boolean standalone){
   if(plan==null||project==null||!project.accepted()||!project.entries().stream().map(EngineeringProject.Entry::work).toList().equals(plan.work()))return false;
   var audit=project.audit(observed);
   return audit.intact()==plan.work().size()&&stands.containsAll(List.of(plan.service(),plan.entrance(),plan.outside()))&&(!standalone||stands.contains(plan.table()));
 }
 public static List<Plan> candidates(Cell table){return candidates(table,"minecraft:cobblestone");}
 /** Small open-sided roofed work bay, not a mob-proof house.
  * The host verifies every footprint, support and actual placement. */
 public static List<Plan> coveredBays(Cell table,String material){
   if(material==null||material.isBlank())throw new IllegalArgumentException();
   var out=new ArrayList<Plan>();
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
     int dx=d[0],dz=d[1],sx=-dz,sz=dx;
     var service=table.offset(dx,0,dz);var entrance=table.offset(2*dx,0,2*dz);
     var outside=table.offset(3*dx,0,3*dz);
     var work=new ArrayList<EngineeringProject.Work>();
     for(int y=0;y<=1;y++)for(int[] corner:new int[][]{{0,-1},{1,1}}){
       var q=table.offset(corner[0]*dx+corner[1]*sx,y,corner[0]*dz+corner[1]*sz);
       work.add(new EngineeringProject.Work(q,"minecraft:air",material,material));
     }
     for(int a=0;a<=1;a++)for(int b=-1;b<=1;b++){
       var q=table.offset(a*dx+b*sx,2,a*dz+b*sz);
       work.add(new EngineeringProject.Work(q,"minecraft:air",material,material));
     }
     out.add(new Plan(table,service,entrance,outside,work));
   }
   return List.copyOf(out);
 }
 public static List<Plan> candidates(Cell table,String material){
   if(material==null||material.isBlank())throw new IllegalArgumentException();
   var out=new ArrayList<Plan>();
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
     int dx=d[0],dz=d[1],sx=-dz,sz=dx;
     var service=table.offset(dx,0,dz);var entrance=table.offset(2*dx,0,2*dz);
     var outside=table.offset(3*dx,0,3*dz);
     var work=new ArrayList<EngineeringProject.Work>();
     for(int y=0;y<=2;y++)for(int a=-1;a<=2;a++)for(int b=-1;b<=1;b++){
       boolean boundary=a==-1||a==2||Math.abs(b)==1;
       if(y<2&&(!boundary||a==2&&b==0))continue;
       var cell=table.offset(a*dx+b*sx,y,a*dz+b*sz);
       work.add(new EngineeringProject.Work(cell,"minecraft:air",material,material));
     }
     out.add(new Plan(table,service,entrance,outside,work));
   }
   return List.copyOf(out);
 }
}
