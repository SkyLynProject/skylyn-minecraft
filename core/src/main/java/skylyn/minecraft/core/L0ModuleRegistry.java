package skylyn.minecraft.core;

import java.util.*;
import java.util.function.Function;

/** Startup-registered, detached knowledge only. No Actor, task, reservation, or
 * native execution API. Providers are trusted compiled code, not a sandbox.
 * Runtime rule capture/validation remains owned by the Host. */
public final class L0ModuleRegistry {
 private L0ModuleRegistry(){}
 private static String id(String value){
  if(value==null||!value.matches("[a-z][a-z0-9_.-]*:[a-z][a-z0-9_./-]*"))throw new IllegalArgumentException("namespaced id: "+value);
  return value;
 }
 private static String version(String value){
  if(value==null||!value.matches("[0-9]+\\.[0-9]+\\.[0-9]+"))throw new IllegalArgumentException("semantic version: "+value);
  return value;
 }
 private static String text(String value){
  if(value==null||value.isBlank())throw new IllegalArgumentException("empty metadata");return value;
 }
 public enum Kind { INTERPRETER, CALCULATOR, ADVISOR, COMPOSER, SKILL_DESCRIPTION }
 public enum DeadlineSupport { NONE, COOPERATIVE }
 public record ModuleId(String id,String version){
  public ModuleId{L0ModuleRegistry.id(id);L0ModuleRegistry.version(version);}
 }
 /** Identity is semantic as well as Java-typed; equal field shapes do not imply compatibility. */
 public record Key<I,O>(String id,String version,Class<I> input,Class<O> output){
  public Key{L0ModuleRegistry.id(id);L0ModuleRegistry.version(version);Objects.requireNonNull(input);Objects.requireNonNull(output);}
 }
 public record Description(Key<?,?> key,Kind kind,String semantics,String units,String scope,String support,
                           String provenance,DeadlineSupport deadlineSupport,List<String> limits){
  public Description{
   Objects.requireNonNull(key);Objects.requireNonNull(kind);text(semantics);text(units);text(scope);text(support);
   text(provenance);Objects.requireNonNull(deadlineSupport);limits=List.copyOf(limits);
  }
 }
 public record Tool<I,O>(Key<I,O> key,Description description,Function<I,O> calculate){
  public Tool{Objects.requireNonNull(key);Objects.requireNonNull(description);Objects.requireNonNull(calculate);
   if(!key.equals(description.key()))throw new IllegalArgumentException("descriptor mismatch");}
 }
 public record Module(ModuleId identity,Set<ModuleId> requires,Set<String> hosts,List<Tool<?,?>> tools){
  public Module{
   Objects.requireNonNull(identity);requires=Set.copyOf(requires);hosts=Set.copyOf(hosts);tools=List.copyOf(tools);
   if(hosts.isEmpty()||hosts.stream().anyMatch(String::isBlank)||tools.isEmpty())throw new IllegalArgumentException("module coverage");
  }
 }
 private record SemanticId(String id,String version){}
 private record Entry(ModuleId owner,Tool<?,?> tool){}
 /** Atomic construction: invalid candidates do not alter any earlier snapshot. */
 public static final class Snapshot {
  private final UUID identity=UUID.randomUUID();
  private final String host;
  private final Map<String,Module> modules;
  private final Map<SemanticId,Entry> tools;
  public Snapshot(String host,Collection<Module> providers){
   this.host=text(host);
   var mods=new LinkedHashMap<String,Module>();var entries=new LinkedHashMap<SemanticId,Entry>();
   for(var m:providers){
    if(!m.hosts().contains(host)||mods.putIfAbsent(m.identity().id(),m)!=null)throw new IllegalArgumentException("host or duplicate module "+m.identity());
    for(var t:m.tools()){
     var k=new SemanticId(t.key().id(),t.key().version());
     if(entries.putIfAbsent(k,new Entry(m.identity(),t))!=null)throw new IllegalArgumentException("duplicate semantic tool "+k);
    }
   }
   for(var m:mods.values())for(var d:m.requires()){
    var found=mods.get(d.id());
    if(found==null||!found.identity().equals(d))throw new IllegalArgumentException("missing or incompatible dependency "+d);
   }
   var visited=new HashSet<String>();var visiting=new HashSet<String>();
   for(var m:mods.values())visit(m,mods,visited,visiting);
   modules=Collections.unmodifiableMap(mods);tools=Collections.unmodifiableMap(entries);
  }
  private static void visit(Module m,Map<String,Module> all,Set<String> done,Set<String> visiting){
   var id=m.identity().id();if(done.contains(id))return;
   if(!visiting.add(id))throw new IllegalArgumentException("dependency cycle "+id);
   for(var d:m.requires())visit(all.get(d.id()),all,done,visiting);
   visiting.remove(id);done.add(id);
  }
  public UUID identity(){return identity;}
  public String host(){return host;}
  public List<ModuleId> modules(){return modules.values().stream().map(Module::identity).toList();}
  public List<Description> discover(){return tools.values().stream().map(e->e.tool().description()).toList();}
  public List<Description> discover(Kind kind){return discover().stream().filter(d->d.kind()==kind).toList();}
  public Optional<ModuleId> provider(Key<?,?> key){
   var e=tools.get(new SemanticId(key.id(),key.version()));
   return e==null||!e.tool().key().equals(key)?Optional.empty():Optional.of(e.owner());
  }
  /** Direct typed binding for immutable startup registries and caller-owned data.
   * Caller is responsible for legal scope, versions, deadlines and adoption.
   * Never retain this handle across an update of its owning registry. */
  public <I,O> Optional<Function<I,O>> bind(Key<I,O> key){
   var e=tools.get(new SemanticId(key.id(),key.version()));
   if(e==null||!e.tool().key().equals(key))return Optional.empty();
   @SuppressWarnings("unchecked") var t=(Tool<I,O>)e.tool();
   return Optional.of(input->key.output().cast(Objects.requireNonNull(t.calculate().apply(key.input().cast(Objects.requireNonNull(input))))));
  }
 }
 /** A scope and snapshot supplied by the authorized caller, not permission granted by L0.
  * The boundary can detect mismatches, but cannot authenticate fabricated Host evidence. */
 public interface ScopedValue {
  boolean matches(Context context);
 }
 public record Context(Knowledge.Scope scope,String snapshot,long now){
  public Context{Objects.requireNonNull(scope);text(snapshot);if(now<0)throw new IllegalArgumentException("tick");}
 }
 public record Input<I>(Knowledge.Scope scope,String snapshot,long observedAt,long validUntil,
                         I value,List<Knowledge.Evidence> evidence){
  public Input{
   Objects.requireNonNull(scope);text(snapshot);Objects.requireNonNull(value);evidence=List.copyOf(evidence);
   if(observedAt<0||validUntil<observedAt||evidence.isEmpty()||
      evidence.stream().anyMatch(e->e.tick()<0||e.tick()>observedAt))
    throw new IllegalArgumentException("missing or invalid scoped evidence");
  }
  public boolean applicable(Context c){return scope.equals(c.scope())&&snapshot.equals(c.snapshot())&&c.now()>=observedAt&&c.now()<=validUntil;}
 }
 public enum Status { RETURNED, STALE_INPUT, UNAVAILABLE_UPDATING, UNSUPPORTED, FAILED, CANCELLED, STALE_VERSION }
 /** RETURNED means the tool returned a value, not that any candidate is legal,
  * feasible, exhaustive or observed. Domain-specific status remains in output. */
 public record Result<I,O>(UUID request,UUID publication,Key<I,O> key,Optional<ModuleId> provider,
   Input<I> input,Status status,Optional<O> output,long elapsedNanos,String detail){
  public Result{
   Objects.requireNonNull(request);Objects.requireNonNull(publication);Objects.requireNonNull(key);
   Objects.requireNonNull(provider);Objects.requireNonNull(input);Objects.requireNonNull(status);Objects.requireNonNull(output);
   if((status==Status.RETURNED)!=output.isPresent()||elapsedNanos<0)throw new IllegalArgumentException("result");
   text(detail);
  }
 }
 /** Optional publication gate for scoped consumers. No automatic hot loading.
  * Begin update withdraws the old publication before any candidate is installed.
  * A fresh publication identity is required even when restoring an old snapshot. */
 public static final class Publication {
  private Snapshot active;
  private String rules;
  private UUID revision=UUID.randomUUID();
  private UUID update;
  public Publication(Snapshot initial,String rules){active=Objects.requireNonNull(initial);this.rules=text(rules);}
  public synchronized UUID beginUpdate(){
   if(update!=null)throw new IllegalStateException("already updating");
   revision=UUID.randomUUID();update=UUID.randomUUID();return update;
  }
  /** The caller must have validated that these rule/provider revisions are coherent. */
  public synchronized void publish(UUID ticket,Snapshot verified,String verifiedRules){
   if(update==null||!update.equals(ticket))throw new IllegalStateException("wrong update ticket");
   Objects.requireNonNull(verified);text(verifiedRules);
   if(!active.host().equals(verified.host()))throw new IllegalArgumentException("host mismatch");
   active=verified;rules=verifiedRules;revision=UUID.randomUUID();update=null;
  }
  public synchronized boolean updating(){return update!=null;}
  public synchronized List<Description> discover(){return active.discover();} // metadata only
  private record State(Snapshot snapshot,String rules,UUID revision,boolean updating){}
  private synchronized State state(){return new State(active,rules,revision,update!=null);}
  public synchronized boolean applicable(Result<?,?> result,Context current){
   return update==null&&result.status()==Status.RETURNED&&revision.equals(result.publication())&&
     rules.equals(current.scope().rules())&&result.input().applicable(current);
  }
  /** No fixed-deadline guarantee is implemented for generic providers.
   * A request requiring it is refused before running any provider. Existing
   * specialized cooperative async queries can use their own direct interface. */
  public <I,O> Result<I,O> query(Key<I,O> key,Input<I> input,Context current,boolean requiresFixedDeadline){
   var at=state();long start=System.nanoTime();UUID request=UUID.randomUUID();
   var provider=at.snapshot().provider(key);Status status;Optional<O> output=Optional.empty();String detail;
   if(at.updating()){status=Status.UNAVAILABLE_UPDATING;detail="consistent publication withdrawn";}
   else if(!at.rules().equals(current.scope().rules())||!input.applicable(current)||(input.value() instanceof ScopedValue v&&!v.matches(current))){status=Status.STALE_INPUT;detail="scope, evidence snapshot or time mismatch";}
   else if(requiresFixedDeadline||provider.isEmpty()){status=Status.UNSUPPORTED;detail="fixed deadline or semantic contract unsupported";}
   else if(Thread.currentThread().isInterrupted()){status=Status.CANCELLED;detail="caller cancelled";}
   else{
    try{
     O value=at.snapshot().bind(key).orElseThrow().apply(input.value());
     if(Thread.currentThread().isInterrupted()){status=Status.CANCELLED;detail="caller cancelled";}
     else{status=Status.RETURNED;output=Optional.of(value);detail="domain status is retained; no authority or effect";}
    }catch(RuntimeException ex){
     status=Thread.currentThread().isInterrupted()?Status.CANCELLED:Status.FAILED;
     detail="provider error: "+ex.getClass().getSimpleName();
    }
   }
   // Recheck under the same gate used by publication; never release a mixed-version result.
   synchronized(this){
    if(!revision.equals(at.revision())){status=Status.STALE_VERSION;output=Optional.empty();detail="publication changed during query";}
    return new Result<>(request,at.revision(),key,provider,input,status,output,Math.max(0,System.nanoTime()-start),detail);
   }
  }
 }
}
