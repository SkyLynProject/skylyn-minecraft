package skylyn.minecraft.core;
import java.util.*;
public class HaulTicketSmoke {
 public static void main(String[] args){
  var actor=UUID.randomUUID();var src=UUID.randomUUID();var dst=UUID.randomUUID();
  for(int n:new int[]{4,16}){
   for(int i=0;i<n;i++){
    var t=new HaulTicket(actor,src,dst,"minecraft:oak_log",8,100);
    assert !t.deliver(1,true,8,8);assert t.delivered()==0;
    assert t.pickup(2,true,8,8)&&t.cargo()==8&&t.delivered()==0;
    assert !t.pickup(3,true,8,8);
    assert t.deliver(4,true,3,3)&&t.delivered()==3&&t.cargo()==5;
    assert t.deliver(5,true,5,5)&&t.state()==HaulTicket.State.DELIVERED;
    assert !t.deliver(6,true,1,1)&&t.delivered()==8;
   }
  }
  var t=new HaulTicket(actor,src,dst,"bread",4,10);
  assert t.pickup(1,true,4,4);t.expire(11);assert t.state()==HaulTicket.State.CARGO_HELD&&t.cargo()==4&&t.delivered()==0;
  var bad=new HaulTicket(actor,src,dst,"bread",4,10);
  assert !bad.pickup(1,true,4,3)&&bad.state()==HaulTicket.State.UNCERTAIN;
  var denied=new HaulTicket(actor,src,dst,"bread",4,10);
  assert !denied.pickup(1,false,0,0)&&denied.state()==HaulTicket.State.CANCELLED;
  var interrupted=new HaulTicket(actor,src,dst,"bread",4,10);
  assert interrupted.pickup(1,true,4,4);assert !interrupted.deliver(2,false,0,0)&&interrupted.state()==HaulTicket.State.CARGO_HELD;
  System.out.println("HaulTicketSmoke OK");
 }
}
