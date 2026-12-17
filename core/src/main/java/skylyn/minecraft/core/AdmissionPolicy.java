package skylyn.minecraft.core;
import java.util.*;
/** Pure fail-closed admission checklist. Host must supply fresh authoritative checks. */
public final class AdmissionPolicy {
 public enum Check { RULE, AUTHORITY, ACTOR, TASK, INTENT, RESOURCE, AFFECTED_OBJECTS, OBSERVATION, PRECONDITIONS }
 public enum State { VERIFIED, DENIED, UNKNOWN }
 public record Verdict(boolean allowed,Set<Check> denied,Set<Check> unknown){
  public Verdict {denied=Set.copyOf(denied);unknown=Set.copyOf(unknown);}
 }
 public static Verdict evaluate(Map<Check,State> checks){
  var denied=EnumSet.noneOf(Check.class);var unknown=EnumSet.noneOf(Check.class);
  for(var c:Check.values()){
   var s=checks.get(c);
   if(s==State.DENIED)denied.add(c);else if(s!=State.VERIFIED)unknown.add(c);
  }
  return new Verdict(denied.isEmpty()&&unknown.isEmpty(),denied,unknown);
 }
}
