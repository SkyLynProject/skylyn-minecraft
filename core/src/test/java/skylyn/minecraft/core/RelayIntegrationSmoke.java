package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public class RelayIntegrationSmoke {
 public static void main(String[] args){
  for(int n:new int[]{4,16}){
   var locks=new RelayReservations();var stock=new WarehouseLedger();var missions=new SettlementCommitments();
   UUID from=UUID.randomUUID(),to=UUID.randomUUID(),third=UUID.randomUUID(),a=UUID.randomUUID();
   String item="minecraft:oak_log";stock.observe(from,Map.of(item,40),0);stock.observe(to,Map.of(item,0),0);
   var g=new Goal(Purpose.REBALANCE,"materials",1,66,true,1);
   var m=missions.assign(a,g,0).orElseThrow();
   var l=locks.reserve(a,from,to,0,100).orElseThrow();
   var claim=stock.reserve(from,item,a,m.id(),16,0,100,100).orElseThrow();
   assert locks.locked(from,0)&&locks.locked(to,0)&&!locks.locked(third,0);
   for(int i=1;i<n;i++){
    UUID b=UUID.randomUUID();assert locks.reserve(b,from,to,0,100).isEmpty();assert missions.assign(b,g,0).isEmpty();
   }
   var haul=new HaulTicket(a,from,to,item,16,100);
   assert stock.confirm(claim,40,24,16,1)&&haul.pickup(1,true,16,16);
   assert missions.current(a).orElseThrow().progress()==0&&haul.delivered()==0;
   assert stock.snapshot(to).orElseThrow().stock().get(item)==0;
   assert locks.valid(l,2)&&haul.deliver(2,true,16,16);
   stock.observe(to,Map.of(item,16),2);
   var effect=UUID.randomUUID();assert missions.observe(a,m.id(),effect,true,1,"confirmed delivery").orElseThrow().progress()==1;
   assert missions.observe(a,m.id(),effect,true,1,"duplicate").isEmpty();
   assert missions.close(a,m.id(),SettlementCommitments.State.ACCEPTED,"done").isPresent();
   locks.release(l);assert !locks.locked(from,2)&&!locks.locked(to,2);
   assert stock.snapshot(from).orElseThrow().stock().get(item)+stock.snapshot(to).orElseThrow().stock().get(item)==40;
   // Player opens destination during transit; no delivery credit, no synthetic return.
   var l2=locks.reserve(a,from,to,3,100).orElseThrow();
   var t2=new HaulTicket(a,from,to,item,8,100);assert t2.pickup(4,true,8,8);
   locks.invalidate(to);assert !locks.valid(l2,4);t2.cancel();
   assert t2.state()==HaulTicket.State.CARGO_HELD&&t2.cargo()==8&&t2.delivered()==0;
   var l3=locks.reserve(a,from,to,5,6).orElseThrow();assert !locks.valid(l3,7)&&!locks.locked(to,7);
   var unknown=new HaulTicket(a,from,to,item,8,100);unknown.uncertain();assert unknown.state()==HaulTicket.State.UNCERTAIN;
  }
  System.out.println("RelayIntegrationSmoke OK");
 }
}
