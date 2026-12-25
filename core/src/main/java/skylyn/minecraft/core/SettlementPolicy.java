package skylyn.minecraft.core;
import java.util.*;
/** Experimental settlement-specific L0 demand advice, L1 goal portfolio and L3 scope check.
 * No host APIs. Thresholds are configurable research policy, not game mechanics. */
public final class SettlementPolicy {
 public enum Purpose { FACILITY, EQUIP, SUPPLY, DELIVER, RECOVER, SURVEY, INFRASTRUCTURE, INSPECT, CULTIVATE, REBALANCE, PLAYER_AID, REFOREST, HUSBANDRY }
 public record Goal(Purpose purpose,String subject,int quantity,int priority,boolean delivery,int concurrency,int ceiling) {
  public Goal { Objects.requireNonNull(purpose); Objects.requireNonNull(subject); if(quantity<1||concurrency<1||ceiling<quantity)throw new IllegalArgumentException(); }
  public Goal(Purpose purpose,String subject,int quantity,int priority,boolean delivery,int concurrency){this(purpose,subject,quantity,priority,delivery,concurrency,Integer.MAX_VALUE);}
  public String key(){return purpose+":"+subject;}
 }
 public record Demand(int required,int available,int reserved) {
  public Demand {if(required<0||available<0||reserved<0||reserved>available)throw new IllegalArgumentException();}
  public int free(){return available-reserved;}
  public int deficit(){return Math.max(0,required-free());}
  public int surplus(){return Math.max(0,free()-required);}
 }
 // L0: a demand-relative personal retention rule. No fixed per-item inventory floor.
 public static int excess(int stock,int personalDemand,int limit){return Math.min(Math.max(0,limit),new Demand(Math.max(0,personalDemand),Math.max(0,stock),0).surplus());}
 /** Absolute targets, not a captured increment to repeat at arrival.
  * Integer.MAX_VALUE personal floor means non-transferable, not a desire
  * to fill the inventory. Explicit scoped requests retain their own target. */
 public static int withdrawalNeed(int held,int personalTarget,int scopedTarget){
   if(held<0||personalTarget<0||scopedTarget<0)throw new IllegalArgumentException();
   int personal=personalTarget==Integer.MAX_VALUE?0:Math.max(0,personalTarget-held);
   return Math.max(personal,Math.max(0,scopedTarget-held));
 }
 public static int foodUnits(int nutrition,int heldOtherNutrition,int need){
  if(nutrition<=0)return 0;return Math.max(0,(Math.max(0,need-heldOtherNutrition)+nutrition-1)/nutrition);
 }
 public static int nutritionNeed(int hunger,int reserve){return Math.max(0,20-hunger)+Math.max(0,reserve);}
 /** L1: authorize a portfolio, not a sequence of actions. Inventory is confirmed shared stock;
  * actors' retained stocks are not spendable by other actors. */
 public static List<Goal> portfolio(int members,Set<String> facilities,Map<String,Integer> available,Set<String> cargo){
  return portfolio(members,facilities,available,cargo,Set.of(),Map.of());
 }
 public static List<Goal> portfolio(int members,Set<String> facilities,Map<String,Integer> available,Set<String> cargo,Set<String> stale,Map<String,Integer> required){
  int n=Math.max(1,members),parallel=Math.max(1,(n+2)/3);
  var goals=new ArrayList<Goal>();
  for(String role:List.of("table","materials","minerals","food","furnace","general")){
   if(!facilities.contains(role)&&(!role.equals("general")||cargo.contains(role)))goals.add(new Goal(Purpose.FACILITY,role,1,role.equals("table")?105:role.equals("materials")?92:role.equals("furnace")?53:64,false,1));
  }
  goals.add(new Goal(Purpose.EQUIP,"pick",1,88,false,parallel));
  goals.add(new Goal(Purpose.EQUIP,"weapon",1,63,false,parallel));
  for(String role:List.of("food","materials","minerals","general")){
   boolean has=facilities.contains(role);
   if(has&&stale.contains(role))goals.add(new Goal(Purpose.INSPECT,role,1,80,false,1));
   if(has&&cargo.contains(role))goals.add(new Goal(Purpose.DELIVER,role,1,95,true,n));
   // Stop strategic stock expansion at a finite trial reserve of two units per member.
   var d=new Demand(Math.max(0,required.getOrDefault(role,n*2)),Math.max(0,available.getOrDefault(role,0)),0);
   if(!role.equals("general")&&d.deficit()>0&&!stale.contains(role))goals.add(new Goal(Purpose.SUPPLY,role,Math.min(4,d.deficit()),role.equals("food")?76:role.equals("materials")?72:60,has,parallel,d.deficit()));
   goals.add(new Goal(Purpose.RECOVER,role,1,82,false,n));
  }
  goals.add(new Goal(Purpose.INFRASTRUCTURE,"access",1,56,false,parallel));
  goals.add(new Goal(Purpose.SURVEY,"frontier",1,10,false,Math.max(1,(n+3)/4)));
  return List.copyOf(goals);
 }
 public static Optional<Goal> cultivate(int members,int desiredPlots,int planted){
  int missing=Math.max(0,desiredPlots-planted);return missing==0?Optional.empty():Optional.of(new Goal(Purpose.CULTIVATE,"food",Math.min(2,missing),79,false,Math.max(1,(members+3)/4),missing));
 }
 /** A host summarizes L0's locally admissible offers. L3 cannot change its purpose. */
 public record Option(WorkDirector.Kind kind,String role,String product,boolean taking,boolean prerequisite) {
  public Option {Objects.requireNonNull(kind);}
 }
 public static boolean safety(Option o){return switch(o.kind()){case DEFEND,EVADE,EAT -> true;default -> false;};}
 public static boolean allows(Goal g,Option o){
  if(safety(o))return true;
  if("player-aid".equals(o.product())||g.purpose()==Purpose.PLAYER_AID)return g.purpose()==Purpose.PLAYER_AID&&o.kind()==WorkDirector.Kind.HAUL&&"player-aid".equals(o.product())&&Objects.equals(PlayerAidAdvisor.category(g.subject()),o.role());
  if("warehouse-relay".equals(o.product())||g.purpose()==Purpose.REBALANCE)return g.purpose()==Purpose.REBALANCE&&o.kind()==WorkDirector.Kind.HAUL&&"warehouse-relay".equals(o.product())&&Objects.equals(g.subject(),o.role());
  boolean same=Objects.equals(g.subject(),o.role());
  boolean inputs="materials".equals(o.role())||"minerals".equals(o.role());
  return switch(g.purpose()){
   case SUPPLY -> switch(o.kind()){
    case ACQUIRE,ACQUIRE_FOOD,PICKUP -> same;
    case HARVEST -> "food".equals(g.subject());
    case HAUL -> same&&!o.taking();
    case PRODUCE -> same||"minerals".equals(g.subject())&&o.prerequisite();
    case ROAD,LIGHT -> "minerals".equals(g.subject())&&o.prerequisite();
    case SCOUT -> true;
    default -> false;
   };
   case FACILITY -> switch(o.kind()){
    case FACILITY -> same;
    case PRODUCE -> same||"furnace".equals(g.subject())&&o.prerequisite();
    case ACQUIRE,PICKUP,HAUL -> ("materials".equals(o.role())||"furnace".equals(g.subject())&&inputs)&&(o.kind()!=WorkDirector.Kind.HAUL||o.taking());
    case SCOUT -> true;
    default -> false;
   };
   case EQUIP -> switch(o.kind()){
    case PRODUCE -> Objects.equals(g.subject(),o.product());
    case ACQUIRE,PICKUP,HAUL -> inputs&&(o.kind()!=WorkDirector.Kind.HAUL||o.taking())||o.kind()==WorkDirector.Kind.PICKUP&&Objects.equals(g.subject(),o.product());
    case SCOUT -> true;
    default -> false;
   };
   case PLAYER_AID,REBALANCE -> false; // handled by explicit relay scope above
   case DELIVER -> o.kind()==WorkDirector.Kind.HAUL&&same&&!o.taking();
   case RECOVER -> (o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.HAUL&&!o.taking())&&same;
   case INFRASTRUCTURE -> o.kind()==WorkDirector.Kind.ROAD||o.kind()==WorkDirector.Kind.LIGHT||o.kind()==WorkDirector.Kind.PRODUCE&&"torch".equals(o.product());
   case SURVEY -> o.kind()==WorkDirector.Kind.SCOUT;
   case HUSBANDRY -> o.kind()==WorkDirector.Kind.FEED_ANIMAL;
   case REFOREST -> o.kind()==WorkDirector.Kind.REPLANT||o.kind()==WorkDirector.Kind.PICKUP&&"sapling".equals(o.product())||o.kind()==WorkDirector.Kind.HAUL&&o.taking()&&"sapling".equals(o.product());
   case INSPECT -> o.kind()==WorkDirector.Kind.INSPECT&&same;
   case CULTIVATE -> switch(o.kind()){
    case SEED_GATHER,TILL,PLANT,HARVEST -> true;
    case PICKUP -> "seed".equals(o.product())||"hoe".equals(o.product());
    case HAUL -> o.taking()&&"seed".equals(o.product());
    case SCOUT -> true;
    default -> false;
   };
  };
 }
 /** Initial admission requires real goal work (rather than arbitrary scout/defense). */
 public static boolean direct(Goal g,Option o){
  if(!allows(g,o)||safety(o)||o.kind()==WorkDirector.Kind.SCOUT&&g.purpose()!=Purpose.SURVEY)return false;
  return switch(g.purpose()){
   case FACILITY -> (o.kind()==WorkDirector.Kind.FACILITY||o.kind()==WorkDirector.Kind.PRODUCE)&&Objects.equals(g.subject(),o.role());
   case EQUIP -> (o.kind()==WorkDirector.Kind.PRODUCE||o.kind()==WorkDirector.Kind.PICKUP)&&Objects.equals(g.subject(),o.product());
   case RECOVER -> o.kind()==WorkDirector.Kind.PICKUP;
   case SUPPLY -> o.kind()==WorkDirector.Kind.HARVEST&&"food".equals(g.subject())||Objects.equals(g.subject(),o.role())&&(o.kind()==WorkDirector.Kind.ACQUIRE||o.kind()==WorkDirector.Kind.ACQUIRE_FOOD||o.kind()==WorkDirector.Kind.PICKUP||o.kind()==WorkDirector.Kind.PRODUCE||o.kind()==WorkDirector.Kind.HAUL&&!o.taking());
   default -> true;
  };
 }
}
