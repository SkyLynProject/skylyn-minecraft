package skylyn.minecraft.core;
import java.util.*;
/** Supported nutritional stock, not a prediction of actual survival. */
public final class ReserveAdvisor {
 public static long units(Map<String,Integer> stock,Map<String,Integer> effects){
  long total=0;
  for(var e:stock.entrySet()){
   int effect=effects.getOrDefault(e.getKey(),0);
   if(e.getValue()<0||effect<0)throw new IllegalArgumentException();
   total=Math.addExact(total,Math.multiplyExact((long)e.getValue(),effect));
  }
  return total;
 }
 public static long target(long horizonTicks,long ticksPerUnit,long buffer){
  if(horizonTicks<0||ticksPerUnit<=0||buffer<0)throw new IllegalArgumentException();
  return Math.addExact(horizonTicks/ticksPerUnit+(horizonTicks%ticksPerUnit==0?0:1),buffer);
 }
}
