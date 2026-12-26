package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.*;
/** One-shot operator diagnostic, not autonomous delegation. */
final class ObservationExecution {
 static final String REJECTED="REJECTED";
 /** Generic receipt for actor-shape/level rejection; no entity or dimension detail is exposed. */
 static String earlyRejectionReceipt(Object entity,ServerLevel sourceLevel){
  return !(entity instanceof SkyLynMod.Actor actor)||actor.level()!=sourceLevel?REJECTED:null;
 }
 static String run(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,boolean operator){
  if(!operator||actor.level()!=level||!actor.isAlive())return REJECTED;
  long now=level.getGameTime();
  var scope=new Knowledge.Scope("diagnostic",level.dimension().location().toString(),actor.getUUID(),0);
  String target=scope.world()+":"+pos.getX()+","+pos.getY()+","+pos.getZ();
  var reg=new DecisionRegister();
  var d=new StrategicDecision(UUID.randomUUID(),1,scope,"inspect visible block",target,Map.of(),Set.of("observed:"+target),"observe",Set.of(),Map.of(),Map.of(),0,Map.of(),now,StrategicDecision.Acceptance.CURRENT_STATE);
  reg.submit(d);var ledger=new CommitmentLedger(reg);var task=UUID.randomUUID();
  if(!ledger.commit(task,d,Set.of(),Set.of(actor.getUUID()),scope,now)||!ledger.activate(task,scope,now))return "TASK_REJECTED";
  var runtime=new IntentRuntime(ledger,reg);
  var intent=new IntentRuntime.Intent(UUID.randomUUID(),task,1,actor.getUUID(),1,"inspect",Set.of("observe"),Set.of(target),now);
  if(!runtime.install(intent,scope,now))return "INTENT_REJECTED";
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),intent,IntentRuntime.Mode.PRIMARY,"observe",target);
  class Adapter implements IntentRuntime.Host{
   Optional<ObservationFrame> frame=Optional.empty();
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var m=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean exact=cmd.equals(request);
    boolean alive=actor.isAlive()&&actor.level()==level&&level.getGameTime()==now;
    // This diagnostic reads public block identity/tags only, never block entity contents.
    boolean visible=alive&&WorldObservation.capture(actor,pos).isPresent();
    m.put(AdmissionPolicy.Check.RULE, state(exact&&visible));
    m.put(AdmissionPolicy.Check.AUTHORITY,state(operator&&exact));
    m.put(AdmissionPolicy.Check.ACTOR,state(alive));
    m.put(AdmissionPolicy.Check.TASK,state(ledger.get(task).map(t->t.status()==CommitmentLedger.Status.ACTIVE&&t.generation()==1).orElse(false)&&reg.current(d,scope,now)));
    m.put(AdmissionPolicy.Check.INTENT,state(exact&&runtime.current(actor.getUUID(),scope,now).filter(intent::equals).isPresent()));
    m.put(AdmissionPolicy.Check.RESOURCE,state(exact)); // no resource consumption
    m.put(AdmissionPolicy.Check.AFFECTED_OBJECTS,state(exact&&visible)); // read-only public state
    m.put(AdmissionPolicy.Check.OBSERVATION,state(visible));
    m.put(AdmissionPolicy.Check.PRECONDITIONS,state(visible));
    return m;
   }
   public boolean submit(IntentRuntime.Command request){
    if(!cmd.equals(request)||level.getGameTime()!=now)return false;
    frame=WorldObservation.capture(actor,pos);return frame.isPresent();
   }
  }
  var adapter=new Adapter();var receipt=runtime.execute(cmd,scope,now,adapter);
  if(receipt.outcome()!=IntentRuntime.Outcome.SUBMITTED||adapter.frame.isEmpty())return receipt.toString();
  var frame=adapter.frame.get();
  if(!frame.applicable(scope,now,0))return "SUBMITTED; STALE_OBSERVATION";
  var q=new Knowledge.Query(UUID.randomUUID(),scope,"inspect "+target,now);
  var evidence=new Knowledge.Evidence("native-visible-block",Knowledge.Kind.OBSERVATION,frame.toString(),now);
  var observation=new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new CommitmentLedger.AcceptanceObservation(task,1,target,new ConditionSolver.State(Map.of(),Set.of("observed:"+target)))),List.of(evidence),List.of(),true,now);
  boolean accepted=ledger.accept(task,1,observation,scope,now);
  return receipt.outcome()+"; observation="+frame+"; taskAccepted="+accepted;
 }
 /** Only a completed observation/task acceptance is a positive command result. */
 static int commandResult(String result){
  if(result==null||result.indexOf('\n')>=0||result.indexOf('\r')>=0)return 0;
  String head="SUBMITTED; observation=ObservationFrame[scope=Scope[";
  String tail="]; taskAccepted=true";
  if(!result.startsWith(head)||!result.endsWith(tail))return 0;
  String frame=result.substring(head.length(),result.length()-tail.length());
  return !frame.isEmpty()&&frame.contains("], tick=")&&frame.contains(", cells=[")
   &&frame.contains(", truncated=")&&!frame.contains("taskAccepted=")?1:0;
 }
 private static AdmissionPolicy.State state(boolean b){return b?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED;}
}
