package skylyn.minecraft.core;

import java.util.*;

/**
 * Persistent L2 project ledger.
 *
 * A project outlives any individual mission, worker lease, or local plan.  The
 * ledger records observed output and unresolved cleanup obligations; it does
 * not choose L3 routes or L4 actions.
 */
public final class ProjectLedger {
 public enum ProjectType { FORESTRY, FARMING, CONSTRUCTION, MINING, TRANSPORT, LIVESTOCK }
 public enum State { PREPARING, ACTIVE, BLOCKED, NEEDS_SUPPORT, PAUSED, VERIFYING, COMPLETED, ABANDONED, FAILED_WITH_OUTPUT }

 public record Project(
   UUID id,
   ProjectType type,
   String team,
   String site,
   Map<String,Long> requestedOutput,
   Map<String,Long> observedOutput,
   String phase,
   State state,
   int workerCapacity,
   Set<UUID> workers,
   Set<String> reservedResources,
   Set<String> terrainDebts,
   Set<String> unresolvedDrops,
   String blocker,
   long lastEffectTick,
   long generation,
   long revision
 ) {
  public Project {
   Objects.requireNonNull(id); Objects.requireNonNull(type); Objects.requireNonNull(team);
   Objects.requireNonNull(site); Objects.requireNonNull(requestedOutput); Objects.requireNonNull(observedOutput);
   Objects.requireNonNull(phase); Objects.requireNonNull(state); Objects.requireNonNull(workers);
   Objects.requireNonNull(reservedResources); Objects.requireNonNull(terrainDebts);
   Objects.requireNonNull(unresolvedDrops); Objects.requireNonNull(blocker);
   if(!team.matches("[A-Za-z0-9_-]{1,32}"))throw new IllegalArgumentException("invalid team");
   if(site.isBlank()||phase.isBlank()||workerCapacity<1||generation<0||revision<0||lastEffectTick<0)
    throw new IllegalArgumentException("invalid project");
   if(workers.size()>workerCapacity)throw new IllegalArgumentException("worker capacity exceeded");
   validateQuantities(requestedOutput,false); validateQuantities(observedOutput,true);
   requestedOutput=Map.copyOf(requestedOutput); observedOutput=Map.copyOf(observedOutput);
   workers=Set.copyOf(workers); reservedResources=Set.copyOf(reservedResources);
   terrainDebts=Set.copyOf(terrainDebts); unresolvedDrops=Set.copyOf(unresolvedDrops);
  }
 }

 public record Checkpoint(List<Project> projects, Set<UUID> effects) {
  public Checkpoint {
   projects=List.copyOf(projects); effects=Set.copyOf(effects);
  }
 }

 private final Map<UUID,Project> projects=new LinkedHashMap<>();
 private final Map<UUID,UUID> workerProjects=new HashMap<>();
 private final Set<UUID> effects=new HashSet<>();

 public Project create(UUID id,ProjectType type,String team,String site,Map<String,Long> requestedOutput,
                       String initialPhase,int workerCapacity,long now){
  if(id==null||projects.containsKey(id)||now<0)throw new IllegalArgumentException("invalid project id");
  if(requestedOutput==null||requestedOutput.isEmpty())throw new IllegalArgumentException("empty output contract");
  var p=new Project(id,type,team,site,requestedOutput,Map.of(),initialPhase,State.PREPARING,
    workerCapacity,Set.of(),Set.of(),Set.of(),Set.of(),"",now,0,1);
  projects.put(id,p);return p;
 }

 public Optional<Project> get(UUID id){return Optional.ofNullable(projects.get(id));}
 public List<Project> snapshot(){return List.copyOf(projects.values());}
 public Checkpoint checkpoint(){return new Checkpoint(snapshot(),effects);}

 /** Recover only durable project state. Active worker leases require a fresh rebind. */
 public static ProjectLedger recover(Checkpoint checkpoint){
  Objects.requireNonNull(checkpoint);
  var ledger=new ProjectLedger();
  for(var source:checkpoint.projects()){
   if(ledger.projects.containsKey(source.id()))throw new IllegalArgumentException("duplicate project");
   boolean terminal=source.state()==State.COMPLETED||source.state()==State.ABANDONED||source.state()==State.FAILED_WITH_OUTPUT;
   var recovered=terminal?source:new Project(source.id(),source.type(),source.team(),source.site(),source.requestedOutput(),
     source.observedOutput(),source.phase(),State.PAUSED,source.workerCapacity(),Set.of(),source.reservedResources(),
     source.terrainDebts(),source.unresolvedDrops(),"recovery requires fresh worker lease",source.lastEffectTick(),
     source.generation()+1,source.revision()+1);
   ledger.projects.put(recovered.id(),recovered);
  }
  ledger.effects.addAll(checkpoint.effects());return ledger;
 }

