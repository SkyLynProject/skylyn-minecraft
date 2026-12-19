package skylyn.minecraft.core;
import java.util.*;
/** Actual tool evidence must be supplied by host; no inferred tier from item name. */
public final class ToolAdvisor {
 public record Tool(String item,int slot,double speed,boolean harvestable,int durability,boolean damageable){}
 /** Required slot is a hard method constraint; reserve slots are soft preferences.
  * Empty required slot delegates selection to the tool using native evidence. */
 public record Policy(OptionalInt requiredSlot,Set<Integer> reserveSlots){
   public Policy{Objects.requireNonNull(requiredSlot);reserveSlots=Set.copyOf(reserveSlots);}
   public static Policy delegated(){return new Policy(OptionalInt.empty(),Set.of());}
 }
 public static Optional<Tool> choose(List<Tool> tools,double hardness){return choose(tools,hardness,Policy.delegated());}
 public static Optional<Tool> choose(List<Tool> tools,double hardness,Policy policy){
   if(!Double.isFinite(hardness)||hardness<0)return Optional.empty();
   return tools.stream().filter(t->t.harvestable&&Double.isFinite(t.speed)&&t.speed>0&&(!t.damageable||t.durability>0))
     .filter(t->policy.requiredSlot().isEmpty()||t.slot()==policy.requiredSlot().getAsInt())
     .min(Comparator.comparing((Tool t)->policy.reserveSlots().contains(t.slot())).thenComparingDouble(t->Math.ceil(hardness*30/t.speed)).thenComparing(Comparator.comparingInt(Tool::durability).reversed()).thenComparingInt(Tool::slot));
 }
}
