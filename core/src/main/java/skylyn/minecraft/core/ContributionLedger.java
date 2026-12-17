package skylyn.minecraft.core;
import java.util.*;
/** Historical observed effects; attribution remains separate from acceptance. */
public final class ContributionLedger {
 public enum Attribution { CONFIRMED, UNKNOWN }
 public record Effect(UUID id,UUID agreement,String world,String resource,long quantity,
 Optional<UUID> contributor,Attribution attribution,List<Knowledge.Evidence> evidence){
  public Effect{Objects.requireNonNull(id);Objects.requireNonNull(agreement);Objects.requireNonNull(world);Objects.requireNonNull(resource);Objects.requireNonNull(contributor);Objects.requireNonNull(attribution);evidence=List.copyOf(evidence);
   if(quantity<=0||evidence.isEmpty()||evidence.stream().noneMatch(e->e.kind()==Knowledge.Kind.OBSERVATION)||((attribution==Attribution.CONFIRMED)!=contributor.isPresent()))throw new IllegalArgumentException("effect");}
 }
 private final Map<UUID,Effect> effects=new LinkedHashMap<>();
 public boolean record(Effect e,CooperationLedger agreements){
  var a=agreements.get(e.agreement());
  if(a.isEmpty()||!a.get().terms().world().equals(e.world())||!a.get().terms().quantities().containsKey(e.resource()))return false;
  return effects.putIfAbsent(e.id(),e)==null;
 }
 public List<Effect> snapshot(){return List.copyOf(effects.values());}
}
