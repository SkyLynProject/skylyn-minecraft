package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
/** L0 optional professional-tool preparation. Native host supplies work, tool
 * effectiveness and recipe evidence; these are suggestions, not authority. */
public final class WorkToolAdvisor {
 private WorkToolAdvisor(){}
 public static final int MAX_CRAFTS=4;
 public enum Role { FORESTRY, EARTHWORK }
 public static Optional<Role> role(String goal){return switch(goal){
  case "SUPPLY:materials" -> Optional.of(Role.FORESTRY);
  case "SUPPLY:terrain" -> Optional.of(Role.EARTHWORK);
  default -> Optional.empty();
 };}
 public static List<String> targets(Role role){return switch(role){
  case FORESTRY -> List.of("minecraft:stone_axe","minecraft:wooden_axe");
  case EARTHWORK -> List.of("minecraft:stone_shovel","minecraft:wooden_shovel");
 };}
 /** Keep using any supported effective tool, including worn tools with one use
  * left. The host must determine native effectiveness, not infer it from names. */
 public static boolean effective(boolean supported,double speed,boolean harvestable){
  return supported&&harvestable&&Double.isFinite(speed)&&speed>1;
 }
 public static List<Root> roots(String goal,int priority,int hunger,int remaining,boolean workObserved,boolean table,boolean ready,Predicate<String> nativeRecipe){
  var role=role(goal);if(role.isEmpty()||hunger<=7||remaining<=0||!workObserved||!table||ready)return List.of();
  return targets(role.orElseThrow()).stream().filter(nativeRecipe).map(item->new Root(goal,item,1,priority,true)).toList();
 }
 /** A complete, short held-stock crafting suffix only. No speculative resource
  * expeditions, heating, or partial preparations for these optional tools. */
 public static boolean completePreparation(Advice a){
  return a!=null&&a.status()==Status.FOUND&&!a.steps().isEmpty()&&a.steps().size()<=MAX_CRAFTS
    &&a.steps().stream().allMatch(s->s.mode()==Mode.CRAFT);
 }
 public static boolean professionalPreparation(Advice a,String goal){
  return a!=null&&a.root().heldCraftOnly()&&a.root().goal().equals(goal)&&role(goal).filter(r->targets(r).contains(a.root().item())).isPresent()
    &&completePreparation(a);
 }
}
