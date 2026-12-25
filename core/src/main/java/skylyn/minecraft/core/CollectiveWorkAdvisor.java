package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/** L0 work-value advisor used by L1/L2. Distinguishes organization capability coverage
 * from individual equipment, and distributes work across currently feasible needs.
 * All thresholds are experiment policy, not Minecraft rules or permanent professions. */
public final class CollectiveWorkAdvisor {
 private CollectiveWorkAdvisor(){}
 public record Coverage(int basic,int iron,int armed,int survey,int surveyPriority){}
 public static Coverage coverage(int members,int mineralSites,int ironSites,int threatened,boolean waterKnown,int mapCells){
   if(members<1||mineralSites<0||ironSites<0||threatened<0||mapCells<0)throw new IllegalArgumentException();
   int basic=Math.min(members,Math.max(1,(members+3)/4+Math.min((members+7)/8,mineralSites/6)));
   int iron=ironSites==0?0:Math.min(basic,Math.max(1,Math.min((members+3)/4,(ironSites+2)/3)));
   int armed=Math.min(members,Math.max(1,(members+3)/4+Math.min(members,threatened)));
   int survey=Math.min(members,Math.max(1,(members+7)/8+(!waterKnown?1:0)+(mapCells<members*96?1:0)));
   int priority=Math.min(94,68+(!waterKnown?12:0)+(mapCells<members*96?8:0)+(mineralSites==0?4:0));
   return new Coverage(basic,iron,armed,survey,priority);
 }
 /** A useful stone-tier upgrade opportunity need not wait until an iron
  * deposit has already been discovered. Keep original evidence-driven iron
  * coverage, and at most one initial upgrade opportunity from known stone
  * and a real crafting service. This is a local strategy, not a quota. */
 public static int upgradeCoverage(Coverage base,boolean basicReady,boolean observedStone,boolean tableReady){
   return Math.max(base.iron(),basicReady&&observedStone&&tableReady?Math.min(1,base.basic()):0);
 }
 /** Project only physically held excess that could be delivered; never a spendable inventory.
  * Personal reserves, reserved warehouse stock and hypothetical production are excluded by caller. */
 public static Map<String,Integer> projected(Map<String,Integer> shared,Map<String,Integer> inbound){
   var total=new TreeMap<String,Integer>();
   shared.forEach((k,v)->{if(v<0)throw new IllegalArgumentException();total.put(k,v);});
   inbound.forEach((k,v)->{if(v<0)throw new IllegalArgumentException();total.merge(k,v,Math::addExact);});
   return Map.copyOf(total);
 }
 public static String lane(Goal g){
   return switch(g.purpose()){
     case SURVEY -> "exploration";
     case CULTIVATE -> "cultivation";
     case REFOREST -> "forestry-renewal";
     case HUSBANDRY -> "husbandry";
     case SUPPLY -> "supply:"+g.subject();
     case EQUIP -> "equipment";
     case FACILITY -> "facilities";
     case DELIVER,RECOVER,INSPECT,REBALANCE -> "logistics";
     case INFRASTRUCTURE -> "infrastructure";
     case PLAYER_AID -> "player-aid";
   };
 }
 /** No bid can be founded on a continuation that is not an admitted
  * first action. Plot/escape and directed readiness also require a first action. */
 public static int admittedReadiness(int firstCount,boolean escape,boolean plot,boolean concrete,boolean survey){
   if(firstCount<0)throw new IllegalArgumentException();
   if(firstCount==0)return -1;
   return escape||plot?3:concrete||survey?2:1;
 }
 public record Bid(Goal goal,int readiness,double localValue,boolean assistance,double urgency){
   public Bid{Objects.requireNonNull(goal);if(readiness<0||readiness>3||!Double.isFinite(localValue)||localValue<0||!Double.isFinite(urgency)||urgency<0)throw new IllegalArgumentException();}
 }
 public record Ranked(Bid bid,double score,int laneActive,int goalActive){}
 public static Map<String,Integer> workload(Collection<Goal> active){
   var out=new TreeMap<String,Integer>();for(var g:active)out.merge(lane(g),1,Integer::sum);return Map.copyOf(out);
 }
 /** L2 assignment policy: use the existing value ranking among concrete
  * executable needs first, then directed preparation, then generic survey.
  * Caller identifies actual admitted readiness, not speculative production.
  * Active missions are not preempted. */
 public static List<Ranked> rankForAssignment(Collection<Bid> bids,Collection<Goal> active,int members){
  return rankForAssignment(bids,active,members,Set.of());
 }
 /** A physically prepared facility with an admitted placement/pose leg is
  * closer to closure than unrelated work. Escape retains precedence. This
  * is an idle-member matching preference, not a preemption or effect. */
 public static List<Ranked> rankForAssignment(Collection<Bid> bids,Collection<Goal> active,int members,Set<String> preparedClosures){
  var ranked=rank(bids,active,members);
  return ranked.stream().sorted(Comparator.comparingInt((Ranked r)->r.bid().goal().key().equals("INFRASTRUCTURE:escape")?4:
    r.bid().goal().purpose()==Purpose.FACILITY&&preparedClosures.contains(r.bid().goal().key())?3:assignmentTier(r.bid())).reversed()).toList();
 }
 /** Compare uncommitted work only. If the leading bid merely deposits an
  * item that another admitted job can use directly, avoid the extra trip.
  * Requested service, prepared facility closure and escape retain precedence.
  * Maps are exact item evidence from this decision, not category predictions. */
 public static List<Ranked> preferDirectUse(List<Ranked> ranked,Map<String,Set<String>> genericCargo,
                                            Map<String,Set<String>> directInputs){
   if(ranked.isEmpty())return ranked;
   var first=ranked.get(0).bid();
   if(first.goal().purpose()!=Purpose.DELIVER||first.assistance())return ranked;
   var cargo=genericCargo.getOrDefault(first.goal().key(),Set.of());
   if(cargo.isEmpty())return ranked;
   for(int i=1;i<ranked.size();i++){
     var bid=ranked.get(i).bid();
     if(bid.readiness()<2||Collections.disjoint(cargo,directInputs.getOrDefault(bid.goal().key(),Set.of())))continue;
     var out=new ArrayList<>(ranked);out.add(0,out.remove(i));return List.copyOf(out);
   }
   return ranked;
 }
 private static int assignmentTier(Bid b){
  if(b.goal().purpose()==Purpose.SURVEY)return 0;
  return b.readiness()>=2?2:1;
 }
 /** Rank only bids already checked by L2 for scope, availability and local evidence.
  * An uncovered need is valuable, but no infeasible task is invented. Additional
  * commitments have diminishing marginal value. Existing work is not preempted. */
 public static List<Ranked> rank(Collection<Bid> bids,Collection<Goal> active,int members){
   if(members<1)throw new IllegalArgumentException();
   var lanes=workload(active);var goals=new HashMap<String,Integer>();
   for(var g:active)goals.merge(g.key(),1,Integer::sum);
   var out=new ArrayList<Ranked>();
   for(var b:bids){
     int count=lanes.getOrDefault(lane(b.goal()),0),same=goals.getOrDefault(b.goal().key(),0);
     double coverage=count==0?42:18.0/(count+1)-7.0*count;
     double score=b.goal().priority()*.8+7*b.readiness()+Math.min(18,b.localValue()/5)
       +coverage-6.0*same+(b.assistance()?12:0)+Math.min(32,b.urgency());
     out.add(new Ranked(b,score,count,same));
   }
   return out.stream().sorted(Comparator.<Ranked>comparingDouble(Ranked::score).reversed()
      .thenComparing(x->x.bid().goal().key())).toList();
 }
}
