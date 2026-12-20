package skylyn.minecraft.core;
import java.util.UUID;
/** L3 progress monitor; L2 decides whether a stalled commitment may be released.
 * Intermediate effects do not count as mission acceptance. No timer runs during a native job. */
public final class MissionProgressBudget {
 private UUID mission;private int withoutCredit;
 public void reset(){mission=null;withoutCredit=0;}
 public int observe(UUID id,int credit,boolean verifiedPlanAdvance,boolean pendingOutput){
  if(id==null||credit<0)throw new IllegalArgumentException();
  if(!id.equals(mission)){mission=id;withoutCredit=0;}
  if(credit>0)withoutCredit=0;
  else if(!verifiedPlanAdvance&&!pendingOutput)withoutCredit=Math.min(24,withoutCredit+1);
  return withoutCredit;
 }
 public static int limit(SettlementPolicy.Purpose purpose){
  // Seed drops and crop preparation can legitimately require multiple attempts.
  return purpose==SettlementPolicy.Purpose.CULTIVATE?12:8;
 }
}
