package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L2 engineering facts for the existing settlement forestry executor.
 * No scheduling, native submission, or additional control authority.
 * A binding is valid only while its original settlement task is live.
 * In-memory projects survive local plan changes and task closure; no disk recovery. */
public final class ForestryWorkJournal {
 public record Binding(UUID project,UUID actor,UUID task,UUID mission,ProjectDelegation grant){}
 public record Audit(UUID project,ProjectLedger.State state,int logsRemoved,int clearanceRemoved,
                     long collected,int unresolvedDrops,int terrainDebts,boolean stemVerified,boolean unknown,String reason){}
 private static final class Work {
  Binding binding;
  ProjectPlan plan;
  final String item;
  final Set<Cell> removed=new HashSet<>(),clearance=new HashSet<>();
  final Map<UUID,Integer> drops=new LinkedHashMap<>(),supportDrops=new LinkedHashMap<>();
  final Set<String> terrain=new HashSet<>(),seenTerrain=new HashSet<>();
  final Set<UUID> seenDrops=new HashSet<>();
  final Set<UUID> receipts=new HashSet<>();
  final Map<Cell,Target> remaining=new LinkedHashMap<>();
  boolean stemVerified,unknown;
  long detachedAt;
  Work(Binding b,ProjectPlan p,String item){binding=b;plan=p;this.item=item;}
 }
 private final ProjectControlPlane projects=new ProjectControlPlane(new ProjectLedger());
 private final int projectLimit;
 public ForestryWorkJournal(){this(4096);}
 public ForestryWorkJournal(int projectLimit){
  if(projectLimit<1||projectLimit>4096)throw new IllegalArgumentException("project limit");
  this.projectLimit=projectLimit;
 }
 public boolean capacityReached(){return retained.size()>=projectLimit;}
 public int retainedCount(){return retained.size();}
 public int projectLimit(){return projectLimit;}
 /** Exact previously observed target. A matching fresh Host observation is
  * required on reattachment. This is not proof of continuous block identity. */
 public record Target(Cell cell,String site,String fingerprint){
  public Target{Objects.requireNonNull(cell);if(site==null||site.isBlank()||fingerprint==null||fingerprint.isBlank())throw new IllegalArgumentException();}
 }
 public record Attachment(Binding binding,boolean resumed){}
 private final Map<UUID,Work> active=new HashMap<>(), retained=new LinkedHashMap<>();
 // Index only the next known stem cell of a paused project; no arbitrary same-species matching.
 private final Map<String,Set<UUID>> nextBySite=new HashMap<>();
 private static final long HANDOFF_WINDOW=1200;
 private Optional<Target> nextTarget(Work w){
  return w.remaining.values().stream().min(Comparator.comparingInt((Target x)->x.cell().y()).thenComparing(Target::site));
 }
 private void unindex(Work w){
  nextTarget(w).ifPresent(target->{var ids=nextBySite.get(target.site());if(ids!=null){ids.remove(w.binding.project());if(ids.isEmpty())nextBySite.remove(target.site());}});
 }
 private void index(Work w){
  if(!w.unknown)nextTarget(w).ifPresent(target->nextBySite.computeIfAbsent(target.site(),k->new LinkedHashSet<>()).add(w.binding.project()));
 }
 private Optional<Work> resumableWork(String team,Target observed,String item,long tick){
  var candidates=nextBySite.getOrDefault(observed.site(),Set.of());
  if(candidates.size()!=1)return Optional.empty();
  var w=retained.get(candidates.iterator().next());
  if(w==null)return Optional.empty();
  var p=projects.ledger().get(w.binding.project()).orElseThrow();
  return p.state()==ProjectLedger.State.PAUSED&&!w.unknown&&p.team().equals(team)&&w.item.equals(item)&&
      tick>=w.detachedAt&&tick-w.detachedAt<=HANDOFF_WINDOW&&nextTarget(w).filter(observed::equals).isPresent()
      ?Optional.of(w):Optional.empty();
 }
 /** Read-only ranking evidence for an exact observed remainder of productive work.
  * Does not attach a worker, reserve a cell, renew observations or grant permission. */
 public boolean productiveContinuation(String team,Target observed,String item,long tick){
  return resumableWork(team,observed,item,tick).filter(w->!w.removed.isEmpty()).isPresent();
 }
 /** Only caller-owned current task admission can establish a binding.
  * A changed/stale/ambiguous candidate is not silently adopted. */
 public Optional<Attachment> attach(UUID actor,UUID task,UUID mission,String team,Target observed,String item,long tick){
  Objects.requireNonNull(actor);Objects.requireNonNull(task);Objects.requireNonNull(mission);Objects.requireNonNull(observed);
  if(active.containsKey(actor)||tick<0)return Optional.empty();
  var candidates=nextBySite.getOrDefault(observed.site(),Set.of());
  if(!candidates.isEmpty()){
   var w=resumableWork(team,observed,item,tick).orElse(null);
   if(w==null)return Optional.empty();
   var p=projects.ledger().get(w.binding.project()).orElseThrow();
   unindex(w);projects.resume(p.id(),tick);var b=bind(p.id(),actor,task,mission,tick);
   w.binding=b;w.plan=projects.plan(actor).orElseThrow();active.put(actor,w);closed.remove(p.id());
   return Optional.of(new Attachment(b,true));
  }
  // Never create a competing projection for a currently active or unresolved known site.
  if(retained.values().stream().anyMatch(w->{
   var p=projects.ledger().get(w.binding.project()).orElseThrow();
   return p.state()!=ProjectLedger.State.COMPLETED&&(p.site().equals(observed.site())||
       w.remaining.values().stream().anyMatch(x->x.site().equals(observed.site())));
  }))return Optional.empty();
  if(capacityReached())return Optional.empty();
  var b=begin(actor,task,mission,team,observed.site(),item,tick);
  remember(b,List.of(observed));
  return Optional.of(new Attachment(b,false));
 }
 public Map<UUID,Integer> outstandingLogs(Binding b){return Map.copyOf(current(b).drops);}

