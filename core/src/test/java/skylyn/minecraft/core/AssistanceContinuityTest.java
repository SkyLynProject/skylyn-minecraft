package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.SettlementCommitments.State.*;

/** A helper's pause releases its assignment, not a live parent's outstanding need. */
public final class AssistanceContinuityTest {
 private static final Goal PARENT=new Goal(Purpose.EQUIP,"pick",1,100,false,16);
 private static final Goal HELP=new Goal(Purpose.FACILITY,"table",1,100,false,1);
 private static UUID actor(int i){return new UUID(0,i);}
 public static void main(String[] args){
  var b=new SettlementCommitments();
  var parents=new ArrayList<SettlementCommitments.Mission>();
  for(int i=1;i<=15;i++){
   var p=b.assign(actor(i),PARENT,1).orElseThrow();parents.add(p);
   assert b.request(p.actor(),HELP.key(),2,i==15?20:100);
  }
  var helper=b.assign(actor(16),HELP,2).orElseThrow();
  var requests=b.pending(2);
  assert b.claimSupport(helper,3).size()==15;
  assert b.pending(3).isEmpty();
  // One parent closes while the helper is still assigned.
  var gone=parents.get(0);
  b.close(gone.actor(),gone.id(),REVOKED,"lease lost").orElseThrow();
  assert b.close(helper.actor(),helper.id(),PAUSED,"blocked").isPresent();
  assert b.current(helper.actor()).isEmpty();
  assert b.takeSupport(parents.get(1).actor(),parents.get(1).id(),10).isEmpty();
  // Exactly the still-live outstanding requests, preserving the original identity and expiry.
  assert b.pending(10).size()==14 : "pausing a helper must not erase live parent requests";
  assert new HashSet<>(b.pending(10)).equals(new HashSet<>(requests.subList(1,15)));
  assert b.pending(20).size()==13;
  assert !b.supporting(parents.get(1).id(),20);
  assert b.requested(HELP,20);
  assert b.observe(helper.actor(),helper.id(),actor(100),true,1,"late effect").isEmpty();
  assert b.publishSupport(helper.actor(),helper.id(),actor(100),20)==0;
  // No automatic assignment; an independently assigned authorized helper can claim.
  var next=b.assign(actor(16),HELP,21).orElseThrow();
  assert !next.id().equals(helper.id());
  assert b.claimSupport(next,21).size()==13;
  var effect=actor(101);
  assert b.observe(next.actor(),next.id(),effect,true,1,"simulated confirmed placement").isPresent();
  assert b.publishSupport(next.actor(),next.id(),effect,22)==13;
  assert b.publishSupport(next.actor(),next.id(),effect,22)==0;
  b.close(next.actor(),next.id(),ACCEPTED,"effect").orElseThrow();
  for(int i=1;i<14;i++){
   var p=parents.get(i);
   var receipt=b.takeSupport(p.actor(),p.id(),23).orElseThrow();
   assert receipt.helper().equals(next.id())&&receipt.effect().equals(effect)&&receipt.expires()==100;
   assert b.takeSupport(p.actor(),p.id(),23).isEmpty();
   assert b.current(p.actor()).orElseThrow().progress()==0;
  }
  assert b.takeSupport(gone.actor(),gone.id(),23).isEmpty();
  assert b.takeSupport(parents.get(14).actor(),parents.get(14).id(),23).isEmpty();
  // Repeated pauses never renew the deadline; explicit helper revocation does not requeue.
  var c=new SettlementCommitments();
  var p=c.assign(actor(1),PARENT,1).orElseThrow();
  assert c.request(p.actor(),HELP.key(),2,30);
  for(int t:new int[]{3,29}){
   var h=c.assign(actor(2),HELP,t).orElseThrow();
   assert c.claimSupport(h,t).size()==1;
   c.close(h.actor(),h.id(),PAUSED,"blocked").orElseThrow();
   assert c.pending(t).get(0).expires()==30;
  }
  assert c.pending(30).isEmpty();
  assert c.request(p.actor(),HELP.key(),31,50);
  var h=c.assign(actor(2),HELP,31).orElseThrow();
  assert c.claimSupport(h,32).size()==1;
  c.close(h.actor(),h.id(),REVOKED,"player lease revoked").orElseThrow();
  assert c.pending(33).isEmpty()&&!c.supporting(p.id(),33);
  // A closed parent cannot be resurrected by a late helper pause, even after reassignment.
  assert c.request(p.actor(),HELP.key(),34,60);
  h=c.assign(actor(2),HELP,34).orElseThrow();
  assert c.claimSupport(h,35).size()==1;
  c.close(p.actor(),p.id(),PAUSED,"parent blocked").orElseThrow();
  var replacement=c.assign(p.actor(),PARENT,36).orElseThrow();
  c.close(h.actor(),h.id(),PAUSED,"blocked").orElseThrow();
  assert c.pending(37).isEmpty()&&!c.supporting(replacement.id(),37);
  System.out.println("PASS: paused helper reopens only live requests, original expiry, no duplicate credit, no implicit assignment or resurrection");
 }
}
