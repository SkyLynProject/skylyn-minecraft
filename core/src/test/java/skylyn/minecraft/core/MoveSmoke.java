package skylyn.minecraft.core;
import java.util.UUID;
public class MoveSmoke {
 public static void main(String[] args){
   var l=new Runtime.Lease(UUID.randomUUID(),1,1,UUID.randomUUID());
   var i=MovePlanner.plan(new Runtime.Observation(l,4,0,64,0,true,8,64,-3));
   if(i.dx()!=1||i.dz()!=-1||i.expiresTick()!=14||!i.lease().equals(l))throw new AssertionError();
   if(MovePlanner.plan(new Runtime.Observation(l,4,8,64,-3,true,8,64,-3))!=null)throw new AssertionError();
   System.out.println("PASS: immutable target, directional proposal, arrival produces no proposal");
 }
}
