import java.util.*;
import skylyn.minecraft.core.SupportMaterialAdvisor;

/** Same deterministic workload on original and candidate classes.
 * Local L0 microbenchmark only; no native tick or FPS claim. */
public final class SupportBudgetCost {
 private static volatile long sink;
 private static final List<String> KEYS=List.of("minecraft:coarse_dirt","minecraft:dirt","minecraft:netherrack",
     "minecraft:cobblestone","minecraft:cobbled_deepslate","minecraft:end_stone");
 private static List<Map<String,Integer>> inputs(){
   var rng=new Random(19970823L);
   var out=new ArrayList<Map<String,Integer>>();
   for(int i=0;i<257;i++){
     var m=new HashMap<String,Integer>();
     for(String key:KEYS)if(rng.nextBoolean())m.put(key,rng.nextInt(65));
     m.put("minecraft:sand",64);
     out.add(Map.copyOf(m));
   }
   return List.copyOf(out);
 }
 private static long query(List<Map<String,Integer>> inputs,int count){
   long check=0;
   for(int i=0;i<count;i++){
     var stock=inputs.get(i%inputs.size());
     check=check*31+SupportMaterialAdvisor.stock(stock);
     check=check*31+SupportMaterialAdvisor.deficit(stock);
     for(var key:SupportMaterialAdvisor.materials())check=check*31+SupportMaterialAdvisor.retain(key,stock);
   }
   sink=check;return check;
 }
 public static void main(String[] args){
   int iterations=args.length==0?100000:Integer.parseInt(args[0]);
   var inputs=inputs();
   for(int i=0;i<4;i++)query(inputs,Math.max(10000,iterations/3));
   long[] samples=new long[5];long digest=0;
   for(int i=0;i<samples.length;i++){
     long start=System.nanoTime();digest=query(inputs,iterations);samples[i]=System.nanoTime()-start;
   }
   Arrays.sort(samples);
   System.out.printf(Locale.ROOT,"queries=%d digest=%016x median_ms=%.3f min_ms=%.3f max_ms=%.3f%n",
      iterations,sink,samples[2]/1e6,samples[0]/1e6,samples[4]/1e6);
   if(sink!=digest)throw new AssertionError();
 }
}
