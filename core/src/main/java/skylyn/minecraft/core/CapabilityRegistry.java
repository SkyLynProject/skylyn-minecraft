package skylyn.minecraft.core;

import java.util.*;
import java.util.function.BooleanSupplier;

/** L0 capability catalog + invocation tool. Modules describe independently available
 * mechanisms; they neither issue missions nor decide which action an actor should take.
 * Host-bound options stay on their owner thread. Descriptors can be detached for advice.
 * A module is trusted adapter code, not an untrusted data pack executing arbitrary code. */
public final class CapabilityRegistry<C> {
 public record Descriptor(String id,String target,Map<String,Integer> consumes,
     Map<String,Integer> produces,Set<String> conditions,int duration,double risk){
  public Descriptor{
   if(id==null||id.isBlank()||target==null||target.isBlank()||duration<1||!Double.isFinite(risk)||risk<0)
     throw new IllegalArgumentException("descriptor");
   consumes=quantities(consumes);produces=quantities(produces);conditions=Set.copyOf(conditions);
   if(produces.isEmpty()||conditions.stream().anyMatch(String::isBlank))throw new IllegalArgumentException("effect/condition");
  }
  private static Map<String,Integer> quantities(Map<String,Integer> m){
   m=Map.copyOf(m);
   if(m.entrySet().stream().anyMatch(e->e.getKey().isBlank()||e.getValue()<=0))throw new IllegalArgumentException("quantity");
   return m;
  }
  public String identity(){return id+"@"+target;}
 }
 /** Quantitative effects are semantic keys, not necessarily item IDs.
  * Conditions are observations/prerequisites, not permissions. */
 public record Advice(Descriptor action,Map<String,Integer> missing,Set<String> unresolved){
  public Advice{missing=Map.copyOf(missing);unresolved=Set.copyOf(unresolved);}
  public boolean ready(){return missing.isEmpty()&&unresolved.isEmpty();}
 }
 public static List<Advice> candidates(Collection<Descriptor> catalog,String effect,
     Map<String,Integer> resources,Set<String> verifiedConditions){
  if(effect==null||effect.isBlank()||resources.values().stream().anyMatch(v->v<0))throw new IllegalArgumentException();
  var result=new ArrayList<Advice>();
  for(var d:catalog)if(d.produces().containsKey(effect)){
   var missing=new TreeMap<String,Integer>();
   d.consumes().forEach((k,v)->{int n=v-resources.getOrDefault(k,0);if(n>0)missing.put(k,n);});
   var unresolved=new TreeSet<>(d.conditions());unresolved.removeAll(verifiedConditions);
   result.add(new Advice(d,missing,unresolved));
  }
  return List.copyOf(result);
 }
 /** One-hop dependency advice: no goal selection, no implied permission or invented supply. */
 public static List<Descriptor> suppliers(Collection<Descriptor> catalog,Advice blocked){
  return catalog.stream().filter(d->!d.equals(blocked.action())&&
    d.produces().keySet().stream().anyMatch(blocked.missing()::containsKey)).toList();
 }
 /** Pure, finite advice providers. Unlike Binding.execute, an advice query cannot
  * start a host process. The caller defines the input/coverage; no global completeness claim. */
 public interface AdviceModule<C,T>{
   String id();
   List<T> query(C context);
 }
 public static final class AdviceCatalog<C,T>{
   private final Map<String,AdviceModule<C,T>> modules;
   public AdviceCatalog(Collection<AdviceModule<C,T>> providers){
     var map=new LinkedHashMap<String,AdviceModule<C,T>>();
     for(var m:providers)if(m.id()==null||m.id().isBlank()||map.putIfAbsent(m.id(),m)!=null)throw new IllegalArgumentException("advice module id");
     modules=Collections.unmodifiableMap(map);
   }
   public Set<String> mechanisms(){return modules.keySet();}
   public Optional<List<T>> query(String mechanism,C context){
     var m=modules.get(mechanism);return m==null?Optional.empty():Optional.of(List.copyOf(m.query(context)));
   }
 }
 public enum Outcome { REJECTED, STALE, OBSERVED, NO_OBSERVED_EFFECT, UNCONFIRMED }
 public record Receipt(Outcome outcome,String detail){
  public Receipt{Objects.requireNonNull(outcome);Objects.requireNonNull(detail);}
 }
 public interface Module<C> {
  String id();
  /** Discover only bindings supported by actual local observations. Never mutate here. */
  List<Binding<C>> discover(C context);
 }
 public interface Binding<C>{
  Descriptor descriptor();
  /** Native adapter rechecks the precise bound object, actual inputs and conditions. */
  boolean valid(C context);
  /** Exactly one invocation; adapter verifies actual effects, not just native acceptance.
   * Exceptions after submission are uncertain, never a reason to replay. */
  Receipt execute(C context);
 }
 public record Grant(UUID actor,UUID task,String capability,String target,long expires){
  public Grant{
   Objects.requireNonNull(actor);Objects.requireNonNull(task);Objects.requireNonNull(capability);Objects.requireNonNull(target);
   if(expires<0)throw new IllegalArgumentException();
  }
  boolean matches(Descriptor d){return capability.equals(d.id())&&target.equals(d.target());}
 }
 public static final class Option<C>{
  private final CapabilityRegistry<C> owner;private final Binding<C> binding;private final Descriptor descriptor;private boolean bound;
  private Option(CapabilityRegistry<C> owner,Binding<C> binding,Descriptor descriptor){this.owner=owner;this.binding=binding;this.descriptor=descriptor;}
  public Descriptor descriptor(){return descriptor;}
 }
 /** An admitted binding has single-use state. No retry after an ambiguous native submission. */
 public static final class Attempt<C>{
  private final CapabilityRegistry<C> owner;private final Option<C> option;private final Grant grant;
  private boolean spent;
  private Attempt(CapabilityRegistry<C> owner,Option<C> option,Grant grant){this.owner=owner;this.option=option;this.grant=grant;}
  public Descriptor descriptor(){return option.descriptor();}
 }
 private final Thread owner=Thread.currentThread();
 private final Map<String,Module<C>> modules;
 public CapabilityRegistry(Collection<Module<C>> modules){
  var map=new LinkedHashMap<String,Module<C>>();
  for(var m:modules){if(m.id()==null||m.id().isBlank()||map.putIfAbsent(m.id(),m)!=null)throw new IllegalArgumentException("module id");}
  this.modules=Collections.unmodifiableMap(map);
 }
 private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("host owner thread");}
 public List<Option<C>> discover(C context){
  thread();var out=new ArrayList<Option<C>>();var ids=new HashSet<String>();
  for(var m:modules.values())for(var b:m.discover(context)){
   var d=b.descriptor();
   if(!d.id().equals(m.id())||!ids.add(d.identity()))throw new IllegalStateException("invalid binding identity");
   if(out.size()>=256)throw new IllegalStateException("binding budget");
   out.add(new Option<>(this,b,d));
  }
  return List.copyOf(out);
 }
 public Optional<Attempt<C>> bind(Option<C> option,Grant grant){
  thread();
  if(option.owner!=this||option.bound||!grant.matches(option.descriptor()))return Optional.empty();
  option.bound=true;
  return Optional.of(new Attempt<>(this,option,grant));
 }
 /** No new authority: live actor/task/target grant is supplied by the existing host owner. */
 public Receipt execute(Attempt<C> attempt,C context,UUID actor,UUID task,long now,
      BooleanSupplier liveAuthority,Map<AdmissionPolicy.Check,AdmissionPolicy.State> checks){
  thread();
  if(attempt.owner!=this||attempt.spent||!attempt.grant.actor().equals(actor)||!attempt.grant.task().equals(task)
     ||now<0||now>attempt.grant.expires()||!liveAuthority.getAsBoolean())return new Receipt(Outcome.STALE,"grant/task not live");
  if(!AdmissionPolicy.evaluate(checks).allowed()||!attempt.option.binding.valid(context))return new Receipt(Outcome.REJECTED,"admission or native preconditions");
  if(!liveAuthority.getAsBoolean())return new Receipt(Outcome.STALE,"authority changed");
  attempt.spent=true;
  try{return Objects.requireNonNull(attempt.option.binding.execute(context));}
  catch(RuntimeException e){return new Receipt(Outcome.UNCONFIRMED,"native invocation exception: "+e.getClass().getSimpleName());}
 }
}
