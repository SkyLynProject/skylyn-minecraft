package skylyn.minecraft.core;
import java.util.*;

/** Persisted identity is a candidate for a NEW lease, never a live grant.
 * The old task checkpoint is advisory evidence, not an executable instruction. */
public final class RecoveryRecord {
 private RecoveryRecord(){}
 public record Identity(UUID actor,UUID sponsor,UUID group,String dimension,DelegationProfile profile,WorldMemory.Pos home,WorldMemory.Pos anchor,int radius){
  public Identity(UUID actor,UUID sponsor,UUID group,String dimension,DelegationProfile profile,WorldMemory.Pos home,WorldMemory.Pos anchor){this(actor,sponsor,group,dimension,profile,home,anchor,24);}
  public Identity {
   Objects.requireNonNull(actor);Objects.requireNonNull(sponsor);Objects.requireNonNull(group);Objects.requireNonNull(profile);Objects.requireNonNull(home);
   new WorldMemory.Key(sponsor,dimension,anchor);
   if(radius<24||radius>96)throw new IllegalArgumentException("radius");
  }
  public boolean contains(WorldMemory.Pos p){
   return Math.abs((long)p.x()-home.x())<=radius&&Math.abs((long)p.z()-home.z())<=radius&&(long)p.y()-home.y()<=12&&(long)home.y()-p.y()<=96;
  }
  public boolean admits(UUID actualActor,UUID requester,String world,WorldMemory.Pos current,boolean explicit,boolean eligible){
   return explicit&&eligible&&actor.equals(actualActor)&&sponsor.equals(requester)&&dimension.equals(world)&&contains(current);
  }
  public boolean sameGroup(Identity other){
   return group.equals(other.group)&&sponsor.equals(other.sponsor)&&dimension.equals(other.dimension)&&profile==other.profile&&radius==other.radius&&anchor.equals(other.anchor);
  }
 }
 public record Facility(UUID group,UUID sponsor,UUID token,String dimension,WorldMemory.Pos pos,String role){
  public Facility{
   Objects.requireNonNull(group);Objects.requireNonNull(sponsor);Objects.requireNonNull(token);Objects.requireNonNull(pos);
   new WorldMemory.Key(sponsor,dimension,pos);
   if(!role.equals("furnace")&&!WarehouseNetwork.CATEGORIES.stream().anyMatch(c->role.equals(c)||role.equals(c+"#2")))throw new IllegalArgumentException("role");
  }
  public boolean matches(Identity identity,String currentDimension,WorldMemory.Pos currentPos){
   return group.equals(identity.group())&&sponsor.equals(identity.sponsor())&&dimension.equals(identity.dimension())&&dimension.equals(currentDimension)&&pos.equals(currentPos)&&identity.contains(currentPos);
  }
 }
 public enum CargoState { NONE, RESERVED, IN_TRANSIT, UNKNOWN }
 public record Checkpoint(String mission,String task,String phase,String item,int observedCount,int expectedCargo,CargoState cargo,UUID heatBatch,long observedAt){
  public Checkpoint{
   Objects.requireNonNull(mission);Objects.requireNonNull(task);Objects.requireNonNull(phase);Objects.requireNonNull(item);Objects.requireNonNull(cargo);
   if(mission.length()>192||task.length()>256||phase.length()>64||item.length()>128||observedCount<0||expectedCargo<0||expectedCargo>64||observedAt<0)throw new IllegalArgumentException("checkpoint");
  }
 }
 public enum Disposition { NO_CARGO, COUNT_MATCH, COUNT_CHANGED, UNKNOWN }
 public static Disposition review(Checkpoint saved,int actualCount){
  if(actualCount<0||saved.cargo()==CargoState.UNKNOWN)return Disposition.UNKNOWN;
  if(saved.cargo()==CargoState.NONE||saved.cargo()==CargoState.RESERVED)return Disposition.NO_CARGO;
  return actualCount==saved.observedCount()&&actualCount>=saved.expectedCargo()?Disposition.COUNT_MATCH:Disposition.COUNT_CHANGED;
 }
}