 public Project start(UUID id){
  var p=require(id);if(p.state()!=State.PREPARING&&p.state()!=State.PAUSED)
   throw new IllegalStateException("project is not startable");
  return replace(p,State.ACTIVE,p.phase(),p.workers(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),"",
    p.lastEffectTick(),p.generation()+1);
 }

 /** Resume a project explicitly released from a blocked or support state. */
 public Project resume(UUID id){
  var p=require(id);if(p.state()!=State.PAUSED&&p.state()!=State.BLOCKED&&p.state()!=State.NEEDS_SUPPORT)
   throw new IllegalStateException("project is not resumable");
  return replace(p,State.ACTIVE,p.phase(),p.workers(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),"",
    p.lastEffectTick(),p.generation()+1);
 }

 /** Bind an Actor to the project without resetting phase or observed output. */
 public Project bindWorker(UUID id,UUID actor){
  Objects.requireNonNull(actor);var p=require(id);
  if(p.state()!=State.ACTIVE)
   throw new IllegalStateException("project cannot bind worker in "+p.state());
  var owner=workerProjects.get(actor);if(owner!=null&&!owner.equals(id))throw new IllegalStateException("worker busy");
  if(p.workers().contains(actor))return p;
  if(p.workers().size()>=p.workerCapacity())throw new IllegalStateException("project capacity reached");
  var workers=new LinkedHashSet<>(p.workers());workers.add(actor);workerProjects.put(actor,id);
  return replace(p,State.ACTIVE,p.phase(),workers,p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),"",
    p.lastEffectTick(),p.generation()+1);
 }

 /** Release one worker lease while keeping the project and all progress. */
 public Project releaseWorker(UUID id,UUID actor){
  var p=require(id);if(!p.workers().contains(actor))return p;
  var workers=new LinkedHashSet<>(p.workers());workers.remove(actor);workerProjects.remove(actor,id);
  return replace(p,p.state(),p.phase(),workers,p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),p.blocker(),
    p.lastEffectTick(),p.generation()+1);
 }

 /** Record a real world effect. Duplicate effect IDs are rejected globally. */
 public Project recordEffect(UUID id,long generation,UUID actor,UUID effectId,Map<String,Long> delta,long tick){
  var p=require(id);if(p.state()!=State.ACTIVE||p.generation()!=generation||!p.workers().contains(actor))
   throw new IllegalStateException("stale or unauthorized project effect");
  if(effectId==null||effects.contains(effectId)||delta==null||tick<p.lastEffectTick())
   throw new IllegalArgumentException("invalid or duplicate effect");
  validateQuantities(delta,true);
  var output=new LinkedHashMap<>(p.observedOutput());delta.forEach((key,value)->output.merge(key,value,Math::addExact));
  effects.add(effectId);
  return replaceOutput(p,output,p.state(),p.phase(),p.workers(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),p.blocker(),tick,generation);
 }

 public Project advancePhase(UUID id,long generation,String nextPhase){
  var p=require(id);if(p.state()!=State.ACTIVE||p.generation()!=generation||nextPhase==null||nextPhase.isBlank())
   throw new IllegalStateException("invalid phase transition");
  return replace(p,p.state(),nextPhase,p.workers(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),p.blocker(),
    p.lastEffectTick(),generation+1);
 }

 public Project addTerrainDebt(UUID id,String debt){return addDebt(id,debt,true);}
 public Project addUnresolvedDrop(UUID id,String drop){return addDebt(id,drop,false);}
 public Project resolveTerrainDebt(UUID id,String debt){return resolveDebt(id,debt,true);}
 public Project resolveUnresolvedDrop(UUID id,String drop){return resolveDebt(id,drop,false);}

 public Project block(UUID id,String reason){return pauseLike(id,State.BLOCKED,reason);}
 public Project requestSupport(UUID id,String reason){return pauseLike(id,State.NEEDS_SUPPORT,reason);}
 public Project pause(UUID id,String reason){return pauseLike(id,State.PAUSED,reason);}

 public Project beginVerify(UUID id){
  var p=require(id);if(p.state()!=State.ACTIVE||!meetsOutput(p))throw new IllegalStateException("output contract unmet");
  if(!p.terrainDebts().isEmpty()||!p.unresolvedDrops().isEmpty())throw new IllegalStateException("cleanup incomplete");
  releaseAll(p);
  return replace(p,State.VERIFYING,p.phase(),Set.of(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),"",
    p.lastEffectTick(),p.generation()+1);
 }

 public Project accept(UUID id){
  var p=require(id);if(p.state()!=State.VERIFYING||!meetsOutput(p)||!p.workers().isEmpty())
   throw new IllegalStateException("project not ready for acceptance");
  return replace(p,State.COMPLETED,p.phase(),Set.of(),Set.of(),p.terrainDebts(),p.unresolvedDrops(),"",
    p.lastEffectTick(),p.generation()+1);
 }

 public Project failWithOutput(UUID id,String reason){return terminal(id,State.FAILED_WITH_OUTPUT,reason);}
 public Project abandon(UUID id,String reason){return terminal(id,State.ABANDONED,reason);}

 private Project terminal(UUID id,State state,String reason){
  if(state!=State.ABANDONED&&state!=State.FAILED_WITH_OUTPUT)throw new IllegalArgumentException();
  var p=require(id);releaseAll(p);return replace(p,state,p.phase(),Set.of(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),reason,
    p.lastEffectTick(),p.generation()+1);
 }
 private void releaseAll(Project p){for(var actor:p.workers())workerProjects.remove(actor,p.id());}
 private Project pauseLike(UUID id,State state,String reason){
  if(reason==null||reason.isBlank())throw new IllegalArgumentException("reason required");
  var p=require(id);releaseAll(p);return replace(p,state,p.phase(),Set.of(),p.reservedResources(),p.terrainDebts(),p.unresolvedDrops(),reason,
    p.lastEffectTick(),p.generation()+1);
 }
 private Project addDebt(UUID id,String value,boolean terrain){
  if(value==null||value.isBlank())throw new IllegalArgumentException("debt required");var p=require(id);
  var debts=new LinkedHashSet<>(terrain?p.terrainDebts():p.unresolvedDrops());debts.add(value);
  return replace(p,p.state(),p.phase(),p.workers(),p.reservedResources(),terrain?debts:p.terrainDebts(),terrain?p.unresolvedDrops():debts,
    p.blocker(),p.lastEffectTick(),p.generation());
 }
 private Project resolveDebt(UUID id,String value,boolean terrain){
  var p=require(id);var debts=new LinkedHashSet<>(terrain?p.terrainDebts():p.unresolvedDrops());
  if(!debts.remove(value))return p;
  return replace(p,p.state(),p.phase(),p.workers(),p.reservedResources(),terrain?debts:p.terrainDebts(),terrain?p.unresolvedDrops():debts,
    p.blocker(),p.lastEffectTick(),p.generation());
 }
 private boolean meetsOutput(Project p){return p.requestedOutput().entrySet().stream().allMatch(e->p.observedOutput().getOrDefault(e.getKey(),0L)>=e.getValue());}
 private Project require(UUID id){var p=projects.get(id);if(p==null)throw new IllegalArgumentException("unknown project");return p;}
 private Project replace(Project p,State state,String phase,Set<UUID> workers,Set<String> resources,Set<String> terrain,
                         Set<String> drops,String blocker,long tick,long generation){
  return replaceOutput(p,p.observedOutput(),state,phase,workers,resources,terrain,drops,blocker,tick,generation);
 }
 private Project replaceOutput(Project p,Map<String,Long> output,State state,String phase,Set<UUID> workers,Set<String> resources,Set<String> terrain,
                         Set<String> drops,String blocker,long tick,long generation){
  var next=new Project(p.id(),p.type(),p.team(),p.site(),p.requestedOutput(),output,phase,state,p.workerCapacity(),workers,
    resources,terrain,drops,blocker,tick,generation,p.revision()+1);projects.put(p.id(),next);return next;
 }
 private static void validateQuantities(Map<String,Long> values,boolean allowEmpty){
  if(!allowEmpty&&values.isEmpty())throw new IllegalArgumentException("empty quantities");
  values.forEach((key,value)->{if(key==null||key.isBlank()||value==null||value<=0)throw new IllegalArgumentException("invalid quantity");});
 }
}
