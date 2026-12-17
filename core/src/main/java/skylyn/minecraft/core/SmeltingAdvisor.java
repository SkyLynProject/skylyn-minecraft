package skylyn.minecraft.core;
/** Fuel estimate from supplied rule evidence; not a claim of actual cooking. */
public final class SmeltingAdvisor {
 public record Estimate(long cookingTicks,long fuelItems,long unusedBurnTicks){}
 public static Estimate estimate(int count,int cookTicks,int burnTicks,int remainingBurn){
   if(count<1||cookTicks<1||burnTicks<1||remainingBurn<0)throw new IllegalArgumentException();
   long total=(long)count*cookTicks, deficit=Math.max(0,total-remainingBurn);
   long fuel=(deficit+burnTicks-1)/burnTicks;
   return new Estimate(total,fuel,remainingBurn+fuel*burnTicks-total);
 }
}
