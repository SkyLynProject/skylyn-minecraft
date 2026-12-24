package skylyn.minecraft.core;
import java.util.*;
public final class SurvivalEngineering {
 private SurvivalEngineering(){}
 private static final Set<String> MATERIALS=Set.of("minecraft:cobblestone","minecraft:oak_planks","minecraft:spruce_planks","minecraft:birch_planks","minecraft:jungle_planks","minecraft:acacia_planks","minecraft:dark_oak_planks","minecraft:mangrove_planks","minecraft:cherry_planks");
 public static boolean isShelterMaterial(String item){return MATERIALS.contains(item);}
 public static String shelterMaterial(Map<String,Integer> actual){
   return actual.entrySet().stream().filter(e->isShelterMaterial(e.getKey())&&e.getValue()>0)
      .sorted(Comparator.<Map.Entry<String,Integer>>comparingInt(Map.Entry::getValue).reversed().thenComparing(Map.Entry::getKey)).map(Map.Entry::getKey).findFirst().orElse("minecraft:cobblestone");
 }
 public static boolean riskTime(long day){long t=Math.floorMod(day,24000);return t>=11000&&t<23000;}
 public static int shelterPriority(long day){return riskTime(day)?88:72;}
 public static int lightPriority(long day){return riskTime(day)?91:74;}
}
