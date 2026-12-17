package skylyn.minecraft.core;
import java.util.*;
/** L0 only: immutable scoped knowledge. No task or host mutation API. */
public final class Knowledge {
 private Knowledge(){}
 public enum Kind { RULE, OBSERVATION, INFERENCE, ADVICE, EXPERIENCE }
 public enum Status { CONFIRMED, ESTIMATED, INSUFFICIENT_EVIDENCE, CONFLICT, NOT_FOUND,
 RULE_FORBIDDEN, UNSUPPORTED, NOT_AUTHORIZED, UNAVAILABLE_NOW, PROVEN_INFEASIBLE, UNFAVORABLE, STALE }
 public record Scope(String rules,String world,UUID observer,long authorityEpoch){
  public Scope { Objects.requireNonNull(rules);Objects.requireNonNull(world);Objects.requireNonNull(observer); }
 }
 public record Evidence(String source,Kind kind,String statement,long tick){
  public Evidence { Objects.requireNonNull(source);Objects.requireNonNull(kind);Objects.requireNonNull(statement); }
 }
 public record Query(UUID id,Scope scope,String question,long tick){
  public Query { Objects.requireNonNull(id);Objects.requireNonNull(scope);Objects.requireNonNull(question); }
 }
 public record Result<T>(Query query,Kind kind,Status status,Optional<T> value,List<Evidence> evidence,
                         List<String> assumptions,boolean complete,long validUntil){
  public Result { Objects.requireNonNull(query);Objects.requireNonNull(kind);Objects.requireNonNull(status);
   Objects.requireNonNull(value);evidence=List.copyOf(evidence);assumptions=List.copyOf(assumptions);
   if(validUntil<query.tick())throw new IllegalArgumentException("expiry");
   if(status==Status.CONFIRMED && (value.isEmpty()||evidence.isEmpty()))throw new IllegalArgumentException("missing evidence");
   if(status==Status.PROVEN_INFEASIBLE&&!complete)throw new IllegalArgumentException("incomplete proof");
  }
  public boolean applicable(Scope scope,long now){return query.scope().equals(scope)&&now>=query.tick()&&now<=validUntil&&status!=Status.STALE;}
 }
 /** Competing semantic hypotheses; classification is never permission. */
 public record Hypothesis(String type,Set<String> functions,List<Evidence> support,List<Evidence> counter){
  public Hypothesis {Objects.requireNonNull(type);functions=Set.copyOf(functions);support=List.copyOf(support);counter=List.copyOf(counter);}
 }
 public record WorldObject(String id,Set<String> observedParts,List<Hypothesis> hypotheses){
  public WorldObject {Objects.requireNonNull(id);observedParts=Set.copyOf(observedParts);hypotheses=List.copyOf(hypotheses);}
 }
}
