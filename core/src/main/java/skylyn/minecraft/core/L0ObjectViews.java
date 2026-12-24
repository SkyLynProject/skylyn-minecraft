package skylyn.minecraft.core;

import java.util.*;

/** Multiple semantic views of one observed object. Unknown special effects
 * limit only queries they may affect; categories are never execution grants. */
public final class L0ObjectViews {
 private L0ObjectViews(){}
 public enum Dimension { MINING, CLASSIFICATION, OTHER }
 public record Snapshot(String objectId,String rulesRevision,String observationId,
                        Optional<MiningAdvisor.Evidence> mining,List<SemanticInterpreter.Feature> features,
                        Map<Dimension,Set<String>> unknownEffects) implements L0ModuleRegistry.ScopedValue {
  public Snapshot{
   if(objectId==null||objectId.isBlank()||rulesRevision==null||rulesRevision.isBlank()||observationId==null||observationId.isBlank())
    throw new IllegalArgumentException("object identity");
   Objects.requireNonNull(mining);features=List.copyOf(features);
   var frozen=new EnumMap<Dimension,Set<String>>(Dimension.class);
   unknownEffects.forEach((k,v)->frozen.put(k,Set.copyOf(v)));unknownEffects=Map.copyOf(frozen);
   // MiningAdvisor.Evidence.block is a rule/block identity, not an instance UUID.
   // The caller must bind that observation to the same object instance.
  }
  public boolean matches(L0ModuleRegistry.Context c){return rulesRevision.equals(c.scope().rules())&&observationId.equals(c.snapshot());}
  public Set<String> unknown(Dimension d){return unknownEffects.getOrDefault(d,Set.of());}
 }
 public record ClassificationInput(Snapshot object,List<SemanticInterpreter.Pattern> patterns) implements L0ModuleRegistry.ScopedValue {
  public ClassificationInput{Objects.requireNonNull(object);patterns=List.copyOf(patterns);}
  public boolean matches(L0ModuleRegistry.Context c){return object.matches(c);}
 }
 public enum Status { SUPPORTED_MODEL, PARTIAL, UNKNOWN }
 public record View<T>(String objectId,String rulesRevision,String observationId,Status status,Optional<T> value,Set<String> limitations){
  public View{
   Objects.requireNonNull(objectId);Objects.requireNonNull(rulesRevision);Objects.requireNonNull(observationId);
   Objects.requireNonNull(status);Objects.requireNonNull(value);limitations=Set.copyOf(limitations);
   if(status==Status.UNKNOWN&&value.isPresent())throw new IllegalArgumentException("unknown view");
  }
 }
 private static <T> View<T> view(Snapshot s,Status status,Optional<T> value,Set<String> limits){
  return new View<>(s.objectId(),s.rulesRevision(),s.observationId(),status,value,limits);
 }
 /** Known dimensions remain usable even when unrelated special effects are unknown. */
 public static View<MiningAdvisor.Estimate> mining(Snapshot s){
  var missing=new TreeSet<>(s.unknown(Dimension.MINING));
  if(s.mining().isEmpty())missing.add("mining evidence absent");
  if(!missing.isEmpty())return view(s,Status.UNKNOWN,Optional.empty(),missing);
  return view(s,Status.SUPPORTED_MODEL,Optional.of(MiningAdvisor.estimate(s.mining().orElseThrow())),
      Set.of("grounded dry unenchanted model; not native execution support"));
 }
 public static View<List<SemanticInterpreter.Finding>> classify(ClassificationInput input){
  var s=input.object();var findings=SemanticInterpreter.interpret(s.features(),input.patterns());
  var unknown=new TreeSet<>(s.unknown(Dimension.CLASSIFICATION));
  for(var f:findings)unknown.addAll(f.unresolved());
  if(findings.stream().anyMatch(f->f.assessment()==SemanticInterpreter.Assessment.CONFLICT))unknown.add("conflicting evidence");
  if(findings.isEmpty())unknown.add("no classification patterns supplied");
  return view(s,unknown.isEmpty()?Status.SUPPORTED_MODEL:Status.PARTIAL,Optional.of(findings),unknown);
 }
}
