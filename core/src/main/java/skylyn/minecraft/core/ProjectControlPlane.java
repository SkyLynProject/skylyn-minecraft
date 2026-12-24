package skylyn.minecraft.core;

import java.util.*;

/**
 * Single owner thread. L2 owns allocations/lifecycle; L3 owns plans.
 * submitAction is the L4 technical admission boundary, not a request for
 * a new L2 decision. Host checks and native submission run on this thread.
 * This boundary is not yet wired to NeoForge.
 */
public final class ProjectControlPlane {
 public interface Host {
  Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks(ProjectAction action,ProjectPlan plan,List<ProjectDirective> activeDirectives);
  boolean submit(ProjectAction action);
 }
 public enum RecoveryCheck { AUTHORITY, RULES, PROJECT_IDENTITY, WORLD_STATE, RESOURCES, CLEANUP_OBLIGATIONS, IN_FLIGHT_EFFECTS }
 public record RecoveryEvidence(UUID projectId,long revision,Map<RecoveryCheck,AdmissionPolicy.State> checks){
  public RecoveryEvidence{Objects.requireNonNull(projectId);checks=Map.copyOf(checks);if(revision<0)throw new IllegalArgumentException("invalid recovery revision");}
  public boolean verified(){return Arrays.stream(RecoveryCheck.values()).allMatch(c->checks.get(c)==AdmissionPolicy.State.VERIFIED);}
 }
 public enum Observation { CONFIRMED_EFFECT, CONFIRMED_NO_EFFECT, UNKNOWN }
 public record Settlement(ProjectActionReceipt receipt,Observation observation,Map<String,Long> delta,long tick,boolean credited){
  public Settlement{
   Objects.requireNonNull(receipt);Objects.requireNonNull(observation);
   delta=Map.copyOf(delta);
   if(tick<receipt.submittedAt()||observation==Observation.UNKNOWN||
      (observation!=Observation.CONFIRMED_EFFECT&&(!delta.isEmpty()||credited))||
      delta.entrySet().stream().anyMatch(e->e.getKey().isBlank()||e.getValue()<=0))
    throw new IllegalArgumentException("invalid settlement");
  }
 }
 /** In-memory checkpoint contract. No executable grants/plans survive recovery. */
 public record Checkpoint(ProjectLedger.Checkpoint ledger,List<ProjectActionReceipt> pending,List<Settlement> settled,List<ProjectDirective> directives){
  public Checkpoint{Objects.requireNonNull(ledger);pending=List.copyOf(pending);settled=List.copyOf(settled);directives=List.copyOf(directives);}
 }
 private final ProjectLedger ledger;
 private final Map<UUID,ProjectDirective> directives=new LinkedHashMap<>();
 private final Map<UUID,ProjectPlan> plansByActor=new HashMap<>();
 private final Set<UUID> planIds=new HashSet<>();
 private final Map<UUID,ProjectActionReceipt> pending=new LinkedHashMap<>();
 private final Map<UUID,UUID> pendingByActor=new HashMap<>();
 private final Set<UUID> submitting=new HashSet<>();
 private final Map<UUID,Settlement> settled=new LinkedHashMap<>();
 private final ArrayDeque<ProjectEvent> events=new ArrayDeque<>();
 private static final int EVENT_LIMIT=4096;
 private long nextSequence=1;

