package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.ProjectCoordinationSmoke.*;

public final class ProjectRecoverySmoke {
 static ProjectControlPlane.RecoveryEvidence recovery(ProjectControlPlane cp,UUID id,boolean verified){
  var map=new EnumMap<ProjectControlPlane.RecoveryCheck,AdmissionPolicy.State>(ProjectControlPlane.RecoveryCheck.class);
  if(verified)for(var c:ProjectControlPlane.RecoveryCheck.values())map.put(c,AdmissionPolicy.State.VERIFIED);
  return new ProjectControlPlane.RecoveryEvidence(id,cp.ledger().get(id).orElseThrow().revision(),map);
 }
 public static void main(String[] args){
  var cp=new ProjectControlPlane(new ProjectLedger());var id=UUID.randomUUID();var actor=UUID.randomUUID();
  cp.create(id,ProjectLedger.ProjectType.MINING,"home","mine-A",Map.of("log",2L),"WORK",1,0);
  cp.start(id,1);var p=cp.bindWorker(id,actor,2);var plan=plan(cp,p,actor,3);cp.submitPlan(plan);
  p=effect(cp,plan,4);
  cp.ledger().addTerrainDebt(id,"support:2,64,3");
  cp.ledger().addUnresolvedDrop(id,"drop:uuid");
  var d=new ProjectDirective(UUID.randomUUID(),id,ProjectDirective.Type.CONSTRAINT,"retain support until safe",1,5,100);
  cp.issueDirective(d);
  var host=new ProjectControlPlane.Host(){
   public Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction a,ProjectPlan plan,List<ProjectDirective> directives){return ProjectCoordinationSmoke.checks();}
   public boolean submit(ProjectAction a){throw new IllegalStateException("submission result unknown");}
  };
  var pending=cp.submitAction(action(plan,6),6,host);
  check(pending.outcome()==ProjectActionReceipt.Outcome.UNCONFIRMED);
  var restored=ProjectControlPlane.recover(cp.checkpoint());
  check(restored.delegation(actor).isEmpty()&&restored.plan(actor).isEmpty());
  check(restored.pendingActions().equals(List.of(pending))&&restored.settlements().size()==1);
  var before=restored.ledger().get(id).orElseThrow();
  check(before.state()==ProjectLedger.State.PAUSED&&before.observedOutput().get("log")==1L);
  check(before.terrainDebts().size()==1&&before.unresolvedDrops().size()==1);
  check(restored.directives(id,7).equals(List.of(d)));
  fails(()->restored.start(id,7));fails(()->restored.resume(id,7));
  fails(()->restored.reconcileRecovered(recovery(restored,id,true)));
  check(restored.observeAction(pending,ProjectControlPlane.Observation.UNKNOWN,Map.of(),8).isEmpty());
  fails(()->restored.reconcileRecovered(recovery(restored,id,true)));
  check(!restored.observeAction(pending,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),9).orElseThrow().credited());
  fails(()->restored.reconcileRecovered(recovery(restored,id,false)));
  var stale=recovery(restored,id,true);
  restored.ledger().addTerrainDebt(id,"support:additional");
  fails(()->restored.reconcileRecovered(stale));
  restored.ledger().resolveTerrainDebt(id,"support:additional");
  restored.reconcileRecovered(recovery(restored,id,true));restored.resume(id,10);
  p=restored.bindWorker(id,actor,11);var fresh=plan(restored,p,actor,12);restored.submitPlan(fresh);
  fails(()->restored.submitPlan(plan));
  fails(()->restored.submitAction(pending.action(),13,host));
  check(p.observedOutput().get("log")==1L&&p.terrainDebts().size()==1);
  // Old observations are retained and not re-credited by recovery.
  var again=ProjectControlPlane.recover(restored.checkpoint());
  check(again.settlements().size()==2&&again.pendingActions().isEmpty());
  fails(()->again.observeAction(pending,ProjectControlPlane.Observation.CONFIRMED_EFFECT,Map.of("log",1L),15));
  check(again.ledger().get(id).orElseThrow().observedOutput().get("log")==1L);
  System.out.println("ProjectRecoverySmoke OK: checkpoint, holds, observations, fresh revalidation, no replay");
 }
}
