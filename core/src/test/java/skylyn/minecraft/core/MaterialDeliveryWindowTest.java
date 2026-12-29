package skylyn.minecraft.core;
import java.util.*;
/** Separate donor and recipient windows; no inventory or authority is created. */
public final class MaterialDeliveryWindowTest {
 private static UUID id(int i){return new UUID(0,i);}
 private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args){
  var mission=id(1);var requester=id(2);var donor=id(3);var store=id(4);
  int cases=0;
  for(int grace:new int[]{0,1,100,400})for(int amount=1;amount<=16;amount++)for(int delivered=1;delivered<=amount;delivered++)for(long at:new long[]{10,11,100,209,210}){
   var b=new MaterialDemandBoard();var n=new MaterialDemandBoard.Need(mission,requester,store,"wood","materials",amount,10,210);
   check(b.request(n,grace),"request");
   check(b.deposited(mission,donor,store,"wood","materials",delivered,delivered,at,x->true)==delivered,"deposit");
   long deadline=Math.max(210,at+grace);
   check(b.waiting(mission,210,x->true)==(delivered<amount),"supply before expiry");
   check(!b.waiting(mission,211,x->true),"supplier expires independently");
   check(b.match(donor,store,"wood","materials",211,x->true).isEmpty(),"no late donor authority");
   check(b.deposited(mission,donor,store,"wood","materials",1,1,211,x->true)==0,"late deposit rejected");
   if(deadline>=211){
    var r=b.receipt(mission,requester,deadline,x->true).orElseThrow();
    check(r.outstanding()==delivered,"actual outstanding only");
    check(b.receipt(mission,donor,deadline,x->true).isEmpty(),"wrong requester");
    check(b.receipt(mission,requester,deadline,x->false).isEmpty(),"revocation");
    check(b.received(mission,requester,id(5),store,"wood",delivered,delivered-1,deadline,x->true)==0,"mismatched transfer");
    check(b.received(mission,requester,id(5),store,"wood",delivered,delivered,deadline,x->true)==delivered,"confirmed pickup");
    check(b.canRequest(mission),"partial expired supply fully collected releases slot");
    check(b.received(mission,requester,id(5),store,"wood",1,1,deadline,x->true)==0,"replay");
   }else check(b.canRequest(mission),"expired receipt releases slot");
   check(b.receipt(mission,requester,deadline+1,x->true).isEmpty(),"expiry");cases++;
  }
  var n=new MaterialDemandBoard.Need(mission,requester,store,"wood","materials",4,10,210);
  var b=new MaterialDemandBoard();check(b.request(n,400),"no delivery");
  check(b.active(211,x->true).isEmpty()&&b.canRequest(mission),"no grace without deposit");
  b.close(mission);check(b.request(n,400),"partial deliveries");
  b.deposited(mission,donor,store,"wood","materials",1,1,100,x->true);
  b.deposited(mission,donor,store,"wood","materials",1,1,210,x->true);
  check(b.receipt(mission,requester,610,x->true).orElseThrow().outstanding()==2,"last legal deposit extends bounded window");
  check(b.receipt(mission,requester,611,x->true).isEmpty(),"absolute upper bound");
  check(b.active(300,x->false).isEmpty()&&b.canRequest(mission),"authority loss removes pending receipt");
  b.close(mission);check(b.request(n,400),"mission closure");
  b.deposited(mission,donor,store,"wood","materials",1,1,209,x->true);b.close(mission);
  check(b.receipt(mission,requester,211,x->true).isEmpty(),"closed mission cannot collect");
  System.out.println("PASS: "+cases+" delivery-window combinations; independent deadlines, partial receipts, actual transfer and authority boundaries");
 }
}
