package skylyn.minecraft.core;
import java.util.UUID;

/** Test the actual L3 counter used after a recorded mission action. */
public final class SurveyProgressContinuityTest {
 private static final UUID M=new UUID(0,1),NEXT=new UUID(0,2);
 public static void main(String[] args){
  var b=new MissionProgressBudget();
  // One failed targeted survey, then genuine production, then another failed survey.
  assert !b.surveyExhausted(M,true,false,false);
  b.observe(M,0,false,false);
  assert !b.surveyExhausted(M,false,false,true);
  b.observe(M,1,false,false);
  assert !b.surveyExhausted(M,true,false,false) : "old miss must not discard effective task";
  // No productive effect: the original second-miss guard still applies.
  assert !b.surveyExhausted(M,false,false,false);
  assert b.approach(M,"lead",10,8,2);
  assert b.surveyExhausted(M,true,false,false);
  assert b.surveyExhausted(M,true,false,false);
  // Mission-scoped reset; a confirmed focused survey is also a real reset.
  assert !b.surveyExhausted(NEXT,true,false,false);
  assert !b.surveyExhausted(NEXT,true,true,false);
  assert !b.surveyExhausted(NEXT,true,false,false);
  assert b.surveyExhausted(NEXT,true,false,false);
  b.reset();
  assert !b.surveyExhausted(M,true,false,false);
  // A verified dependency or plan advance can renew the survey window
  // without fabricating goal credit or resetting the ordinary no-credit budget.
  for(int i=0;i<4;i++)b.observe(M,0,false,false);
  assert !b.surveyExhausted(M,false,false,true);
  assert b.withoutCredit()==4;
  assert !b.surveyExhausted(M,true,false,false);
  assert b.surveyExhausted(M,true,false,false);
  assert b.withoutCredit()==4;
  // No accidental survey reset through condition relief or unverified transit.
  b.reset();
  assert !b.surveyExhausted(M,true,false,false);
  assert b.condition(M,"support:table");
  assert b.approach(M,"route",10,8,2);
  assert !b.surveyExhausted(M,false,false,false);
  assert b.surveyExhausted(M,true,false,false);
  System.out.println("PASS: verified productive effects reset only survey exhaustion; failed searches, transit, and hard limits remain bounded");
 }
}
