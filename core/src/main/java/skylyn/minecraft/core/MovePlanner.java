package skylyn.minecraft.core;
/** L3 local direction proposal; no world references or hidden information. */
public final class MovePlanner {
 private MovePlanner(){}
 public static Runtime.Intent plan(Runtime.Observation o){
   if(o.terrain()!=null){
     var a=RouteSearch.find(o.terrain(),new Terrain.Cell(o.x(),o.z()),new Terrain.Cell(o.targetX(),o.targetZ()),4096);
     if(a.status()!=RouteSearch.Status.FOUND||a.path().size()<2)return null;
     var next=a.path().get(1);
     return new Runtime.Intent(o.lease(),o.tick(),o.tick()+10,next.x()-o.x(),next.z()-o.z(),o.x(),o.z());
   }
   int dx=Integer.compare(o.targetX(),o.x()), dz=Integer.compare(o.targetZ(),o.z());
   if(dx==0&&dz==0)return null;
   return new Runtime.Intent(o.lease(),o.tick(),o.tick()+10,dx,dz);
 }
}
