package skylyn.minecraft.core;
import java.util.*;
public class PickupSmoke {
 public static void main(String[] args){
   UUID a=UUID.randomUUID(),near=UUID.randomUUID();
   var drops=new ArrayList<PickupAdvisor.Drop>(List.of(new PickupAdvisor.Drop(near,"log",2,1),new PickupAdvisor.Drop(UUID.randomUUID(),"log",2,2),new PickupAdvisor.Drop(UUID.randomUUID(),"stone",2,0.1)));
   var q=new PickupAdvisor.Query(a,7,20,"log",drops);drops.clear();
   var i=PickupAdvisor.choose(q).orElseThrow();
   if(!i.drop().equals(near)||i.epoch()!=7||i.expires()!=30||!i.actor().equals(a))throw new AssertionError();
   if(PickupAdvisor.choose(new PickupAdvisor.Query(a,8,20,"log",List.of(new PickupAdvisor.Drop(near,"log",1,3)))).isPresent())throw new AssertionError();
   System.out.println("PASS: immutable pickup observations, item filter, nearest candidate, range, epoch and expiry");
 }
}
