package skylyn.minecraft.host;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import skylyn.minecraft.core.*;
/** Restricted legacy mining completion bridge. Not general autonomous break permission. */
final class MiningExecution {
 static String run(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,BlockState original,BooleanSupplier legacyValid,BooleanSupplier mutation){
  long now=level.getGameTime();
  var scope=new Knowledge.Scope("legacy-mining",level.dimension().location().toString(),actor.getUUID(),0);
  String target=scope.world()+":"+pos.asLong();
  String goal="air:"+target;
  var reg=new DecisionRegister();
  var d=new StrategicDecision(UUID.randomUUID(),1,scope,"remove explicitly granted block",target,Map.of(),Set.of(goal),"break",Set.of(),Map.of(),Map.of(),0,Map.of(),now,StrategicDecision.Acceptance.CURRENT_STATE);
  reg.submit(d);var ledger=new CommitmentLedger(reg);var task=UUID.randomUUID();
  if(!ledger.commit(task,d,Set.of(target),Set.of(actor.getUUID()),scope,now)||!ledger.activate(task,scope,now))return "TASK_REJECTED";
  var rt=new IntentRuntime(ledger,reg);
  var i=new IntentRuntime.Intent(UUID.randomUUID(),task,1,actor.getUUID(),1,"remove block",Set.of("break"),Set.of(target),now);
  if(!rt.install(i,scope,now))return "INTENT_REJECTED";
  var cmd=new IntentRuntime.Command(UUID.randomUUID(),i,IntentRuntime.Mode.PRIMARY,"break",target);
  var receipt=rt.execute(cmd,scope,now,new IntentRuntime.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(IntentRuntime.Command request){
    var m=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
    boolean exact=cmd.equals(request),valid=exact&&legacyValid.getAsBoolean();
    m.put(AdmissionPolicy.Check.RULE,state(valid&&level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)));
    m.put(AdmissionPolicy.Check.AUTHORITY,state(valid&&MiningAuthority.allowed(actor,level,pos)));
    m.put(AdmissionPolicy.Check.ACTOR,state(valid&&actor.isAlive()&&actor.level()==level));
    m.put(AdmissionPolicy.Check.TASK,state(reg.current(d,scope,now)&&ledger.get(task).map(t->t.status()==CommitmentLedger.Status.ACTIVE).orElse(false)));
    m.put(AdmissionPolicy.Check.INTENT,state(exact&&rt.current(actor.getUUID(),scope,now).filter(i::equals).isPresent()));
    m.put(AdmissionPolicy.Check.RESOURCE,state(valid));
    m.put(AdmissionPolicy.Check.AFFECTED_OBJECTS,state(valid&&!HumanProtection.protectedAt(level,pos)));
    m.put(AdmissionPolicy.Check.OBSERVATION,state(valid&&level.getBlockState(pos).equals(original)));
    m.put(AdmissionPolicy.Check.PRECONDITIONS,state(valid));
    return m;
   }
   public boolean submit(IntentRuntime.Command request){return cmd.equals(request)&&legacyValid.getAsBoolean()&&mutation.getAsBoolean();}
  });
  if(receipt.outcome()!=IntentRuntime.Outcome.SUBMITTED)return receipt.outcome()+"_EFFECT_UNVERIFIED";
  if(!level.hasChunkAt(pos)||!level.getBlockState(pos).isAir())return "SUBMITTED_BLOCK_REMOVAL_UNCONFIRMED";
  var q=new Knowledge.Query(UUID.randomUUID(),scope,"verify removal "+target,now);
  var evidence=new Knowledge.Evidence("native-post-state",Knowledge.Kind.OBSERVATION,"target is air after submission",now);
  var obs=new Knowledge.Result<>(q,Knowledge.Kind.OBSERVATION,Knowledge.Status.CONFIRMED,Optional.of(new CommitmentLedger.AcceptanceObservation(task,1,target,new ConditionSolver.State(Map.of(),Set.of(goal)))),List.of(evidence),List.of(),true,now);
  return ledger.accept(task,1,obs,scope,now)?"BLOCK_REMOVED_LOOT_UNVERIFIED":"BLOCK_REMOVED_ACCEPTANCE_UNCONFIRMED";
 }
 private static AdmissionPolicy.State state(boolean b){return b?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED;}
}
