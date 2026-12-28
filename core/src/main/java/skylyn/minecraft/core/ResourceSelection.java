package skylyn.minecraft.core;
import java.util.*;
import java.util.function.*;

/** Detached resource observations and stable ordering, not executable authority.
 * The same newest-fact policy is used for exploration and exact target lookup.
 * Callers still verify native state, access, reservation and resource effects. */
public final class ResourceSelection {
 private ResourceSelection(){}
 /** A shared observation wins a timestamp tie, as in the original union. */
 public static <T> T newest(T local,T shared,ToLongFunction<T> observedAt){
  if(local==null)return shared;
  if(shared==null)return local;
  return observedAt.applyAsLong(local)>observedAt.applyAsLong(shared)?local:shared;
 }
 public static <T> boolean recent(T fact,long now,long age,ToLongFunction<T> observedAt){
  if(fact==null||now<0||age<0)return false;
  long at=observedAt.applyAsLong(fact);
  return at>=0&&at<=now&&now-at<=age;
 }
 /** Do not fall back to older evidence when the newest fact is outside
  * the current time/scope. Shared cache eviction alone is not invalidation. */
 public static <K,T> Optional<T> recentAt(Map<K,T> local,Map<K,T> shared,K key,long now,long age,
                                         ToLongFunction<T> observedAt,Predicate<T> within){
  var fact=newest(local.get(key),shared.get(key),observedAt);
  return recent(fact,now,age,observedAt)&&within.test(fact)?Optional.of(fact):Optional.empty();
 }
 /** Preserve local insertion order followed by shared-only keys. */
 public static <K,T> List<T> recentUnion(Map<K,T> local,Map<K,T> shared,long now,long age,
                                        ToLongFunction<T> observedAt,Predicate<T> within){
  var union=new LinkedHashMap<>(local);
  shared.forEach((key,fact)->union.merge(key,fact,(l,s)->newest(l,s,observedAt)));
  return union.values().stream().filter(f->recent(f,now,age,observedAt)&&within.test(f)).toList();
 }
 public record Ranked<T>(T fact,boolean related,double distanceSquared){}
 /** Capture the two already used ranking keys exactly once per eligible
  * observation. Stable order retains prior input order for ties. This
  * neither caches across decisions nor bypasses any caller-supplied check. */
 public static <T> List<Ranked<T>> rank(Collection<T> facts,double maxDistanceSquared,
                                         ToDoubleFunction<T> distance,Predicate<T> eligible,Predicate<T> related){
  if(!Double.isFinite(maxDistanceSquared)||maxDistanceSquared<0)throw new IllegalArgumentException("distance");
  var out=new ArrayList<Ranked<T>>();
  for(var fact:facts){
   double d=distance.applyAsDouble(fact);
   if(d>=0&&d<=maxDistanceSquared&&eligible.test(fact))out.add(new Ranked<>(fact,related.test(fact),d));
  }
  out.sort(Comparator.<Ranked<T>>comparingInt(r->r.related()?0:1).thenComparingDouble(Ranked::distanceSquared));
  return List.copyOf(out);
 }
}
