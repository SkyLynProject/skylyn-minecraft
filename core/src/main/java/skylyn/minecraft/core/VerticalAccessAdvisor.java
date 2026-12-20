package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L0 geometric support-column advice. Unknown clearance or material is not permission. */
public final class VerticalAccessAdvisor {
 private VerticalAccessAdvisor(){}
 public record Plan(Cell base,Cell target,List<Cell> supports){
   public Plan{supports=List.copyOf(supports);}
 }
 public static final int MAX_COLUMN=5;
 /** Nearby geometric base candidates only; callers must observe stand, clearance and authority. */
 public static List<Cell> bases(Cell from,Cell target,double eyeHeight,double reach){
   if(!Double.isFinite(eyeHeight)||eyeHeight<=0||eyeHeight>3||!Double.isFinite(reach)||reach<=0||reach>5)return List.of();
   var out=new ArrayList<Cell>();
   for(int dy=-1;dy<=1;dy++)for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
     var p=from.offset(dx,dy,dz);if(p.equals(from)||target.y()<=p.y())continue;
     if(plan(p,target,eyeHeight,reach,MAX_COLUMN,MAX_COLUMN,c->true,c->true).isPresent())out.add(p);
   }
   return out.stream().sorted(Comparator.comparingLong((Cell p)->Math.abs((long)p.x()-from.x())+Math.abs((long)p.z()-from.z())+2*Math.abs((long)p.y()-from.y()))
     .thenComparingInt(Cell::x).thenComparingInt(Cell::y).thenComparingInt(Cell::z)).limit(24).toList();
 }
 public static Optional<Plan> plan(Cell base,Cell target,double eyeHeight,double reach,int materialCount,int limit,Predicate<Cell> clear,Predicate<Cell> permittedSupport){
   if(!Double.isFinite(eyeHeight)||eyeHeight<=0||eyeHeight>3||!Double.isFinite(reach)||reach<=0||reach>5||materialCount<1||limit<1)return Optional.empty();
   if(target.y()<=base.y()||target.x()==base.x()&&target.z()==base.z())return Optional.empty();
   double dx=(double)target.x()-base.x(),dz=(double)target.z()-base.z();
   var supports=new ArrayList<Cell>();
   for(int rise=1;rise<=Math.min(6,Math.min(materialCount,limit));rise++){
     var p=base.offset(0,rise-1,0);
     // Feet, head and swept head space during a native jump.
     if(!permittedSupport.test(p)||!clear.test(p)||!clear.test(p.offset(0,1,0))||!clear.test(p.offset(0,2,0))||!clear.test(p.offset(0,3,0)))break;
     supports.add(p);
     double dy=target.y()+.5-(base.y()+rise+eyeHeight);
     if(dx*dx+dz*dz+dy*dy<=reach*reach)return Optional.of(new Plan(base,target,supports));
   }
   return Optional.empty();
 }
}
