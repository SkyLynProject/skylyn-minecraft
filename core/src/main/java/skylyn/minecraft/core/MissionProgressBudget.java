package skylyn.minecraft.core;
import java.util.*;
/** L3 progress monitor; L2 decides whether a stalled commitment may be released.
 * Intermediate effects do not count as mission acceptance. No timer runs during a native job. */
public final class MissionProgressBudget {
 private UUID mission;private int withoutCredit,surveyMisses;private final Set<String> conditions=new HashSet<>();private final Map<String,Double> bestApproach=new HashMap<>();
 public void reset(){mission=null;withoutCredit=0;surveyMisses=0;conditions.clear();bestApproach.clear();}
 private void sync(UUID id){if(!id.equals(mission)){reset();mission=id;}}
 public int observe(UUID id,int credit,boolean verifiedPlanAdvance,boolean pendingOutput){
  if(id==null||credit<0)throw new IllegalArgumentException();
  sync(id);
  if(credit>0)withoutCredit=0;
  else if(!verifiedPlanAdvance&&!pendingOutput)withoutCredit=Math.min(24,withoutCredit+1);
  return withoutCredit;
 }
 /** A newly verified condition may relieve stalled-work pressure once per
  * mission. Identity is a condition/site, not the execution UUID or a sample.
  * This never creates mission credit or extends the hard mission deadline. */
 public boolean condition(UUID id,String key){
  Objects.requireNonNull(id);Objects.requireNonNull(key);
  sync(id);
  if(key.isBlank()||conditions.size()>=32||!conditions.add(key))return false;
  withoutCredit=Math.max(0,withoutCredit-2);return true;
 }
 /** Geometric remaining-cost proxy, not a proven traversable path or task effect.
  * Relief only for newly reached, meaningfully closer positions on the same
  * lead; revisiting a previous minimum cannot replenish the budget. */
 public boolean approach(UUID id,String lead,double before,double after,double displacement){
  Objects.requireNonNull(id);Objects.requireNonNull(lead);
  if(!Double.isFinite(before)||!Double.isFinite(after)||!Double.isFinite(displacement)||before<0||after<0||displacement<=0)return false;
  sync(id);
  if(!bestApproach.containsKey(lead)&&bestApproach.size()>=32)return false;
  double best=bestApproach.getOrDefault(lead,before);
  bestApproach.putIfAbsent(lead,before);
  if(after+0.5>best||before-after<Math.max(0.5,displacement*0.2))return false;
  bestApproach.put(lead,after);return true;
 }
 /** Bound unsuccessful ordinary surveys between verified productive effects.
  * A geometric approach, a map-only observation or a failed action is not
  * productive progress. The enclosing hard mission limits still apply. */
 public boolean surveyExhausted(UUID id,boolean ordinarySurvey,boolean confirmedSurveyGain,boolean verifiedProductiveEffect){
  Objects.requireNonNull(id);sync(id);
  if(verifiedProductiveEffect||ordinarySurvey&&confirmedSurveyGain)surveyMisses=0;
  else if(ordinarySurvey)surveyMisses=Math.min(2,surveyMisses+1);
  return surveyMisses>=2;
 }
 public int withoutCredit(){return withoutCredit;}
 public static int limit(SettlementPolicy.Purpose purpose){
  // Seed drops and crop preparation can legitimately require multiple attempts.
  return purpose==SettlementPolicy.Purpose.CULTIVATE?12:8;
 }
}
