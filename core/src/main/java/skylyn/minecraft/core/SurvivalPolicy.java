package skylyn.minecraft.core;
public final class SurvivalPolicy {
 public enum Action { WAIT, RETREAT, FIGHT, EAT, FOOD, WOOD, PRODUCE, EXPLORE }
 public static Action choose(boolean busy,boolean danger,boolean weak,boolean melee,int hunger,boolean food,int wood,boolean table){
  if(busy)return Action.WAIT;
  if(danger)return weak||!melee?Action.RETREAT:Action.FIGHT;
  if(hunger<=14&&food)return Action.EAT;
  if(hunger<=14)return Action.FOOD;
  if(wood<1&&!table)return Action.WOOD;
  if(!table)return Action.PRODUCE;
  return Action.EXPLORE;
 }
 public static int eat(int hunger,int nutrition){return Math.min(20,Math.max(0,hunger)+Math.max(0,nutrition));}
}
