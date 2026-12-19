package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class WarehouseLedgerSmoke {
 public static void main(String[] args){
  var board=new WarehouseLedger();var store=UUID.randomUUID();var a=UUID.randomUUID();var b=UUID.randomUUID();var m=UUID.randomUUID();
  board.observe(store,Map.of("ore",5),0);
  var ca=board.reserve(store,"ore",a,m,4,1,40,100).orElseThrow();
  assert board.available(store,"ore",1,100)==1;
  assert board.reserve(store,"ore",b,m,2,1,40,100).isEmpty();
  var cb=board.reserve(store,"ore",b,m,1,1,40,100).orElseThrow();
  assert !board.admission(ca,4,2) && board.admission(ca,5,2);
  assert !board.confirm(ca,5,2,2,2);
  assert board.confirm(ca,5,1,4,2)&&!board.confirm(ca,5,1,4,2);
  assert board.confirm(cb,1,0,1,3) && board.available(store,"ore",4,100)==0;
  board.observe(store,Map.of("ore",8),5);var ticket=board.reserve(store,"ore",a,m,2,6,8,100).orElseThrow();
  assert !board.current(ticket,9)&&board.available(store,"ore",9,100)==8;
  assert !board.fresh(store,110,100);
  board.invalidate(store);assert board.available(store,"ore",110,100)==0;
  var goal=new Goal(Purpose.SUPPLY,"minerals",4,60,true,16,5);
  var book=new SettlementCommitments();var x=book.assign(a,goal,0).orElseThrow();var y=book.assign(b,goal,0).orElseThrow();
  assert x.goal().quantity()==4&&y.goal().quantity()==1&&book.remaining(goal)==5;
  assert book.assign(UUID.randomUUID(),goal,0).isEmpty();
  var bad=new SettlementLayoutAdvisor.Site("farm",1,0,4,5,true,false,true,false);
  var good=new SettlementLayoutAdvisor.Site("alcove",3,0,2,3,true,false,false,false);
  assert SettlementLayoutAdvisor.rank(List.of(bad,good)).equals(List.of(good));
  System.out.println("WarehouseLedgerSmoke OK — 16 member quota cap, actual stock reservations, stale/expired tokens, site exclusion");
 }
}
