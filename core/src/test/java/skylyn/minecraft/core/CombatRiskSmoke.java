package skylyn.minecraft.core;
import static skylyn.minecraft.core.CombatRiskAdvisor.Advice.*;
public class CombatRiskSmoke {
 static void check(CombatRiskAdvisor.Advice expected,float h,float loss,float dealt,int hits,int threats,boolean ts,int projectiles,boolean ps){
  var actual=CombatRiskAdvisor.assess(new CombatRiskAdvisor.Observation(h,20,loss,dealt,hits,threats,ts,projectiles,ps));
  if(actual!=expected)throw new AssertionError(expected+" != "+actual);
 }
 public static void main(String[] args){
  check(LOW_HEALTH,7,5,1,2,1,true,1,true);
  check(DAMAGE_BUDGET,15,5,1,2,1,true,1,true);
  check(THREAT_DENSITY,16,4,1,2,1,true,1,true);
  check(MULTIPLE_THREATS,16,4,1,2,1,false,1,true);
  check(PROJECTILE_DENSITY,16,4,1,2,0,false,1,true);
  check(PROJECTILE_THREAT,16,4,1,2,0,false,1,false);
  check(UNFAVORABLE_EXCHANGE,17,3,1.9f,2,0,false,0,false);
  check(CONTINUE,17,3,2,2,0,false,0,false);
  check(CONTINUE,17,3,1,1,0,false,0,false);
  check(CONTINUE,18,2,1,2,0,false,0,false);
  check(CONTINUE,17,3,0,2,0,false,0,false);
  System.out.println("CombatRiskSmoke OK (11 cases)");
 }
}
