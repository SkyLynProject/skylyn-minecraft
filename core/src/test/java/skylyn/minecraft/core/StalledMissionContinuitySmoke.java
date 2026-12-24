package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.IdleWorkAdvisor.*;
/** Exercise the exact existing advisor and mission ledger used by SettlementSession.
 * Model-side counterexample; native movement/production and the integrated Host
 * decision path require separate real-host verification. */
public final class StalledMissionContinuitySmoke {
 public static void main(String[] args){
  var book=new SettlementCommitments();
  var supply=new Goal(Purpose.SUPPLY,"materials",4,72,false,16,64);
  var help=new Goal(Purpose.FACILITY,"table",1,105,false,1);
  var actors=new ArrayList<UUID>();
  for(int i=0;i<16;i++)actors.add(new UUID(0,i+1));
  for(int i=0;i<15;i++)book.assign(actors.get(i),supply,1).orElseThrow();
  var helper=book.assign(actors.get(15),help,1).orElseThrow();
  var parent=book.current(actors.get(0)).orElseThrow();
  assert book.request(parent.actor(),help.key(),2,602);
  assert book.claimSupport(helper,2).size()==1;
  // Old policy releases at five empty probes, even without an alternative.
  for(int i=0;i<15;i++){
   var m=book.current(actors.get(i)).orElseThrow();
   for(int checks=1;checks<=20;checks++){
    var a=reconcile(checks,checks*10,i==0,false,false,false);
    assert a!=Action.RELEASE : "empty probe is not a replacement: "+m.id();
   }
   assert book.current(m.actor()).orElseThrow().id().equals(m.id());
  }
  assert book.supporting(parent.id(),202);
  var receipt=new UUID(1,1);
  assert book.observe(helper.actor(),helper.id(),receipt,true,1,"simulated confirmed effect").isPresent();
  assert book.publishSupport(helper.actor(),helper.id(),receipt,205)==1;
  assert book.takeSupport(parent.actor(),parent.id(),206).orElseThrow().effect().equals(receipt);
  assert book.observe(parent.actor(),parent.id(),new UUID(1,2),true,2,"simulated confirmed effect").orElseThrow().progress()==2;
  // Existing legitimate release, paid native output and real revocation remain.
  assert reconcile(2,20,false,false,false,true)==Action.RELEASE;
  assert reconcile(20,600,false,false,true,true)==Action.WAIT;
  assert book.close(parent.actor(),parent.id(),SettlementCommitments.State.REVOKED,"player").isPresent();
  assert book.observe(parent.actor(),parent.id(),new UUID(1,3),true,2,"late").isEmpty();
  System.out.println("PASS: empty probes preserve mission and real ledger relationships; replacement and revocation remain distinct");
 }
}
