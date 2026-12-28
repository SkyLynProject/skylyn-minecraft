package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.SettlementCommitments.State.*;
import static skylyn.minecraft.core.SettlementWorkPool.PausePolicy.*;

public final class DutyRecoveryTest {
 private static final UUID A=new UUID(0,1), B=new UUID(0,2);
 private static final Goal WOOD=new Goal(Purpose.SUPPLY,"materials",3,72,true,1,3), MINE=new Goal(Purpose.SUPPLY,"minerals",2,60,true,1,2), ESCAPE=new Goal(Purpose.INFRASTRUCTURE,"escape",1,120,false,1,1), TABLE=new Goal(Purpose.FACILITY,"table",1,105,false,1,1);
 private static CollectiveWorkAdvisor.Ranked bid(Goal g,int readiness,boolean aid){return new CollectiveWorkAdvisor.Ranked(new CollectiveWorkAdvisor.Bid(g,readiness,1,aid,0),1,0,0);}
 private static final List<CollectiveWorkAdvisor.Ranked> RANKED=List.of(bid(MINE,2,false),bid(WOOD,2,false));
 private static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 private static SettlementCommitments board(){var b=new SettlementCommitments();b.workPool().publish(List.of(WOOD,MINE,ESCAPE,TABLE),0);return b;}
 private static void pause(SettlementCommitments b,SettlementCommitments.Mission m,long t){check(b.close(m.actor(),m.id(),PAUSED,"local budget",t,RECOVER_LOCAL).isPresent(),"pause");}
 public static void main(String[] args){
  var b=board();var p=b.workPool();var m=b.assign(A,WOOD,1).orElseThrow();var d=p.duty(A).orElseThrow();pause(b,m,10);
  var pending=p.duty(A).orElseThrow();check(pending.recovering()&&pending.mission()==null&&pending.id().equals(d.id())&&pending.emptyRecoveries()==1,"same duty, no live authority");
  check(b.current(A).isEmpty()&&b.remaining(WOOD)==0,"mission released");
  check(b.observe(A,m.id(),UUID.randomUUID(),true,3,"stale").isEmpty(),"old receipt rejected");
  var peer=b.assign(B,WOOD,11).orElseThrow();check(b.assign(A,WOOD,110).isEmpty(),"no capacity reservation");b.close(B,peer.id(),REVOKED,"done",111);
  int checks=0;
  for(int t=10;t<=411;t++)for(boolean hungry:new boolean[]{false,true})for(int mode=0;mode<5;mode++){
   var ranked=switch(mode){case 1->List.of(bid(ESCAPE,3,false),bid(WOOD,2,false));case 2->List.of(bid(TABLE,2,false),bid(WOOD,2,false));case 3->List.of(bid(MINE,2,true),bid(WOOD,2,false));case 4->List.of(bid(MINE,2,false));default->RANKED;};
   var closures=mode==2?Set.of(TABLE.key()):Set.<String>of();
   check(p.deferOrdinaryAssignment(A,ranked,closures,hungry,t)==(!hungry&&t<110&&(mode==0||mode==4)),"bounded wait/override");
   check(p.continuation(A,ranked,closures,hungry,t).isPresent()==(!hungry&&t>=110&&t<410&&mode==0),"ready same-role preference only");checks++;
  }
  var second=b.assign(A,WOOD,112).orElseThrow();check(p.duty(A).orElseThrow().id().equals(d.id())&&second.progress()==0&&!m.id().equals(second.id()),"fresh batch, same duty");
  check(b.close(A,m.id(),REVOKED,"stale",113).isEmpty(),"stale close");pause(b,second,120);
  var third=b.assign(A,WOOD,220).orElseThrow();check(p.duty(A).orElseThrow().emptyRecoveries()==2,"second recovery");pause(b,third,230);check(p.duty(A).isEmpty(),"zero-credit retries capped");
  var fourth=b.assign(A,WOOD,330).orElseThrow();check(!p.duty(A).orElseThrow().id().equals(d.id()),"new duty after exhaustion");
  pause(b,fourth,340);var fifth=b.assign(A,WOOD,440).orElseThrow();b.observe(A,fifth.id(),UUID.randomUUID(),true,1,"real partial credit").orElseThrow();pause(b,fifth,441);check(p.duty(A).orElseThrow().emptyRecoveries()==0,"actual partial credit resets streak");
  p.publish(List.of(MINE),442);check(p.duty(A).isEmpty(),"withdrawn order");p.publish(List.of(WOOD,MINE),443);check(p.continuation(A,RANKED,Set.of(),false,550).isEmpty(),"republished order cannot resurrect");
  for(int mode=0;mode<4;mode++){
   b=board();p=b.workPool();m=b.assign(A,WOOD,1).orElseThrow();d=p.duty(A).orElseThrow();
   if(mode==0){b.close(A,m.id(),PAUSED,"explicit reassignment",2);check(p.duty(A).isEmpty(),"release default");}
   if(mode==1){b.close(A,m.id(),REVOKED,"withdrawn",2,RECOVER_LOCAL);check(p.duty(A).isEmpty(),"revocation wins");}
   if(mode==2){pause(b,m,2);p.forget(A);check(p.duty(A).isEmpty(),"revoke while pending");}
   if(mode==3){pause(b,m,2);b.assign(A,ESCAPE,3).orElseThrow();check(!p.duty(A).orElseThrow().id().equals(d.id()),"urgent reassignment replaces duty");}
  }
  b=new SettlementCommitments();m=b.assign(A,WOOD,1).orElseThrow();pause(b,m,2);check(b.workPool().duty(A).isEmpty(),"legacy opt-out");
  System.out.println("PASS: "+checks+" recovery time/priority combinations; fresh mission, no reservation, partial credit, capped retry, withdrawal and legacy boundaries");
 }
}
