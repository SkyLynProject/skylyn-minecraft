package skylyn.minecraft.core;
/** Current research policy, not a vanilla farming rule. */
public final class SurvivalDevelopment {
 private SurvivalDevelopment(){}
 public static int plotTarget(boolean actualBucket,int desired,int existing){
   if(desired<0||existing<0)throw new IllegalArgumentException();
   return actualBucket?Math.max(desired,existing):existing;
 }
 public static int resourceLimit(int observedStem){return Math.max(6,Math.min(8,observedStem));}
}
