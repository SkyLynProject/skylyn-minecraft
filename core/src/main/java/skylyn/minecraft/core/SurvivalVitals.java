package skylyn.minecraft.core;
/** Actor survival policy: starvation may injure but never consume the final full heart.
 * This is an Actor adaptation, not a replacement for vanilla Player FoodData. */
public final class SurvivalVitals {
 private SurvivalVitals(){}
 public static final float STARVATION_FLOOR=2.0f;
 public static float starvationDamage(int hunger,float health){
   return hunger==0&&Float.isFinite(health)?Math.max(0,Math.min(1,health-STARVATION_FLOOR)):0;
 }
 public static boolean mayRegenerate(int hunger,float health,float maximum,boolean enabled){
   return enabled&&hunger>=18&&health>0&&health<maximum;
 }
}
