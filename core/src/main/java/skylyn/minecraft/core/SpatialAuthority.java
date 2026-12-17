package skylyn.minecraft.core;
import java.util.*;
/** Explicit scoped grants; protection overrides grants. No semantic inference grants authority. */
public final class SpatialAuthority {
 public enum Operation { BREAK, PLACE, CONTAINER }
 public enum Decision { PROTECTED, NOT_AUTHORIZED, GRANTED }
 public record Grant(UUID actor,SpatialProtection.Region region,Set<Operation> operations,long epoch,long expires){
  public Grant {Objects.requireNonNull(actor);Objects.requireNonNull(region);operations=Set.copyOf(operations);}
 }
 public static Decision evaluate(UUID actor,String world,ObservedStructure.Pos pos,Operation operation,long epoch,long now,boolean protectedCell,Collection<SpatialProtection.Region> protectedRegions,Collection<Grant> grants){
  if(protectedCell||protectedRegions.stream().anyMatch(r->r.contains(world,pos)))return Decision.PROTECTED;
  return grants.stream().anyMatch(g->g.actor().equals(actor)&&g.epoch()==epoch&&now>=0&&now<=g.expires()&&g.operations().contains(operation)&&g.region().contains(world,pos))?Decision.GRANTED:Decision.NOT_AUTHORIZED;
 }
}
