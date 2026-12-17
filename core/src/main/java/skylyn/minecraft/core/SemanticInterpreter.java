package skylyn.minecraft.core;
import java.util.*;
/** L0: declarative competing hypotheses over scoped observations, not permission. */
public final class SemanticInterpreter {
 public enum Truth { PRESENT, ABSENT, UNKNOWN, CONFLICT }
 public record Feature(String key,Truth truth,List<Knowledge.Evidence> evidence){
  public Feature {Objects.requireNonNull(key);Objects.requireNonNull(truth);evidence=List.copyOf(evidence);
   if(truth!=Truth.UNKNOWN&&evidence.isEmpty())throw new IllegalArgumentException("evidence required");}
 }
 public record Pattern(String type,Set<String> required,Set<String> contrary,Set<String> functions){
  public Pattern {Objects.requireNonNull(type);required=Set.copyOf(required);contrary=Set.copyOf(contrary);functions=Set.copyOf(functions);
   if(required.isEmpty()||!Collections.disjoint(required,contrary))throw new IllegalArgumentException("pattern");}
 }
 public enum Assessment { SUPPORTED, CONTRADICTED, UNRESOLVED, CONFLICT }
 public record Finding(Knowledge.Hypothesis hypothesis,Assessment assessment,Set<String> unresolved){
  public Finding {unresolved=Set.copyOf(unresolved);}
 }
 public static List<Finding> interpret(Collection<Feature> features,Collection<Pattern> patterns){
  var index=new HashMap<String,Feature>();
  for(var f:features)if(index.putIfAbsent(f.key(),f)!=null)throw new IllegalArgumentException("duplicate feature");
  var results=new ArrayList<Finding>();
  for(var p:patterns){
   var support=new ArrayList<Knowledge.Evidence>();var counter=new ArrayList<Knowledge.Evidence>();
   var unknown=new TreeSet<String>();boolean conflict=false;
   var keys=new TreeSet<>(p.required());keys.addAll(p.contrary());
   for(var k:keys){
    var f=index.get(k);
    if(f==null||f.truth()==Truth.UNKNOWN){unknown.add(k);continue;}
    if(f.truth()==Truth.CONFLICT){conflict=true;support.addAll(f.evidence());counter.addAll(f.evidence());continue;}
    boolean matches=(f.truth()==Truth.PRESENT)==p.required().contains(k);
    (matches?support:counter).addAll(f.evidence());
   }
   var state=conflict?Assessment.CONFLICT:!counter.isEmpty()?Assessment.CONTRADICTED:!unknown.isEmpty()?Assessment.UNRESOLVED:Assessment.SUPPORTED;
   results.add(new Finding(new Knowledge.Hypothesis(p.type(),p.functions(),support,counter),state,unknown));
  }
  return List.copyOf(results);
 }
}
