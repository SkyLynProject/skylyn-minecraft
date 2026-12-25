package skylyn.minecraft.core;
/** Current research policy, not a vanilla farming rule. */
public final class SurvivalDevelopment {
 private SurvivalDevelopment(){}
 /** A natural-water start needs no iron bucket. Observed water is an
  * opportunity to investigate, not a claim that a safe plot exists.
  * The host still checks each plot's actual hydration and access. */
 public static int plotTarget(boolean actualBucket,boolean observedWater,int desired,int existing){
   if(desired<0||existing<0)throw new IllegalArgumentException();
   return actualBucket||observedWater?Math.max(desired,existing):existing;
 }
 public static int plotTarget(boolean actualBucket,int desired,int existing){
   return plotTarget(actualBucket,false,desired,existing);
 }
 public static int resourceLimit(int observedStem){return Math.max(6,Math.min(8,observedStem));}
}
