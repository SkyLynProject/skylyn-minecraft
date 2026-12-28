package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** Player-selected group scope. Safety/guard remains standing self-preservation, not a win objective. */
public enum DelegationProfile {
 FULL, PRODUCTION, FOOD, LOGISTICS, EXPLORATION, GUARD, TECHNOLOGY;
 public static Optional<DelegationProfile> parse(String text){try{return Optional.of(valueOf(text.toUpperCase(Locale.ROOT)));}catch(IllegalArgumentException|NullPointerException e){return Optional.empty();}}
 public boolean permits(Goal goal){
  return switch(this){
   case FULL -> true;
   case PRODUCTION -> switch(goal.purpose()){case FACILITY,EQUIP,SUPPLY,DELIVER,RECOVER,CULTIVATE,INSPECT,INFRASTRUCTURE,REBALANCE,PLAYER_AID,REFOREST,HUSBANDRY -> true;default -> false;};
   case FOOD -> switch(goal.purpose()){
    case CULTIVATE,HUSBANDRY -> true;
    case PLAYER_AID -> PlayerAidAdvisor.category(goal.subject()).equals("food");
    case SUPPLY,DELIVER,INSPECT -> goal.subject().equals("food");
    case FACILITY -> goal.subject().equals("table")||WarehouseNetwork.category(goal.subject()).equals("food");
    case RECOVER -> goal.subject().equals("food");
    default -> false;
   };
   case LOGISTICS -> goal.purpose()==Purpose.DELIVER||goal.purpose()==Purpose.RECOVER||goal.purpose()==Purpose.INSPECT||goal.purpose()==Purpose.REBALANCE||goal.purpose()==Purpose.PLAYER_AID;
   // Voluntary, narrowly delegated technology development. Existing profiles unchanged.
   case TECHNOLOGY -> switch(goal.purpose()){
    case FACILITY -> Set.of("table","furnace").contains(goal.subject());
    case EQUIP -> Set.of("basic_pick","pick","iron_pickaxe").contains(goal.subject());
    case SUPPLY -> Set.of("food","terrain").contains(goal.subject());
    case SURVEY -> true;
    case INFRASTRUCTURE -> Set.of("access","lighting","escape").contains(goal.subject());
    default -> false;
   };
   case EXPLORATION -> goal.purpose()==Purpose.SURVEY;
   case GUARD -> false;
  };
 }
 public List<Goal> filter(Collection<Goal> goals){return goals.stream().filter(this::permits).toList();}
}
