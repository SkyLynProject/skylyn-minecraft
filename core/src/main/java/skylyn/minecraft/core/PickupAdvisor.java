package skylyn.minecraft.core;
import java.util.*;
/** Detached observations only. Candidate selection grants no authority. */
public final class PickupAdvisor {
 public record Drop(UUID id,String item,int count,double distanceSquared){
   public Drop{Objects.requireNonNull(id);Objects.requireNonNull(item);if(count<1||!Double.isFinite(distanceSquared)||distanceSquared<0)throw new IllegalArgumentException();}
 }
 public record Query(UUID actor,long epoch,long tick,String item,List<Drop> drops){
   public Query{Objects.requireNonNull(actor);Objects.requireNonNull(item);drops=List.copyOf(drops);}
 }
 public record Intent(UUID actor,long epoch,long expires,UUID drop,String item){}
 /** Distances refer to the actual visible drop and proposed safe stand,
  * not an estimated inventory effect. A nearer stand can expose a direct
  * pickup pose that cannot be seen from the current hillside position. */
 public static boolean approachProgress(double currentSquared,double proposedSquared){
   return Double.isFinite(currentSquared)&&Double.isFinite(proposedSquared)
     &&currentSquared>=0&&proposedSquared>=0
     &&Math.sqrt(currentSquared)-Math.sqrt(proposedSquared)>=0.75;
 }
 public static Optional<Intent> choose(Query q){
   return q.drops().stream().filter(d->d.item().equals(q.item())&&d.distanceSquared()<=2.25)
     .min(Comparator.comparingDouble(Drop::distanceSquared).thenComparing(Drop::id))
     .map(d->new Intent(q.actor(),q.epoch(),q.tick()+10,d.id(),d.item()));
 }
}
