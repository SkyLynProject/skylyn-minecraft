package skylyn.minecraft.core;
import java.util.*;
/** Restricted vanilla acquisition evidence; tool feasibility is checked by host. */
public final class AcquisitionRules {
 private static final Map<String,Set<String>> RULES=Map.of(
 "minecraft:oak_log",Set.of("minecraft:oak_log"),
 "minecraft:cobblestone",Set.of("minecraft:stone","minecraft:cobblestone"),
 "minecraft:coal",Set.of("minecraft:coal_ore","minecraft:deepslate_coal_ore"),
 "minecraft:raw_iron",Set.of("minecraft:iron_ore","minecraft:deepslate_iron_ore"));
 public static boolean supported(String item){return RULES.containsKey(item);}
 public static boolean matches(String item,String block){return RULES.getOrDefault(item,Set.of()).contains(block);}
}