 public ProjectControlPlane(ProjectLedger ledger){this.ledger=Objects.requireNonNull(ledger);}
 public ProjectLedger ledger(){return ledger;}
 public Checkpoint checkpoint(){return new Checkpoint(ledger.checkpoint(),List.copyOf(pending.values()),List.copyOf(settled.values()),List.copyOf(directives.values()));}
 public static ProjectControlPlane recover(Checkpoint checkpoint){
  var cp=new ProjectControlPlane(ProjectLedger.recover(checkpoint.ledger()));
  for(var d:checkpoint.directives()){
   cp.require(d.projectId());
   if(cp.directives.putIfAbsent(d.id(),d)!=null)throw new IllegalArgumentException("duplicate directive");
  }
  for(var s:checkpoint.settled()){
   cp.require(s.receipt().action().projectId());
   if(cp.settled.putIfAbsent(s.receipt().action().id(),s)!=null)throw new IllegalArgumentException("duplicate settled action");
  }
  for(var r:checkpoint.pending()){
   var a=r.action();cp.require(a.projectId());
   if(cp.settled.containsKey(a.id())||cp.pending.putIfAbsent(a.id(),r)!=null||
      cp.pendingByActor.putIfAbsent(a.actor(),a.id())!=null)throw new IllegalArgumentException("duplicate pending action");
  }
  return cp;
 }
 public void reconcileRecovered(RecoveryEvidence evidence){
  Objects.requireNonNull(evidence);
  var p=require(evidence.projectId());
  requireNoPending(p.id());
  if(p.revision()!=evidence.revision()||!evidence.verified())throw new IllegalStateException("stale or incomplete recovery evidence");
  ledger.reconcileRecovered(p.id());
 }
 /** Earliest retained diagnostic sequence; a consumer can detect a truncated trace. */
 public long firstRetainedSequence(){return events.isEmpty()?nextSequence:events.getFirst().sequence();}
 public List<ProjectEvent> eventsAfter(long sequence){return events.stream().filter(e->e.sequence()>sequence).toList();}
 public Optional<ProjectDelegation> delegation(UUID actor){return ledger.delegation(actor);}
 public Optional<ProjectPlan> plan(UUID actor){return Optional.ofNullable(plansByActor.get(actor)).filter(this::live);}
 public List<ProjectActionReceipt> pendingActions(){return List.copyOf(pending.values());}
 public List<Settlement> settlements(){return List.copyOf(settled.values());}
 public List<ProjectDirective> directives(UUID projectId,long now){return directives.values().stream()
   .filter(d->d.projectId().equals(projectId)&&d.activeAt(now)).sorted(Comparator.comparingInt(ProjectDirective::priority).reversed()).toList();}

 public ProjectLedger.Project create(UUID id,ProjectLedger.ProjectType type,String team,String site,Map<String,Long> output,
                                     String phase,int capacity,long tick){
  checkTick(tick);var p=ledger.create(id,type,team,site,output,phase,capacity,tick);emit(ProjectEvent.Kind.PROJECT_CREATED,p,null,Map.of(),"project created",tick);return p;
 }
 public ProjectLedger.Project start(UUID id,long tick){checkTick(tick);var p=ledger.start(id);emit(ProjectEvent.Kind.PROJECT_STARTED,p,null,Map.of(),"project started",tick);return p;}
 public ProjectLedger.Project resume(UUID id,long tick){checkTick(tick);var p=ledger.resume(id);emit(ProjectEvent.Kind.PROJECT_RESUMED,p,null,Map.of(),"project resumed",tick);return p;}
 public ProjectLedger.Project bindWorker(UUID id,UUID actor,long tick){
  checkTick(tick);
  if(pendingByActor.containsKey(actor))throw new IllegalStateException("worker has unresolved native submission");
  var old=ledger.delegation(actor);
  var p=ledger.bindWorker(id,actor);
  if(old.isEmpty())emit(ProjectEvent.Kind.WORKER_BOUND,p,actor,Map.of(),"worker delegation bound",tick);
  return p;
 }
 public ProjectLedger.Project releaseWorker(UUID id,UUID actor,long tick){
  checkTick(tick);var before=require(id);
  if(!before.workers().contains(actor))return before; // no foreign project may revoke the real owner
  var p=ledger.releaseWorker(id,actor);plansByActor.remove(actor);
  emit(ProjectEvent.Kind.WORKER_RELEASED,p,actor,Map.of(),"worker delegation revoked",tick);return p;
 }

