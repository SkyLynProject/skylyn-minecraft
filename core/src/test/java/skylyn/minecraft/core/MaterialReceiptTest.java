package skylyn.minecraft.core;
import java.util.*;
/** Actual debit/credit observations only; no warehouse mutation or mission acceptance. */
public final class MaterialReceiptTest {
 private static UUID id(int n){return new UUID(0,n);}
 private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 public static void main(String[] args){
  int combinations=0;
  var m=id(1);var r=id(2);var donor=id(3);var store=id(4);
  for(int requested=1;requested<=16;requested++)for(int deposited=1;deposited<=requested;deposited++)for(int received=0;received<deposited;received++){
   var b=new MaterialDemandBoard();var n=new MaterialDemandBoard.Need(m,r,store,"stone","minerals",requested,10,210);
   check(b.request(n),"request");check(b.receipt(m,r,10,x->true).isEmpty(),"no physical deposit");
   check(b.deposited(m,donor,store,"stone","minerals",deposited,deposited,11,x->true)==deposited,"deposit");
   if(received>0)check(b.received(m,r,id(5),store,"stone",received,received,12,x->true)==received,"receipt");
   var ready=b.receipt(m,r,13,x->true).orElseThrow();
   check(ready.outstanding()==deposited-received,"actual outstanding");
   check(b.waiting(m,13,x->true)==(deposited<requested),"donor and receiver states separate");
   check(b.receipt(m,donor,13,x->true).isEmpty()&&b.receipt(m,r,211,x->true).isEmpty()&&b.receipt(m,r,13,x->false).isEmpty(),"identity, expiry, authority");
   for(int held=0;held<=16;held++)for(int available=0;available<=16;available++){
    check(ready.quantity(held,requested,available)==Math.min(deposited-received,Math.min(available,Math.max(0,requested-held))),"bounded pickup");combinations++;
   }
   check(b.received(m,r,id(6),store,"stone",deposited-received,deposited-received,14,x->true)==deposited-received,"remaining receipt");
   check(b.receipt(m,r,15,x->true).isEmpty(),"no pending physical receipt");
   check(b.canRequest(m)==(deposited==requested),"complete round only");
  }
  var b=new MaterialDemandBoard();var n=new MaterialDemandBoard.Need(m,r,store,"stone","minerals",1,10,210);
  check(b.request(n),"round one");b.deposited(m,donor,store,"stone","minerals",1,1,10,x->true);
  var old=b.receipt(m,r,10,x->true).orElseThrow();b.received(m,r,id(7),store,"stone",1,1,10,x->true);
  check(b.request(n),"identical request in new round");b.deposited(m,donor,store,"stone","minerals",1,1,10,x->true);
  check(!old.sameRequest(b.receipt(m,r,10,x->true).orElseThrow()),"stale round cannot bind new pickup");
  check(b.received(m,r,id(7),store,"stone",1,1,10,x->true)==0,"effect replay blocked");
  b.close(m);check(b.receipt(m,r,10,x->true).isEmpty(),"close clears receipt");
  var cap=new MaterialDemandBoard();for(int i=10;i<26;i++){
   var q=new MaterialDemandBoard.Need(id(i),id(i+30),store,"stone","minerals",1,1,210);
   check(cap.request(q),"capacity");cap.deposited(q.mission(),donor,store,"stone","minerals",1,1,2,x->true);
  }
  check(!cap.canRequest(id(99)),"awaiting receipt counts toward board limit");cap.active(211,x->true);check(cap.canRequest(id(99)),"expiry releases capacity");
  System.out.println("PASS: "+combinations+" quantity combinations; exact pending receipt, round identity, effect replay, expiry, board capacity");
 }
}
