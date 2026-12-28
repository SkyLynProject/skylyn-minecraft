package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/** L1 development focus and L2 shared admission limits. These are research
 * policy, not recipes, guaranteed jobs, reserved workers or action permits.
 * Existing commitments are not revoked when a limit shrinks. */
public record DevelopmentBudget(Stage stage, boolean foodPressure, Map<Lane,Integer> limits) {
 public enum Stage { FOUNDATION, STONE, ESTABLISHED }
 public enum Lane { FOUNDATIONS, FOOD, MINING, BUILDING, FARMING, EXPLORATION, LOGISTICS, DEFENSE, ADVANCED }
 public DevelopmentBudget {
  Objects.requireNonNull(stage);limits=Map.copyOf(limits);
  if(limits.size()!=Lane.values().length||limits.values().stream().anyMatch(v->v<0))throw new IllegalArgumentException("lane limits");
 }
 private static int share(int n,int divisor){return 1+(n-1)/divisor;}
 public static DevelopmentBudget assess(int members,boolean tableRegistered,int basicTools,int oreTools,int hungryWithoutFood){
  if(members<1||basicTools<0||basicTools>members||oreTools<0||oreTools>members||hungryWithoutFood<0||hungryWithoutFood>members)throw new IllegalArgumentException("population evidence");
  var stage=!tableRegistered||basicTools==0?Stage.FOUNDATION:oreTools==0?Stage.STONE:Stage.ESTABLISHED;
  boolean pressure=hungryWithoutFood>=share(members,4);
  var caps=new EnumMap<Lane,Integer>(Lane.class);
  caps.put(Lane.FOUNDATIONS,share(members,stage==Stage.FOUNDATION?2:3));
  caps.put(Lane.FOOD,share(members,pressure?2:4));
  caps.put(Lane.MINING,basicTools==0?0:Math.min(basicTools,share(members,stage==Stage.ESTABLISHED?3:4)));
  caps.put(Lane.BUILDING,share(members,stage==Stage.FOUNDATION?8:4));
  caps.put(Lane.FARMING,stage==Stage.ESTABLISHED&&!pressure?share(members,4):1);
  caps.put(Lane.EXPLORATION,share(members,4));
  caps.put(Lane.LOGISTICS,share(members,4));
  caps.put(Lane.DEFENSE,share(members,4));
  caps.put(Lane.ADVANCED,stage==Stage.FOUNDATION?0:share(members,8));
  return new DevelopmentBudget(stage,pressure,caps);
 }
 /** Escape and explicit player requests are outside ordinary development caps. */
 public static Optional<Lane> lane(Goal g){
  if(g.key().equals("INFRASTRUCTURE:escape")||g.purpose()==Purpose.PLAYER_AID)return Optional.empty();
  return Optional.of(switch(g.purpose()){
   case SUPPLY -> switch(g.subject()){
    case "food" -> Lane.FOOD;
    case "minerals" -> Lane.MINING;
    case "materials","tools" -> Lane.FOUNDATIONS;
    case "terrain" -> Lane.BUILDING;
    default -> Lane.ADVANCED;
   };
   case EQUIP -> switch(g.subject()){
    case "basic_pick","pick" -> Lane.FOUNDATIONS;
    case "weapon","shield","ranged","chest_armor" -> Lane.DEFENSE;
    default -> Lane.ADVANCED;
   };
   case FACILITY -> switch(WarehouseNetwork.category(g.subject())){
    case "table","materials" -> Lane.FOUNDATIONS;
    case "furnace" -> Lane.MINING;
    case "food","minerals","general" -> Lane.LOGISTICS;
    default -> Lane.ADVANCED;
   };
   case INFRASTRUCTURE -> Lane.BUILDING;
   case CULTIVATE,HUSBANDRY -> Lane.FARMING;
   case REFOREST -> Lane.FOUNDATIONS;
   case SURVEY -> Lane.EXPLORATION;
   case DELIVER,RECOVER,INSPECT,REBALANCE -> Lane.LOGISTICS;
   case PLAYER_AID -> throw new AssertionError();
  });
 }
 public boolean available(Goal requested,Collection<SettlementCommitments.Mission> active){
  var lane=lane(requested);if(lane.isEmpty())return true;
  return active.stream().filter(m->lane(m.goal()).equals(lane)).count()<limits.get(lane.get());
 }
 /** Existing plots remain eligible for maintenance. Natural water may enable
  * an early pilot without a bucket, but hunger does not imply instant crops. */
 public int plotTarget(int feasibleTarget,int existing){
  if(feasibleTarget<existing||existing<0)throw new IllegalArgumentException("plots");
  return stage==Stage.ESTABLISHED&&!foodPressure?feasibleTarget:Math.max(existing,Math.min(2,feasibleTarget));
 }
 public Goal focus(Goal g){
  int priority=g.priority();
  if(foodPressure&&g.key().equals("SUPPLY:food"))priority=Math.max(priority,90);
  if(priority==g.priority())return g;
  return new Goal(g.purpose(),g.subject(),g.quantity(),priority,g.delivery(),g.concurrency(),g.ceiling());
 }
 public int cultivationPriority(int proposed,boolean mature){
  return mature||stage==Stage.ESTABLISHED&&!foodPressure?proposed:Math.min(70,proposed);
 }
}