 private boolean live(ProjectPlan plan){
  var p=ledger.get(plan.projectId()).orElse(null);
  return p!=null&&ledger.current(plan.delegation())&&p.generation()==plan.projectGeneration()&&p.phase().equals(plan.phase());
 }
 /** Install an L3-owned plan; no organizational decision is made here. */
 public ProjectPlan submitPlan(ProjectPlan plan){
  Objects.requireNonNull(plan);
  if(!live(plan))throw new IllegalStateException("plan is outside current delegation");
  var previous=plansByActor.get(plan.actor());
  if(plan.equals(previous))return plan;
  if(previous!=null&&previous.delegation().equals(plan.delegation())&&plan.createdAt()<previous.createdAt())
   throw new IllegalStateException("out-of-order plan");
  if(!planIds.add(plan.id()))throw new IllegalStateException("replayed plan");
  plansByActor.put(plan.actor(),plan);
  emit(ProjectEvent.Kind.PLAN_SUBMITTED,require(plan.projectId()),plan.actor(),Map.of(),"L3 local plan published",plan.createdAt());return plan;
 }
 private ProjectPlan requireAction(ProjectAction action,long now){
  var plan=plan(action.actor()).orElseThrow(()->new IllegalStateException("no current L3 plan"));
  if(!plan.id().equals(action.planId())||!plan.projectId().equals(action.projectId())||
     plan.projectGeneration()!=action.projectGeneration()||!plan.phase().equals(action.phase())||
     !plan.allowedActions().contains(action.kind())||action.createdAt()<plan.createdAt()||action.createdAt()>now||
     pendingByActor.containsKey(action.actor())||pending.containsKey(action.id())||settled.containsKey(action.id()))
   throw new IllegalStateException("stale, replayed, busy or out-of-plan action");
  return plan;
 }
 /** Local L4 admission + submission. The Host supplies all current hard checks.
  * Rejected/uncertain native submissions are still reconciled with observations.
  */
 public ProjectActionReceipt submitAction(ProjectAction action,long now,Host host){
  checkTick(now);Objects.requireNonNull(action);Objects.requireNonNull(host);
  var plan=requireAction(action,now);
  var checkedDirectives=directives(plan.projectId(),now);
  if(!AdmissionPolicy.evaluate(host.checks(action,plan,checkedDirectives)).allowed())throw new IllegalStateException("host admission denied or unknown");
  if(!requireAction(action,now).equals(plan)||!checkedDirectives.equals(directives(plan.projectId(),now)))
   throw new IllegalStateException("control or constraints changed during admission");
  var p=require(plan.projectId());
  var receipt=new ProjectActionReceipt(action,plan.delegation(),now,ProjectActionReceipt.Outcome.UNCONFIRMED);
  pending.put(action.id(),receipt);pendingByActor.put(action.actor(),action.id());
  emit(ProjectEvent.Kind.ACTION_AUTHORIZED,p,action.actor(),Map.of(),"native admission checks verified",now);
  ProjectActionReceipt.Outcome outcome;
  submitting.add(action.id());
  try{outcome=host.submit(action)?ProjectActionReceipt.Outcome.SUBMITTED:ProjectActionReceipt.Outcome.NATIVE_REJECTED;}
  catch(RuntimeException ex){outcome=ProjectActionReceipt.Outcome.UNCONFIRMED;}
  finally{submitting.remove(action.id());}
  receipt=new ProjectActionReceipt(action,plan.delegation(),now,outcome);
  pending.put(action.id(),receipt);
  emit(ProjectEvent.Kind.ACTION_SUBMITTED,p,action.actor(),Map.of(),outcome.name(),now);
  return receipt;
 }
 /** L4 observation. Unknown retains the conflict hold. A late confirmed
  * effect is historical evidence, not automatic credit to a new delegation.
  */
 public Optional<Settlement> observeAction(ProjectActionReceipt receipt,Observation observation,Map<String,Long> delta,long tick){
  Objects.requireNonNull(receipt);Objects.requireNonNull(observation);
  delta=Map.copyOf(delta);var a=receipt.action();
  if(submitting.contains(a.id())||!receipt.equals(pending.get(a.id()))||tick<receipt.submittedAt())throw new IllegalStateException("unknown, stale or consumed receipt");
  if(observation==Observation.UNKNOWN){
   if(!delta.isEmpty())throw new IllegalArgumentException("unknown observation cannot assert delta");
   return Optional.empty();
  }
  var p=require(a.projectId());
  boolean credit=observation==Observation.CONFIRMED_EFFECT&&ledger.current(receipt.delegation())&&p.generation()==a.projectGeneration();
  var result=new Settlement(receipt,observation,delta,tick,credit);
  if(credit)p=ledger.recordEffect(receipt.delegation(),a.projectGeneration(),a.id(),delta,tick);
  settled.put(a.id(),result);pending.remove(a.id());pendingByActor.remove(a.actor(),a.id());
  emit(credit?ProjectEvent.Kind.ACTION_EFFECT_RECORDED:ProjectEvent.Kind.ACTION_OBSERVED,p,a.actor(),delta,
      observation.name()+(credit?" credited":" not credited"),tick);
  return Optional.of(result);
 }

