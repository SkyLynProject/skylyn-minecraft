package skylyn.minecraft.core;
public class SmeltingSmoke {
 public static void main(String[] args){
   var a=SmeltingAdvisor.estimate(8,200,1600,0);
   if(a.fuelItems()!=1||a.cookingTicks()!=1600||a.unusedBurnTicks()!=0)throw new AssertionError();
   var b=SmeltingAdvisor.estimate(9,200,1600,0);
   if(b.fuelItems()!=2||b.unusedBurnTicks()!=1400)throw new AssertionError();
   if(SmeltingAdvisor.estimate(1,200,1600,300).fuelItems()!=0)throw new AssertionError();
   System.out.println("PASS: fuel rounding, remaining burn, cooking duration");
 }
}
