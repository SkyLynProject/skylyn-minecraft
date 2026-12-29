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
 /** A small dry-wheat pilot is optional, not an immediate nutrition source.
  * No new dry plots once one exists; normal wet expansion still uses native checks. */
 public static int earlyPlotTarget(boolean bucket,boolean freshWater,int desired,int existing,int previousTarget,boolean pilotReady){
   if(desired<0||existing<0||previousTarget<0)throw new IllegalArgumentException("plots");
   if(bucket||freshWater)return Math.max(desired,existing);
   if(existing>0)return Math.max(existing,Math.min(desired,previousTarget));
   return pilotReady?Math.min(1,desired):0;
 }
 public static boolean dryPilot(boolean full,boolean bucket,boolean freshWater,int existing,int target,
                                boolean seed,boolean hoe,boolean clearCrop){
   return full&&!bucket&&!freshWater&&existing==0&&target>0&&seed&&hoe&&clearCrop;
 }
 public static int resourceLimit(int observedStem){return Math.max(6,Math.min(8,observedStem));}
}