 /** Descriptive constraints. Host must interpret and enforce hard constraints
  * at admission; lifecycle changes use the explicit L2 methods below. */
 public ProjectDirective issueDirective(ProjectDirective directive){
  Objects.requireNonNull(directive);var p=require(directive.projectId());
  if(directive.type()==ProjectDirective.Type.PAUSE||directive.type()==ProjectDirective.Type.RESUME||directive.type()==ProjectDirective.Type.CANCEL)
   throw new IllegalArgumentException("use explicit lifecycle operation");
  if(directives.putIfAbsent(directive.id(),directive)!=null)throw new IllegalArgumentException("duplicate directive");
  emit(ProjectEvent.Kind.DIRECTIVE_ISSUED,p,null,Map.of(),"directive "+directive.type()+": "+directive.value(),directive.issuedAt());return directive;
 }
 private ProjectLedger.Project requireCurrent(ProjectPlan plan,long tick){
  checkTick(tick);
  if(!plan(plan.actor()).filter(plan::equals).isPresent()||tick<plan.createdAt())throw new IllegalStateException("stale plan report");
  return require(plan.projectId());
 }
 /** Import an already observed native effect from a trusted, existing
  * execution owner. This is a settlement path, not a second admission port.
  * Package-private: domain evidence adapters validate the exact receipt first.
  * No replay, command submission, or inference from job assignment. */
 ProjectLedger.Project observeExistingNativeEffect(ProjectPlan plan,UUID receipt,Map<String,Long> delta,long tick){
  var p=requireCurrent(plan,tick);
  var next=ledger.recordEffect(plan.delegation(),p.generation(),receipt,delta,tick);
  emit(ProjectEvent.Kind.ACTION_EFFECT_RECORDED,next,plan.actor(),delta,"existing native effect "+receipt,tick);
  return next;
 }
 /** Genuine shared phase changes may invalidate affected plans, but only
  * after native submissions are reconciled. Local replanning never calls this. */
 public ProjectLedger.Project advancePhase(ProjectPlan plan,String nextPhase,long tick){
  var p=requireCurrent(plan,tick);requireNoPending(p.id());
  var next=ledger.advancePhase(p.id(),plan.projectGeneration(),nextPhase);clearPlans(p.id());
  emit(ProjectEvent.Kind.PHASE_CHANGED,next,plan.actor(),Map.of(),"phase advanced to "+nextPhase,tick);return next;
 }
 public ProjectLedger.Project reportBlocked(ProjectPlan plan,String reason,long tick){return localReport(plan,reason,tick,ProjectEvent.Kind.BLOCKED);}
 public ProjectLedger.Project requestSupport(ProjectPlan plan,String reason,long tick){return localReport(plan,reason,tick,ProjectEvent.Kind.SUPPORT_REQUESTED);}
 private ProjectLedger.Project localReport(ProjectPlan plan,String reason,long tick,ProjectEvent.Kind kind){
  var p=requireCurrent(plan,tick);if(reason==null||reason.isBlank())throw new IllegalArgumentException("reason required");
  emit(kind,p,plan.actor(),Map.of(),reason,tick);return p;
 }
 /** Project-wide decisions are explicit and never triggered by a local report. */
 public ProjectLedger.Project blockProject(UUID id,String reason,long tick){
  checkTick(tick);var p=ledger.block(id,reason);clearPlans(id);emit(ProjectEvent.Kind.BLOCKED,p,null,Map.of(),reason,tick);return p;
 }
 public ProjectLedger.Project pauseProject(UUID id,String reason,long tick){
  checkTick(tick);var p=ledger.pause(id,reason);clearPlans(id);emit(ProjectEvent.Kind.PROJECT_PAUSED,p,null,Map.of(),reason,tick);return p;
 }
 public ProjectLedger.Project abandonProject(UUID id,String reason,long tick){
  checkTick(tick);var p=ledger.abandon(id,reason);clearPlans(id);emit(ProjectEvent.Kind.ABANDONED,p,null,Map.of(),reason,tick);return p;
 }
 public ProjectLedger.Project beginVerify(UUID id,long tick){
  checkTick(tick);requireNoPending(id);var p=ledger.beginVerify(id);clearPlans(id);emit(ProjectEvent.Kind.VERIFYING,p,null,Map.of(),"project entered verification",tick);return p;
 }
 public ProjectLedger.Project accept(UUID id,long tick){checkTick(tick);requireNoPending(id);var p=ledger.accept(id);emit(ProjectEvent.Kind.COMPLETED,p,null,Map.of(),"project accepted",tick);return p;}
 private void clearPlans(UUID id){plansByActor.entrySet().removeIf(e->e.getValue().projectId().equals(id));}
 private void requireNoPending(UUID id){if(pending.values().stream().anyMatch(r->r.action().projectId().equals(id)))throw new IllegalStateException("project has unresolved native submissions");}
 private ProjectLedger.Project require(UUID id){return ledger.get(id).orElseThrow(()->new IllegalArgumentException("unknown project"));}
 private static void checkTick(long tick){if(tick<0)throw new IllegalArgumentException("negative tick");}
 private void emit(ProjectEvent.Kind kind,ProjectLedger.Project p,UUID actor,Map<String,Long> delta,String message,long tick){
  events.addLast(new ProjectEvent(nextSequence++,kind,p.id(),actor,p.phase(),delta,message,tick));
  while(events.size()>EVENT_LIMIT)events.removeFirst();
 }
}