 private final Map<UUID,Audit> closed=new LinkedHashMap<>();
 public ProjectLedger.Checkpoint checkpoint(){return projects.ledger().checkpoint();}
 public List<Audit> closed(){return List.copyOf(closed.values());}
 public Optional<ProjectLedger.Project> project(UUID id){return projects.ledger().get(id);}
 /** Existing L2 settlement owner supplies the current task, mission and actor.
  * This allocates only a journal projection, not a new native execution lease. */
 public Binding begin(UUID actor,UUID task,UUID mission,String team,String site,String item,long tick){
  Objects.requireNonNull(task);Objects.requireNonNull(mission);Objects.requireNonNull(actor);
  if(active.containsKey(actor)||capacityReached()||item==null||item.isBlank())throw new IllegalStateException("active forestry work, journal capacity, or invalid item");
  var id=UUID.randomUUID();
  var p=projects.create(id,ProjectLedger.ProjectType.FORESTRY,team,site,Map.of(item,1L),"LOCAL_AUTONOMY",1,tick);
  projects.start(id,tick);
  var b=bind(id,actor,task,mission,tick);
  var w=new Work(b,projects.plan(actor).orElseThrow(),item);
  active.put(actor,w);retained.put(id,w);return b;
 }
 private Binding bind(UUID id,UUID actor,UUID task,UUID mission,long tick){
  var p=projects.bindWorker(id,actor,tick);
  var grant=projects.delegation(actor).orElseThrow();
  var plan=new ProjectPlan(UUID.randomUUID(),id,actor,grant,p.generation(),p.phase(),
    "observed stem and associated recoverable materials","native policy","native policy",p.site(),
    Set.of("existing settlement task authority","observed effects only"),
    Set.of(ProjectAction.Kind.MOVE,ProjectAction.Kind.BREAK,ProjectAction.Kind.PICKUP,ProjectAction.Kind.PLACE,ProjectAction.Kind.EQUIP),tick);
  projects.submitPlan(plan);
  return new Binding(id,actor,task,mission,grant);
 }
 private Work current(Binding b){
  var w=active.get(b.actor());
  if(w==null||!w.binding.equals(b)||!projects.ledger().current(b.grant()))throw new IllegalStateException("stale forestry binding");
  return w;
 }
 /** A terminal receipt for an actual native operation, not an assigned job.
  * Exact world-qualified target is supplied by the same host adapter. */
 public boolean removed(Binding b,CapabilityProcess.Snapshot receipt,Cell cell,String target,boolean air,boolean obstruction,long tick){
  var w=current(b);
  if(!receipt.actor().equals(b.actor())||!receipt.capability().equals("skylyn:break_block")||
     !receipt.target().equals(target)||receipt.state()!=CapabilityProcess.State.OBSERVED||
     receipt.confirmed()!=1||!receipt.detail().equals("BLOCK_REMOVED_LOOT_UNVERIFIED")||!air)return false;
  var cells=obstruction?w.clearance:w.removed;
  if(cells.contains(cell)||w.receipts.contains(receipt.id()))return false;
  projects.observeExistingNativeEffect(w.plan,receipt.id(),Map.of(),tick);
  cells.add(cell);if(!obstruction)w.remaining.remove(cell);w.receipts.add(receipt.id());return true;
 }
 /** Only exact attributable identities/quantities are admitted by the caller.
  * Reobserving an identity cannot create new production credit. */
 public void drop(Binding b,UUID id,int count,boolean support){
  var w=current(b);var map=support?w.supportDrops:w.drops;
  if(count<=0||!w.seenDrops.add(id))return;
  map.put(id,count);projects.ledger().addUnresolvedDrop(b.project(),dropKey(id,support));
 }
 private static String dropKey(UUID id,boolean support){return (support?"support-drop:":"log-drop:")+id;}
 /** A transfer receipt contains exact entity debits and inventory credits
  * confirmed by the existing native pickup adapter. Never credits a break. */
 public boolean pickup(Binding b,CapabilityProcess.Snapshot receipt,Map<UUID,Integer> quantities,boolean support,long tick){
  var w=current(b);var map=support?w.supportDrops:w.drops;
  if(!receipt.actor().equals(b.actor())||!receipt.capability().equals("skylyn:pickup")||
     receipt.state()==CapabilityProcess.State.RUNNING||w.receipts.contains(receipt.id())||
     (!support&&!receipt.target().equals(w.item))||quantities.isEmpty())return false;
  long sum=0;
  for(var e:quantities.entrySet()){
   if(e.getValue()<=0||e.getValue()>map.getOrDefault(e.getKey(),0))return false;
   sum+=e.getValue();
  }
  if(sum!=receipt.confirmed())return false;
  projects.observeExistingNativeEffect(w.plan,receipt.id(),support?Map.of():Map.of(w.item,sum),tick);
  w.receipts.add(receipt.id());
  for(var e:quantities.entrySet()){
   int left=map.get(e.getKey())-e.getValue();
   if(left==0){map.remove(e.getKey());projects.ledger().resolveUnresolvedDrop(b.project(),dropKey(e.getKey(),support));}
   else map.put(e.getKey(),left);
  }
  if(receipt.state()==CapabilityProcess.State.UNCONFIRMED)w.unknown=true;
  return true;
 }
 public void supportPlaced(Binding b,String cell){
  var w=current(b);if(w.seenTerrain.add(cell)){w.terrain.add(cell);projects.ledger().addTerrainDebt(b.project(),cell);}
 }
 public void supportRemoved(Binding b,String cell){
  var w=current(b);if(w.terrain.remove(cell))projects.ledger().resolveTerrainDebt(b.project(),cell);
 }
 public void uncertain(Binding b){current(b).unknown=true;}
 public void stem(Binding b,TreeWorkEvidence tree){
  var w=current(b);w.stemVerified=tree!=null&&tree.complete()&&w.removed.containsAll(tree.removedCells())&&w.remaining.isEmpty();
 }
 /** Preserve already observed, unremoved positions across task teardown.
  * The adapter supplies the original state fingerprint, not a hidden read. */
 public void remember(Binding b,Collection<Target> targets){
  var w=current(b);
  for(var target:targets)if(!w.removed.contains(target.cell()))w.remaining.putIfAbsent(target.cell(),target);
 }
 /** Close only after the existing executor finishes/stops. Completion of this
  * bounded acquisition slice is not whole-tree/warehouse/mission acceptance. */
 public Audit close(Binding b,boolean liveAuthority,String reason,long tick){
  var w=current(b);var p=projects.ledger().get(b.project()).orElseThrow();
  boolean complete=liveAuthority&&!w.unknown&&w.stemVerified&&
    p.observedOutput().getOrDefault(w.item,0L)>0&&p.terrainDebts().isEmpty()&&p.unresolvedDrops().isEmpty();
  if(complete){projects.beginVerify(b.project(),tick);p=projects.accept(b.project(),tick);}
  else p=projects.pauseProject(b.project(),reason,tick);
  active.remove(b.actor());w.detachedAt=tick;if(!complete)index(w);
  var a=new Audit(p.id(),p.state(),w.removed.size(),w.clearance.size(),
    p.observedOutput().getOrDefault(w.item,0L),w.drops.size()+w.supportDrops.size(),w.terrain.size(),w.stemVerified,w.unknown,reason);
  closed.put(p.id(),a);return a;
 }
}
