package skylyn.minecraft.core;
import java.util.*;
/** Actual tool evidence must be supplied by host; no inferred tier from item name. */
public final class ToolAdvisor {
 public record Tool(String item,int slot,double speed,boolean harvestable,int durability,boolean damageable){}
 public static Optional<Tool> choose(List<Tool> tools,double hardness){
   if(!Double.isFinite(hardness)||hardness<0)return Optional.empty();
   return tools.stream().filter(t->t.harvestable&&Double.isFinite(t.speed)&&t.speed>0&&(!t.damageable||t.durability>0))
     .min(Comparator.comparingDouble((Tool t)->Math.ceil(hardness*30/t.speed)).thenComparing(Comparator.comparingInt(Tool::durability).reversed()).thenComparingInt(Tool::slot));
 }
}
