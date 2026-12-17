package skylyn.minecraft.core;
import java.util.*;
/** Conservative spatial advice. Provenance is evidence, never an authorization grant. */
public final class SpatialProtection {
 public enum Origin { HUMAN_MODIFIED, ACTOR_MODIFIED, NATURAL_CONFIRMED, UNKNOWN }
 public enum Advice { PROTECT, REVIEW, ELIGIBLE_FOR_AUTHORITY_CHECK }
 public record Region(String world,ObservedStructure.Pos min,ObservedStructure.Pos max){
  public Region {Objects.requireNonNull(world);Objects.requireNonNull(min);Objects.requireNonNull(max);
   if(min.x()>max.x()||min.y()>max.y()||min.z()>max.z())throw new IllegalArgumentException("bounds");}
  public boolean contains(String w,ObservedStructure.Pos p){return world.equals(w)&&p.x()>=min.x()&&p.x()<=max.x()&&p.y()>=min.y()&&p.y()<=max.y()&&p.z()>=min.z()&&p.z()<=max.z();}
 }
 public static Advice assess(String world,ObservedStructure.Pos pos,Origin origin,boolean currentEvidence,boolean artificialOrConflict,Collection<Region> protectedRegions){
  Objects.requireNonNull(origin);
  if(protectedRegions.stream().anyMatch(r->r.contains(world,pos))||origin==Origin.HUMAN_MODIFIED)return Advice.PROTECT;
  if(!currentEvidence||artificialOrConflict||origin==Origin.UNKNOWN)return Advice.REVIEW;
  return Advice.ELIGIBLE_FOR_AUTHORITY_CHECK;
 }
}
