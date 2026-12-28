package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/** Explicit delegated technology objective. Observed capabilities are supplied by Host;
 * this class grants no leases, creates no items, and does not infer geology. */
public final class TechnologyProgress {
 private TechnologyProgress(){}
 public enum Stage { TABLE, WOOD, STONE, FURNACE, IRON, COMPLETE }
 public static final String IRON_PICK = "minecraft:iron_pickaxe";
 private static final int FURNACE_COBBLESTONE_COUNT = 8;
 public static Stage stage(boolean table,boolean basic,boolean stoneTier,boolean furnace,boolean ironPick){
   if(ironPick)return Stage.COMPLETE;
   if(!table)return Stage.TABLE;
   if(!basic)return Stage.WOOD;
   if(!stoneTier)return Stage.STONE;
   if(!furnace)return Stage.FURNACE;
   return Stage.IRON;
 }
 public static Optional<Goal> goal(Stage s){
   return switch(s){
     case TABLE -> Optional.of(new Goal(Purpose.FACILITY,"table",1,105,false,1,1));
     case WOOD -> Optional.of(new Goal(Purpose.EQUIP,"basic_pick",1,88,false,1,1));
     case STONE -> Optional.of(new Goal(Purpose.EQUIP,"pick",1,87,false,1,1));
     case FURNACE -> Optional.of(new Goal(Purpose.FACILITY,"furnace",1,88,false,1,1));
     case IRON -> Optional.of(new Goal(Purpose.EQUIP,"iron_pickaxe",1,88,false,1,1));
     case COMPLETE -> Optional.empty();
   };
 }
 public static boolean mineGoal(Goal g){
   return g.key().equals("EQUIP:pick")||g.key().equals("FACILITY:furnace")||g.key().equals("EQUIP:iron_pickaxe");
 }
 public static Optional<String> pickRoot(Goal g){
   return switch(g.key()){
     case "EQUIP:basic_pick" -> Optional.of("minecraft:wooden_pickaxe");
     case "EQUIP:pick" -> Optional.of("minecraft:stone_pickaxe");
     case "EQUIP:iron_pickaxe" -> Optional.of(IRON_PICK);
     default -> Optional.empty();
   };
 }
 public static int mineralDeficit(Stage stage,Map<String,Integer> stock){
   int cobble=stock.getOrDefault("minecraft:cobblestone",0);
   int ingots=stock.getOrDefault("minecraft:iron_ingot",0);
   return switch(stage){
     case STONE -> Math.max(0,3-cobble);
     case FURNACE -> furnacePrepared(stock)?0:Math.max(0,FURNACE_COBBLESTONE_COUNT-cobble);
     case IRON -> Math.max(0,3-ingots-stock.getOrDefault("minecraft:raw_iron",0))
       +(ingots<3&&stock.getOrDefault("minecraft:coal",0)==0?1:0);
     default -> 0;
   };
 }
 public static boolean neededMineral(Stage stage,String item,Map<String,Integer> stock){
   if(stage==Stage.STONE||stage==Stage.FURNACE)
     return item.equals("minecraft:cobblestone")&&mineralDeficit(stage,stock)>0;
   if(stage!=Stage.IRON)return false;
   int ingots=stock.getOrDefault("minecraft:iron_ingot",0);
   return item.equals("minecraft:raw_iron")&&ingots+stock.getOrDefault(item,0)<3
     ||item.equals("minecraft:coal")&&ingots<3&&stock.getOrDefault(item,0)==0;
 }
 /** R2 production focus: under TECHNOLOGY FACILITY:furnace at stage FURNACE, ordinary
  * material acquisition is limited to the native recipe's needed mineral (cobblestone)
  * while a real deficit exists. Other profiles, stages and action kinds are unchanged. */
 public static boolean furnaceGoal(Goal goal){
   return goal!=null&&goal.purpose()==Purpose.FACILITY&&"furnace".equals(goal.subject());
 }
 /** Cheap scope check: callers need not stage inventory or inspect tools for unrelated offers. */
 public static boolean furnaceMaterialRelevant(boolean technology,Goal goal,WorkDirector.Kind kind,String item,String role){
   return technology&&furnaceGoal(goal)&&item!=null
       &&(kind==WorkDirector.Kind.ACQUIRE||kind==WorkDirector.Kind.PICKUP||kind==WorkDirector.Kind.HAUL)
       &&("materials".equals(role)||"minerals".equals(role)||"furnace".equals(role));
 }
 public static boolean furnaceMaterialAllowed(boolean technology,Goal goal,Stage stage,WorkDirector.Kind kind,String item,String role,Map<String,Integer> stock){
   return stage!=Stage.FURNACE||!furnaceMaterialRelevant(technology,goal,kind,item,role)
       ||neededMineral(Stage.FURNACE,item,stock);
 }
 /** A physical carried furnace satisfies material preparation, not the placement goal. */
 public static boolean furnacePrepared(Map<String,Integer> stock){
   return stock.getOrDefault("minecraft:furnace",0)>0;
 }
 /** Absolute personal stock target, not a missing quantity. The same floor is used by
  * surplus/support advice and ordinary warehouse withdrawal; a deficit is 8 minus held.
  * Release the material target once the furnace item actually exists. The FACILITY goal
  * remains active until placement is observed. Native safety/return placement still
  * requires its existing authority, actual stock and physical receipt. */
 public static int furnaceRetention(boolean technology,Stage stage,String item,Map<String,Integer> stock,boolean safetyUse){
   if(safetyUse||!technology||stage!=Stage.FURNACE||!"minecraft:cobblestone".equals(item))return 0;
   return furnacePrepared(stock)?0:FURNACE_COBBLESTONE_COUNT;
 }
 /** A furnace recipe's own local/advice retention must also yield to an authorized safety
  * terrain action; unrelated mission requirements and other profiles still apply. */
 public static boolean bypassFurnaceRecipeRetention(boolean technology,Goal goal,String item,boolean safetyUse){
   return safetyUse&&technology&&furnaceGoal(goal)&&"minecraft:cobblestone".equals(item);
 }
 /** Keep native recipe identity but prefer/require cobblestone for this requested path. */
 public static Optional<RuleCatalog.Recipe> cobbleRecipe(RuleCatalog.Recipe r){
   int required=r.output().equals("minecraft:stone_pickaxe")?3:r.output().equals("minecraft:furnace")?FURNACE_COBBLESTONE_COUNT:0;
   if(required==0||r.station().equals("furnace"))return Optional.empty();
   var selected=new ArrayList<RuleCatalog.Ingredient>();int total=0;
   for(var input:r.inputs()){
     if(input.alternatives().contains("minecraft:cobblestone")){
       selected.add(new RuleCatalog.Ingredient(Set.of("minecraft:cobblestone"),input.count()));total+=input.count();
     }else selected.add(input);
   }
   return total==required?Optional.of(new RuleCatalog.Recipe(r.id(),selected,r.output(),r.count(),r.station())):Optional.empty();
 }
 /** Narrow the native-derived heat alternatives for this requested objective only.
  * A result remains subject to original recipe ID and native verification. */
 public static Optional<RuleCatalog.Recipe> coalIron(RuleCatalog.Recipe r){
   if(!r.station().equals("furnace")||!r.output().equals("minecraft:iron_ingot")||r.inputs().size()!=2)return Optional.empty();
   var in=r.inputs().get(0);var fuel=r.inputs().get(1);
   if(!in.alternatives().contains("minecraft:raw_iron")||!fuel.alternatives().contains("minecraft:coal")||fuel.count()!=1||in.count()!=r.count())return Optional.empty();
   return Optional.of(new RuleCatalog.Recipe(r.id(),List.of(new RuleCatalog.Ingredient(Set.of("minecraft:raw_iron"),in.count()),
       new RuleCatalog.Ingredient(Set.of("minecraft:coal"),fuel.count())),r.output(),r.count(),r.station()));
 }
}
