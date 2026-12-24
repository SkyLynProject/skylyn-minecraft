package skylyn.minecraft.core;
import java.util.*;
/** L0 comparisons in caller-defined score units. Historical duration is not a deadline. */
public final class ActionEconomics {
 private ActionEconomics(){}
 public record Investment(long buildTicks,long maintenanceTicks,int beneficiaries,int usesPerMember,long savedTicksPerUse){
   public Investment{if(buildTicks<0||maintenanceTicks<0||beneficiaries<0||usesPerMember<0||savedTicksPerUse<0)throw new IllegalArgumentException();}
   public long cost(){return Math.addExact(buildTicks,maintenanceTicks);}
   public long gross(){return Math.multiplyExact(Math.multiplyExact((long)beneficiaries,usesPerMember),savedTicksPerUse);}
   public long net(){return Math.subtractExact(gross(),cost());}
   public OptionalLong breakEvenUses(){return savedTicksPerUse==0?OptionalLong.empty():OptionalLong.of(cost()/savedTicksPerUse+(cost()%savedTicksPerUse==0?0:1));}
 }
 /** Observed task elapsed actor-ticks, including interrupted or failed work.
  * Does not include upstream material production or certify a full project cost. */
 public static final class ProjectCosts {
   public record Cost(long actorTicks,int actions,int placed){}
   private final LinkedHashMap<UUID,Cost> costs=new LinkedHashMap<>();
   private final LinkedHashSet<UUID> receipts=new LinkedHashSet<>();
   public boolean observe(UUID project,UUID task,long ticks,boolean placed){
     if(project==null||task==null||ticks<0||ticks>24000||!receipts.add(task))return false;
     var prior=costs.getOrDefault(project,new Cost(0,0,0));
     costs.remove(project);costs.put(project,new Cost(prior.actorTicks()+ticks,prior.actions()+1,prior.placed()+(placed?1:0)));
     while(costs.size()>64)costs.remove(costs.keySet().iterator().next());
     while(receipts.size()>512)receipts.remove(receipts.iterator().next());
     return true;
   }
   public Optional<Cost> cost(UUID project){return Optional.ofNullable(costs.get(project));}
 }
 /** Prioritize a service route with observed use, without asserting
  * that paving it changes native walking speed. */
 public static double servicePriority(int observedTransitions,double distance){
   if(observedTransitions<0||!Double.isFinite(distance)||distance<0)throw new IllegalArgumentException();
   return Math.min(20,observedTransitions)*2-distance;
 }
 public record Estimate(double score,double modifier,boolean measured){
   public Estimate{if(!Double.isFinite(score)||!Double.isFinite(modifier)||modifier<=0)throw new IllegalArgumentException();}
 }
 /** Only comparable, recent endpoint experiences affect this local ranking.
  * Never eliminates an authorized option. No invented time savings or beneficiaries. */
 public static Estimate rank(WorkDirector.Offer offer,Optional<WorkExperience.Sample> evidence){
   double base=offer.benefit()/(1+offer.effort());
   if(evidence.isEmpty()||evidence.get().attempts()<2)return new Estimate(base,1,false);
   var e=evidence.get();
   double reliability=(e.successes()+2.0)/(e.attempts()+2.0);
   double duration=e.totalTicks()/(double)e.attempts();
   double modifier=Math.max(.5,Math.min(1,reliability*(1-Math.min(.2,duration/2400))));
   return new Estimate(base*modifier,modifier,true);
 }
}
