package skylyn.minecraft.core;
public final class SurvivalVitalsSmoke{
 public static void main(String[] args){
  float hp=20;
  for(int i=0;i<1000;i++)hp-=SurvivalVitals.starvationDamage(0,hp);
  assert hp==2;
  assert SurvivalVitals.starvationDamage(0,2.5f)==.5f;
  assert SurvivalVitals.starvationDamage(0,1)==0;
  assert SurvivalVitals.starvationDamage(1,20)==0;
  assert SurvivalVitals.mayRegenerate(20,2,20,true);
  assert SurvivalVitals.mayRegenerate(18,2,20,true);
  assert !SurvivalVitals.mayRegenerate(17,2,20,true);
  assert !SurvivalVitals.mayRegenerate(20,2,20,false);
  assert !SurvivalVitals.mayRegenerate(20,0,20,true);
  assert !SurvivalVitals.mayRegenerate(20,20,20,true);
  System.out.println("PASS: starvation floor and food-dependent regeneration");
 }
}
