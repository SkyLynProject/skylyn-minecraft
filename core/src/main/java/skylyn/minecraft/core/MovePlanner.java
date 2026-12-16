package skylyn.minecraft.core;
/** L3 local direction proposal; no world references or hidden information. */
public final class MovePlanner {
 private MovePlanner(){}
 public static Runtime.Intent plan(Runtime.Observation o){
   int dx=Integer.compare(o.targetX(),o.x()), dz=Integer.compare(o.targetZ(),o.z());
   if(dx==0&&dz==0)return null;
   return new Runtime.Intent(o.lease(),o.tick(),o.tick()+10,dx,dz);
 }
}
