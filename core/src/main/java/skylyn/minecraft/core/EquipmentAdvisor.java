package skylyn.minecraft.core;
import java.util.*;

/** Conservative vanilla trial policy; no equipment mutation, authority or damage prediction. */
public final class EquipmentAdvisor {
 private EquipmentAdvisor(){}
 public record Weapon(int slot,String item,int remaining,int maximum){
  public Weapon{Objects.requireNonNull(item);if(slot< -1||remaining<0||maximum<1||remaining>maximum)throw new IllegalArgumentException();}
 }
 // Ordered by practical melee tier, not a claim about exact damage, enchantments or DPS.
 public static int tier(String item){
  return switch(item){
   case "minecraft:wooden_sword","minecraft:golden_sword" -> 1;
   case "minecraft:stone_sword" -> 2;
   case "minecraft:iron_sword" -> 3;
   case "minecraft:diamond_sword" -> 4;
   case "minecraft:netherite_sword" -> 5;
   default -> 0;
  };
 }
 public static boolean usable(int remaining){return remaining>0;}
 public static boolean ready(int remaining){return remaining>=8;}
 public static Optional<Weapon> choose(List<Weapon> weapons){
  return weapons.stream().filter(w->tier(w.item())>0&&usable(w.remaining()))
    .max(Comparator.comparing((Weapon w)->ready(w.remaining()))
      .thenComparingInt(w->tier(w.item())).thenComparingInt(Weapon::remaining)
      .thenComparingInt(w->w.slot()==-1?1:0).thenComparingInt(w->-w.slot()));
 }
 public record Coverage(int shields,int chestArmor){}
 public static Coverage coverage(int members,int threatened,boolean ironAvailable){
  if(members<1||threatened<0)throw new IllegalArgumentException();
  if(!ironAvailable)return new Coverage(0,0);
  return new Coverage(Math.min(members,Math.max(1,(members+7)/8+Math.min(threatened,2))),
    Math.min(members,Math.max(1,(members+15)/16+Math.min(threatened,2))));
 }
 /** One nearby contact can have at most two simultaneous self-defense participants.
  * Does not override individual risk, line of sight, authority, or threat density. */
 public static boolean defenseSlot(int sameTarget,int total,int members){
  return sameTarget<2&&total<Math.max(1,(members+3)/4);
 }
}
