package skylyn.minecraft.core;

import java.util.*;

/**
 * L2 project coordination boundary.
 *
 * L2 owns project lifecycle, explicit directives and cross-worker events. L3
 * owns local plans; the control plane only validates that a plan belongs to
 * the current project phase and worker lease.
 */
public final class ProjectControlPlane {
 private final ProjectLedger ledger;
 private final Map<UUID,ProjectDirective> directives=new LinkedHashMap<>();
 private final Map<UUID,ProjectPlan> plansByActor=new HashMap<>();
 private final Map<UUID,ProjectActionPermit> permits=new HashMap<>();
 private final List<ProjectEvent> events=new ArrayList<>();
 private long nextSequence=1;

 public ProjectControlPlane(ProjectLedger ledger){this.ledger=Objects.requireNonNull(ledger);}
 public ProjectLedger ledger(){return ledger;}
 public List<ProjectEvent> eventsAfter(long sequence){return events.stream().filter(e->e.sequence()>sequence).toList();}
 public Optional<ProjectPlan> plan(UUID actor){return Optional.ofNullable(plansByActor.get(actor));}
 public List<ProjectDirective> directives(UUID projectId,long now){return directives.values().stream()
   .filter(d->d.projectId().equals(projectId)&&d.activeAt(now)).sorted(Comparator.comparingInt(ProjectDirective::priority).reversed()).toList();}

 public ProjectLedger.Project create(UUID id,ProjectLedger.ProjectType type,String team,String site,Map<String,Long> output,
                                     String phase,int capacity,long tick){
  var p=ledger.create(id,type,team,site,output,phase,capacity,tick);emit(ProjectEvent.Kind.PROJECT_CREATED,p,null,Map.of(),"project created",tick);return p;
 }
 public ProjectLedger.Project start(UUID projectId,long tick){var p=ledger.start(projectId);emit(ProjectEvent.Kind.PROJECT_STARTED,p,null,Map.of(),"project started",tick);return p;}
 public ProjectLedger.Project resume(UUID projectId,long tick){var p=ledger.resume(projectId);emit(ProjectEvent.Kind.PROJECT_RESUMED,p,null,Map.of(),"project resumed",tick);return p;}

 /** L2 assigns a project lease; L2 does not choose the local route or action. */
 public ProjectLedger.Project bindWorker(UUID projectId,UUID actor,long tick){
  var p=ledger.bindWorker(projectId,actor);emit(ProjectEvent.Kind.WORKER_BOUND,p,actor,Map.of(),"worker lease bound",tick);return p;
 }
 public ProjectLedger.Project releaseWorker(UUID projectId,UUID actor,long tick){
  var p=ledger.releaseWorker(projectId,actor);plansByActor.remove(actor);revokeActorPermits(actor);
  emit(ProjectEvent.Kind.WORKER_RELEASED,p,actor,Map.of(),"worker lease released",tick);return p;
 }

 /** L3 submits its own plan; a plan cannot silently cross a phase or lease generation. */
 public ProjectPlan submitPlan(ProjectPlan plan){
  Objects.requireNonNull(plan);var p=require(plan.projectId());
  if(p.state()!=ProjectLedger.State.ACTIVE||!p.workers().contains(plan.actor())||p.generation()!=plan.projectGeneration()||!p.phase().equals(plan.phase()))
   throw new IllegalStateException("plan is outside current project lease");
  var previous=plansByActor.get(plan.actor());
  if(previous!=null&&!previous.projectId().equals(plan.projectId()))throw new IllegalStateException("actor owns another plan");
  plansByActor.put(plan.actor(),plan);revokeActorPermits(plan.actor());
  emit(ProjectEvent.Kind.PLAN_SUBMITTED,p,plan.actor(),Map.of(),"L3 plan submitted",plan.createdAt());return plan;
 }

 /** L3 proposes one action; L2/L4 only receive a short-lived permit if it matches the current plan. */
 public ProjectActionPermit authorizeAction(ProjectAction action,long now,long leaseTicks){
  Objects.requireNonNull(action);if(now<0||leaseTicks<1||action.createdAt()>now)
   throw new IllegalArgumentException("invalid action authorization time");
  var plan=requirePlan(action.actor());var p=require(plan.projectId());
  if(!plan.id().equals(action.planId())||!plan.projectId().equals(action.projectId())||
     !plan.actor().equals(action.actor())||plan.projectGeneration()!=action.projectGeneration()||
     !plan.phase().equals(action.phase())||p.state()!=ProjectLedger.State.ACTIVE||
     !p.workers().contains(action.actor())||!plan.allowedActions().contains(action.kind()))
   throw new IllegalStateException("action is outside current L3 plan");
  var expires=Math.addExact(now,leaseTicks);var permit=new ProjectActionPermit(UUID.randomUUID(),action,now,expires);
  permits.put(permit.id(),permit);
  emit(ProjectEvent.Kind.ACTION_AUTHORIZED,p,action.actor(),Map.of(),"L4 action authorized: "+action.kind(),now);
  return permit;
 }

