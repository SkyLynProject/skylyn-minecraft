package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.SettlementCommitments.State.*;

public final class SettlementWorkPoolTest {
 private static UUID id(int n){return new UUID(0,n);}
 private static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 private static Goal wood(int quantity,int capacity,int ceiling){return new Goal(Purpose.SUPPLY,"materials",quantity,72,true,capacity,ceiling);}
 private static final Goal mine=new Goal(Purpose.SUPPLY,"minerals",2,60,true,3,6);
 private static final Goal shelter=new Goal(Purpose.INFRASTRUCTURE,"shelter",2,86,false,1,2);
 private static final Goal escape=new Goal(Purpose.INFRASTRUCTURE,"escape",1,120,false,1,1);
 private static final Goal facility=new Goal(Purpose.FACILITY,"table",1,105,false,1,1);
 private static CollectiveWorkAdvisor.Ranked bid(Goal g,int ready,boolean assist){return new CollectiveWorkAdvisor.Ranked(new CollectiveWorkAdvisor.Bid(g,ready,1,assist,0),1,0,0);}
 private static SettlementCommitments.Mission complete(SettlementCommitments board,SettlementCommitments.Mission m,int effect,long now){
  var revised=board.observe(m.actor(),m.id(),id(effect),true,m.goal().quantity(),"isolated confirmed batch").orElseThrow();
  check(board.close(m.actor(),m.id(),ACCEPTED,"batch confirmed",now).isPresent(),"close confirmed");return revised;
 }
 public static void main(String[] args){
  stablePool(); boundaries(); int cases=capacity();
  System.out.println("PASS: stable L2 work orders, confirmed-batch continuation, current authorization, finite blocked review, emergency/assistance precedence, "+cases+" capacity combinations");
 }
 private static void stablePool(){
  var b=new SettlementCommitments();var p=b.workPool();var w=wood(2,2,4);
  check(!p.enabled(),"legacy opt-in");check(p.publish(List.of(w,mine,shelter),0),"initial publication");
  var order=p.orders().stream().filter(o->o.goal().equals(w)).findFirst().orElseThrow();
  var m=b.assign(id(1),w,1).orElseThrow();var duty=p.duty(id(1)).orElseThrow();
  check(duty.order().equals(order.id())&&duty.mission().equals(m.id()),"real mission attached");
  check(b.assign(id(1),mine,1).isEmpty(),"no second mission");
  var changed=wood(3,2,6);check(p.publish(List.of(changed,mine,shelter),2),"budget update");
  check(p.orders().stream().filter(o->o.goal().equals(changed)).findFirst().orElseThrow().id().equals(order.id()),"stable order through budget update");
  check(b.assign(id(2),w,2).isEmpty(),"stale exact budget denied");
  check(b.current(id(1)).orElseThrow().id().equals(m.id()),"no preemption by snapshot");
  check(!p.mayReviewAlternative(m,199,false)&&p.mayReviewAlternative(m,200,false)&&p.mayReviewAlternative(m,0,true),"bounded review and survival override");
  check(b.close(id(1),m.id(),ACCEPTED,"unconfirmed",2).isEmpty(),"no false acceptance");
  complete(b,m,100,3);
  check(p.duty(id(1)).orElseThrow().id().equals(duty.id())&&p.duty(id(1)).orElseThrow().mission()==null,"same duty between batches, no live mission");
  var ranking=List.of(bid(mine,2,false),bid(changed,2,false));
  check(p.continuation(id(1),ranking,Set.of(),false,4).orElseThrow().bid().goal().equals(changed),"admitted continuation preferred");
  check(p.continuation(id(1),List.of(bid(mine,2,false)),Set.of(),false,4).isEmpty(),"no invented bid");
  check(p.continuation(id(1),List.of(bid(mine,2,false),bid(changed,1,false)),Set.of(),false,4).isEmpty(),"no speculative priority");
  check(p.continuation(id(1),ranking,Set.of(),true,4).isEmpty(),"survival override");
  check(p.continuation(id(1),List.of(bid(escape,3,false),bid(changed,2,false)),Set.of(),false,4).isEmpty(),"escape override");
  check(p.continuation(id(1),List.of(bid(facility,2,false),bid(changed,2,false)),Set.of(facility.key()),false,4).isEmpty(),"prepared closure override");
  check(p.continuation(id(1),List.of(bid(mine,2,true),bid(changed,2,false)),Set.of(),false,4).isEmpty(),"assistance override");
  check(p.continuation(id(1),ranking,Set.of(),false,203).isEmpty(),"grace expires exactly");
  var next=b.assign(id(1),changed,4).orElseThrow();
  check(!next.id().equals(m.id())&&next.progress()==0&&p.duty(id(1)).orElseThrow().id().equals(duty.id()),"fresh mission, same duty, no transferred credit");
  check(b.observe(id(1),m.id(),id(101),true,1,"stale effect").isEmpty(),"old mission cannot credit new one");
  check(b.close(id(1),m.id(),REVOKED,"stale close",5).isEmpty(),"old mission cannot release new duty");
  check(p.publish(List.of(mine,shelter),5),"withdrawn");check(p.duty(id(1)).isEmpty(),"withdrawn order removes affinity");
  check(b.current(id(1)).isPresent(),"native retention/close stays with existing ledger");
  check(b.assign(id(2),changed,5).isEmpty(),"withdrawn order cannot assign");
  b.close(id(1),next.id(),PAUSED,"withdrawn",6);p.publish(List.of(changed,mine,shelter),7);
  var again=b.assign(id(1),changed,8).orElseThrow();check(!p.duty(id(1)).orElseThrow().order().equals(order.id()),"republication fresh order");
  b.close(id(1),again.id(),REVOKED,"revoked",9);check(p.duty(id(1)).isEmpty(),"revocation clears duty");
 }
 private static void boundaries(){
  var b=new SettlementCommitments();var p=b.workPool();var w=wood(1,1,1);p.publish(List.of(w,mine),0);
  var m=b.assign(id(1),w,1).orElseThrow();complete(b,m,200,2);
  // An idle continuation is never a second reservation or a capacity bypass.
  var peer=b.assign(id(2),w,3).orElseThrow();check(b.assign(id(1),w,3).isEmpty(),"peer owns capacity");
  b.close(id(2),peer.id(),PAUSED,"blocked",4);check(p.duty(id(2)).isEmpty(),"pause releases duty");
  p.forget(id(1));check(p.duty(id(1)).isEmpty(),"revoked while between batches");
  m=b.assign(id(1),w,5).orElseThrow();complete(b,m,201,6);
  var changedMode=new Goal(Purpose.SUPPLY,"materials",1,72,false,1,1);p.publish(List.of(changedMode,mine),7);
  check(p.duty(id(1)).isEmpty(),"delivery mode changed; no stale continuity");
  b.assign(id(1),changedMode,8).orElseThrow();
  var legacy=new SettlementCommitments();var lm=legacy.assign(id(1),mine,0).orElseThrow();
  check(legacy.workPool().mayReviewAlternative(lm,0,false),"legacy profiles unchanged");
 }
 private static int capacity(){int cases=0;
  for(int cap=1;cap<=16;cap++)for(int quantity=1;quantity<=4;quantity++)for(int ceiling=quantity;ceiling<=32;ceiling++){
   var b=new SettlementCommitments();var w=wood(quantity,cap,ceiling);b.workPool().publish(List.of(w),0);
   for(int a=1;a<=16;a++)b.assign(id(a),w,a);
   check(b.assigned(w)<=cap&&b.remaining(w)<=ceiling,"capacity/quantity ceiling");
   check(b.active().stream().allMatch(m->b.workPool().duty(m.actor()).orElseThrow().mission().equals(m.id())),"all mission identities match");
   var shrink=wood(1,1,1);b.workPool().publish(List.of(shrink),20);
   check(b.assign(id(99),shrink,21).isEmpty(),"shrink does not admit further workers");
   for(var m:b.active())b.close(m.actor(),m.id(),PAUSED,"boundary",22);
   check(b.assign(id(99),shrink,23).isPresent(),"released capacity reusable");cases++;
  }return cases;
 }
}
