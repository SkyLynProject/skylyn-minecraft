package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/** L2 support capacity and demand lifetime; no simulated warehouse mutation. */
public final class SupplyCoordinationTest {
 private static UUID id(int n){return new UUID(0,n);}
 private static Goal parent=new Goal(Purpose.EQUIP,"pick",1,90,false,32);
 private static Goal supply=new Goal(Purpose.SUPPLY,"materials",3,70,true,1);
 private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args){
  supportCapacity();facilityCapacity();demandLifetime();
  System.out.println("PASS: helper capacity across repeated claims, sequential effects, shared facilities, invalid material demand release and receipt authority");
 }
 private static void supportCapacity(){
  var b=new SettlementCommitments();
  var ps=new ArrayList<SettlementCommitments.Mission>();
  for(int i=1;i<=15;i++){
   var p=b.assign(id(i),parent,0).orElseThrow();ps.add(p);
   check(b.request(p.actor(),supply.key(),1,100),"request");
  }
  var h=b.assign(id(16),supply,2).orElseThrow();
  check(b.claimSupport(h,2).size()==1,"first claim");
  for(int i=0;i<100;i++)check(b.claimSupport(h,2).isEmpty(),"one live ordinary link per helper");
  check(b.pending(2).size()==14,"other parents still pending");
  for(int i=0;i<3;i++){
   var effect=id(100+i);h=b.observe(h.actor(),h.id(),effect,true,1,"confirmed simulated deposit").orElseThrow();
   check(b.publishSupport(h.actor(),h.id(),effect,3+i)==1,"one receipt per ordinary effect");
   check(b.publishSupport(h.actor(),h.id(),effect,3+i)==0,"no repeat receipt");
   for(int j=0;j<15;j++){
    var p=ps.get(j);var r=b.takeSupport(p.actor(),p.id(),3+i);
    check(r.isPresent()==(i==j),"only linked parent gets receipt");
    check(b.current(p.actor()).orElseThrow().progress()==0,"receipt is not progress");
   }
   if(i<2)check(b.claimSupport(h,3+i).size()==1,"next live link");
   check(b.publishSupport(h.actor(),h.id(),effect,3+i)==0,"new link cannot replay old effect");
  }
  check(b.pending(6).size()==12,"unserved parents remain pending");
  // Expiry and parent closure free a slot without reviving old requests.
  var c=new SettlementCommitments();var a=c.assign(id(1),parent,0).orElseThrow();var p=c.assign(id(2),parent,0).orElseThrow();
  c.request(a.actor(),supply.key(),1,5);c.request(p.actor(),supply.key(),1,100);
  h=c.assign(id(16),supply,2).orElseThrow();check(c.claimSupport(h,2).size()==1,"initial link");
  check(c.claimSupport(h,5).get(0).parent().equals(p.id()),"expired link releases capacity");
  c.close(p.actor(),p.id(),SettlementCommitments.State.REVOKED,"revoked");
  check(c.claimSupport(h,6).isEmpty(),"no resurrected request");
 }
 private static void facilityCapacity(){
  var b=new SettlementCommitments();var facility=new Goal(Purpose.FACILITY,"table",1,90,false,1);
  for(int i=1;i<=20;i++){var p=b.assign(id(i),parent,0).orElseThrow();b.request(p.actor(),facility.key(),1,100);}
  var h=b.assign(id(30),facility,2).orElseThrow();
  check(b.claimSupport(h,2).size()==16,"shared facility permits fanout");
  check(b.claimSupport(h,2).isEmpty()&&b.pending(2).size()==4,"facility total capacity not per-call");
  var e=id(200);h=b.observe(h.actor(),h.id(),e,true,1,"confirmed simulated facility").orElseThrow();
  check(b.publishSupport(h.actor(),h.id(),e,3)==16,"shared effect may benefit all linked parents");
  check(b.claimSupport(h,3).size()==4,"later links retain existing effect boundary");
  check(b.publishSupport(h.actor(),h.id(),e,3)==0,"old shared effect cannot be replayed");
 }
 private static void demandLifetime(){
  for(int deposited=0;deposited<=3;deposited++){
   var b=new MaterialDemandBoard();var m=id(1);var r=id(2);var d=id(3);var store=id(4);
   var n=new MaterialDemandBoard.Need(m,r,store,"iron","minerals",3,1,100);
   check(b.request(n),"request");
   if(deposited>0)check(b.deposited(m,d,store,"iron","minerals",deposited,deposited,2,x->true)==deposited,"confirmed deposit");
   check(!b.canRequest(m),"original slot occupied");
   check(b.received(m,r,id(20),store,"iron",1,1,3,x->false)==0,"revoked demand receipt rejected even without prior prune");
   check(b.canRequest(m)&&b.active(3,x->true).isEmpty(),"invalid demand fully released");
   check(b.received(m,r,id(21),store,"iron",1,1,4,x->true)==0,"old receipt not revived");
   // A fresh demand is still bounded by the original four-round limit.
   for(int round=2;round<=4;round++){
    var next=new MaterialDemandBoard.Need(m,r,store,"wood","materials",1,5,100);
    check(b.request(next),"replacement round");
    check(b.active(6,x->false).isEmpty(),"prune invalid replacement");
   }
   check(!b.canRequest(m),"invalidation does not reset round budget");
  }
 }
}