 /** L4 reports the observed world effect. The permit is consumed exactly once. */
 public ProjectLedger.Project completeAction(ProjectActionPermit permit,Map<String,Long> observedDelta,long tick){
  Objects.requireNonNull(permit);var current=permits.get(permit.id());
  if(current==null||!current.equals(permit))throw new IllegalStateException("unknown or consumed action permit");
  if(!current.activeAt(tick)){permits.remove(permit.id());throw new IllegalStateException("expired action permit");}
  permits.remove(permit.id());var action=current.action();
  var p=reportProgress(action.actor(),action.id(),observedDelta,tick);
  emit(ProjectEvent.Kind.ACTION_EFFECT_RECORDED,p,action.actor(),observedDelta,"L4 action effect recorded: "+action.kind(),tick);
  return p;
 }

 /** L2 can explicitly constrain L3, but the value remains a constraint, not an action script. */
 public ProjectDirective issueDirective(ProjectDirective directive){
  Objects.requireNonNull(directive);var p=require(directive.projectId());directives.put(directive.id(),directive);
  emit(ProjectEvent.Kind.DIRECTIVE_ISSUED,p,null,Map.of(),"directive "+directive.type()+": "+directive.value(),directive.issuedAt());return directive;
 }

 /** L3 reports observed output through its current local plan. */
 public ProjectLedger.Project reportProgress(UUID actor,UUID effectId,Map<String,Long> delta,long tick){
  var plan=requirePlan(actor);var p=require(plan.projectId());
  var next=ledger.recordEffect(p.id(),plan.projectGeneration(),actor,effectId,delta,tick);
  emit(ProjectEvent.Kind.PROGRESS,next,actor,delta,"observed project output",tick);return next;
 }
 public ProjectLedger.Project advancePhase(UUID actor,String nextPhase,long tick){
  var plan=requirePlan(actor);var p=require(plan.projectId());var next=ledger.advancePhase(p.id(),plan.projectGeneration(),nextPhase);
  plansByActor.entrySet().removeIf(e->e.getValue().projectId().equals(p.id()));revokeProjectPermits(p.id());
  emit(ProjectEvent.Kind.PHASE_CHANGED,next,actor,Map.of(),"phase advanced to "+nextPhase,tick);return next;
 }
 public ProjectLedger.Project reportBlocked(UUID actor,String reason,long tick){return reportState(actor,reason,tick,ProjectEvent.Kind.BLOCKED,true);}
 public ProjectLedger.Project requestSupport(UUID actor,String reason,long tick){return reportState(actor,reason,tick,ProjectEvent.Kind.SUPPORT_REQUESTED,true);}

 public ProjectLedger.Project beginVerify(UUID projectId,long tick){
  var p=ledger.beginVerify(projectId);plansByActor.entrySet().removeIf(e->e.getValue().projectId().equals(projectId));revokeProjectPermits(projectId);
  emit(ProjectEvent.Kind.VERIFYING,p,null,Map.of(),"project entered verification",tick);return p;
 }
 public ProjectLedger.Project accept(UUID projectId,long tick){var p=ledger.accept(projectId);emit(ProjectEvent.Kind.COMPLETED,p,null,Map.of(),"project accepted",tick);return p;}

 private ProjectLedger.Project reportState(UUID actor,String reason,long tick,ProjectEvent.Kind kind,boolean release){
  var plan=requirePlan(actor);var p=release? (kind==ProjectEvent.Kind.BLOCKED?ledger.block(plan.projectId(),reason):ledger.requestSupport(plan.projectId(),reason)) : require(plan.projectId());
  plansByActor.entrySet().removeIf(e->e.getValue().projectId().equals(p.id()));revokeProjectPermits(p.id());
  emit(kind,p,actor,Map.of(),reason,tick);return p;
 }
 private ProjectPlan requirePlan(UUID actor){var plan=plansByActor.get(actor);if(plan==null)throw new IllegalStateException("L3 has no local plan");return plan;}
 private ProjectLedger.Project require(UUID id){return ledger.get(id).orElseThrow(()->new IllegalArgumentException("unknown project"));}
 private void revokeActorPermits(UUID actor){permits.entrySet().removeIf(e->e.getValue().action().actor().equals(actor));}
 private void revokeProjectPermits(UUID projectId){permits.entrySet().removeIf(e->e.getValue().action().projectId().equals(projectId));}
 private void emit(ProjectEvent.Kind kind,ProjectLedger.Project p,UUID actor,Map<String,Long> delta,String message,long tick){
  events.add(new ProjectEvent(nextSequence++,kind,p.id(),actor,p.phase(),delta,message,tick));
 }
}
