package skylyn.minecraft.core;
import java.util.*;
public class IntentRuntimeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var s=new Knowledge.Scope("r","w",UUID.randomUUID(),1);
  var d=new StrategicDecision(UUID.randomUUID(),1,s,"supply","actor",Map.of("food",2),Set.of(),"produce",Set.of(),Map.of(),Map.of(),1,Map.of(),100,StrategicDecision.Acceptance.CURRENT_STATE);
  var reg=new DecisionRegister();reg.submit(d);var l=new CommitmentLedger(reg);var task=UUID.randomUUID();var actor=UUID.randomUUID();
  check(l.commit(task,d,Set.of(),Set.of(actor),s,1)&&l.activate(task,s,1));
  var rt=new IntentRuntime(l,reg);
  var i=new IntentRuntime.Intent(UUID.randomUUID(),task,1,actor,1,"approach",Set.of("move"),Set.of("site"),90);
  check(rt.install(i,s,1)&&!rt.install(i,s,1));
  var e=new IntentRuntime.Intent(UUID.randomUUID(),task,1,actor,2,"evade",Set.of("move"),Set.of("site"),10);
  check(rt.evade(e,s,2)&&rt.current(actor,s,2).orElseThrow().equals(e));
  check(rt.current(actor,s,11).orElseThrow().equals(i));rt.finishEvasion(actor);
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,"move","site");
  class H implements IntentRuntime.Host{
   boolean allowed=false;int calls=0;
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command c){var m=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);if(allowed)for(var k:AdmissionPolicy.Check.values())m.put(k,AdmissionPolicy.State.VERIFIED);return m;}
   public boolean submit(IntentRuntime.Command c){calls++;return true;}
  }
  var h=new H();check(rt.execute(cmd,s,12,h).outcome()==IntentRuntime.Outcome.REJECTED&&h.calls==0);
  h.allowed=true;check(rt.execute(cmd,s,12,h).outcome()==IntentRuntime.Outcome.SUBMITTED&&h.calls==1);
  check(rt.execute(cmd,s,12,h).outcome()==IntentRuntime.Outcome.STALE&&h.calls==1);
  check(l.get(task).orElseThrow().status()==CommitmentLedger.Status.ACTIVE);
  check(l.get(task).orElseThrow().progress().isEmpty());
  var reject=new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command c){return h.checks(c);}
   public boolean submit(IntentRuntime.Command c){return false;}
  };
  check(rt.execute(new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,"move","site"),s,12,reject).outcome()==IntentRuntime.Outcome.NATIVE_REJECTED);
  var uncertain=new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command c){return h.checks(c);}
   public boolean submit(IntentRuntime.Command c){throw new IllegalStateException("unknown effect");}
  };
  check(rt.execute(new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,"move","site"),s,12,uncertain).outcome()==IntentRuntime.Outcome.UNCONFIRMED);
  check(l.get(task).orElseThrow().progress().isEmpty());
  reg.revoke(d.id());check(rt.current(actor,s,13).isEmpty());
  check(rt.execute(new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,"move","site"),s,13,h).outcome()==IntentRuntime.Outcome.STALE);
  System.out.println("IntentRuntimeSmoke OK");
 }
}
