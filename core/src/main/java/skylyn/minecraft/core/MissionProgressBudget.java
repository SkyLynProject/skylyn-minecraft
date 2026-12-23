package skylyn.minecraft.core;
import java.util.*;
/** L3 progress monitor; L2 decides whether a stalled commitment may be released.
 * Intermediate effects do not count as mission acceptance. No timer runs during a native job. */
public final class MissionProgressBudget {
 private UUID mission;private int withoutCredit;private final Set<String> conditions=new HashSet<>();
 public void reset(){mission=null;withoutCredit=0;conditions.clear();}
 public int observe(UUID id,int credit,boolean verifiedPlanAdvance,boolean pendingOutput){
  if(id==null||credit<0)throw new IllegalArgumentException();
  if(!id.equals(mission)){reset();mission=id;}
  if(credit>0)withoutCredit=0;
  else if(!verifiedPlanAdvance&&!pendingOutput)withoutCredit=Math.min(24,withoutCredit+1);
  return withoutCredit;
 }
 /** A newly verified condition may relieve stalled-work pressure once per
  * mission. Identity is a condition/site, not the execution UUID or a sample.
  * This never creates mission credit or extends the hard mission deadline. */
 public boolean condition(UUID id,String key){
  Objects.requireNonNull(id);Objects.requireNonNull(key);
  if(!id.equals(mission)){reset();mission=id;}
  if(key.isBlank()||conditions.size()>=32||!conditions.add(key))return false;
  withoutCredit=Math.max(0,withoutCredit-2);return true;
 }
 public int withoutCredit(){return withoutCredit;}
 public static int limit(SettlementPolicy.Purpose purpose){
  // Seed drops and crop preparation can legitimately require multiple attempts.
  return purpose==SettlementPolicy.Purpose.CULTIVATE?12:8;
 }
}
