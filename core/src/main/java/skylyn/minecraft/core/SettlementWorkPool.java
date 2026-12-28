package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;

/** L2's session-local work orders and continuity hints. Not an action grant.
 * The Mission ledger remains the only allocator of worker/quantity capacity.
 * An idle duty is a preference, not a reservation; it cannot exclude a peer.
 * A withdrawn order cannot be revived by a previous duty or batch receipt.
 */
public final class SettlementWorkPool {
 public static final long CONTINUATION_TICKS=200, BLOCKED_REVIEW_TICKS=200;
 public record Order(UUID id,Goal goal,long opened){}
 public static final long RECOVERY_COOLDOWN=100, RECOVERY_TICKS=400;
 public static final int MAX_EMPTY_RECOVERIES=2;
 public record Duty(UUID id,UUID order,String key,boolean delivery,UUID mission,long until,long retryAt,int emptyRecoveries){
  public boolean recovering(){return mission==null&&retryAt>0;}
 }
 public enum PausePolicy { RELEASE, RECOVER_LOCAL }
 private boolean enabled;
 private Map<String,Order> orders=Map.of();
 private Set<Goal> published=Set.of();
 private List<Goal> publishedGoals=List.of();
 private final Map<UUID,Duty> duties=new HashMap<>();
 public boolean enabled(){return enabled;}
 public List<Order> orders(){return List.copyOf(orders.values());}
 /** Candidate demand for L2 ranking; no eligibility or effect is implied. */
 public List<Goal> goals(List<Goal> legacy){return enabled?publishedGoals:legacy;}
 public Optional<Duty> duty(UUID actor){return Optional.ofNullable(duties.get(actor));}
 /** Snapshot of authorized demand, not an additional L1 strategy. */
 public boolean publish(Collection<Goal> goals,long now){
  if(now<0)throw new IllegalArgumentException("negative tick");
  var next=Set.copyOf(goals);
  expire(now);
  publishedGoals=List.copyOf(goals);
  if(enabled&&published.equals(next))return false;
  enabled=true;var revised=new LinkedHashMap<String,Order>();
  for(var g:goals){
   var old=orders.get(g.key());
   revised.putIfAbsent(g.key(),old==null?new Order(UUID.randomUUID(),g,now):new Order(old.id(),g,old.opened()));
  }
  orders=Collections.unmodifiableMap(revised);published=next;
  duties.values().removeIf(d->!current(d));return true;
 }
 private boolean current(Duty d){
  var order=orders.get(d.key());return order!=null&&order.id().equals(d.order())&&order.goal().delivery()==d.delivery();
 }
 private void expire(long now){duties.values().removeIf(d->d.mission()==null&&now>=d.until());}
 boolean accepts(Goal goal){return !enabled||published.contains(goal);}
 /** Only ordinary renewable/engineering work gets continuation preference.
  * Survey, emergency escape, equipment, facilities, aid and relay retain
  * their existing finite-job behavior. */
 public static boolean durable(Goal goal){return switch(goal.purpose()){
  case SUPPLY -> Set.of("materials","minerals","food").contains(goal.subject());
  case INFRASTRUCTURE -> !goal.subject().equals("escape");
  case CULTIVATE,REFOREST,HUSBANDRY -> true;
  default -> false;
 };}
 void bind(SettlementCommitments.Mission mission,long now){
  if(!enabled)return;
  var g=mission.goal();var order=orders.get(g.key());
  if(order==null)throw new IllegalStateException("work order missing");
  var old=duties.get(mission.actor());
  boolean continuing=old!=null&&old.mission()==null&&current(old)&&now<old.until()&&now>=old.retryAt()&&old.key().equals(g.key())&&durable(g);
  duties.put(mission.actor(),new Duty(continuing?old.id():UUID.randomUUID(),order.id(),g.key(),g.delivery(),mission.id(),Long.MAX_VALUE,0,continuing?old.emptyRecoveries():0));
 }
 void close(SettlementCommitments.Mission mission,SettlementCommitments.State state,long now,PausePolicy policy){
  var d=duties.get(mission.actor());if(d==null||!mission.id().equals(d.mission()))return;
  if(now>=0&&current(d)&&durable(mission.goal())){
   if(state==SettlementCommitments.State.ACCEPTED){
    duties.put(mission.actor(),new Duty(d.id(),d.order(),d.key(),d.delivery(),null,deadline(now,CONTINUATION_TICKS),0,0));return;
   }
   if(state==SettlementCommitments.State.PAUSED&&policy==PausePolicy.RECOVER_LOCAL){
    int attempts=mission.progress()>0?0:d.emptyRecoveries()+1;
    if(attempts<=MAX_EMPTY_RECOVERIES){
     duties.put(mission.actor(),new Duty(d.id(),d.order(),d.key(),d.delivery(),null,deadline(now,RECOVERY_TICKS),deadline(now,RECOVERY_COOLDOWN),attempts));return;
    }
   }
  }
  duties.remove(mission.actor());
 }
 private static long deadline(long now,long delta){return now>Long.MAX_VALUE-delta?Long.MAX_VALUE:now+delta;}
 /** Brief recovery grace at a free batch boundary. No capacity reservation,
  * no action authorization. Only ordinary reassignment is deferred; the caller
  * must preserve direct-use, safety and assistance priorities. */
 public boolean deferOrdinaryAssignment(UUID actor,List<CollectiveWorkAdvisor.Ranked> ranked,
       Set<String> preparedClosures,boolean survivalPressure,long now){
  var d=duties.get(actor);
  if(!enabled||d==null||!d.recovering()||!current(d)||now>=d.until()||now>=d.retryAt()||survivalPressure||ranked.isEmpty())return false;
  return !priorityOverride(ranked.get(0).bid(),preparedClosures);
 }
 private static boolean priorityOverride(CollectiveWorkAdvisor.Bid first,Set<String> preparedClosures){
  return first.goal().key().equals("INFRASTRUCTURE:escape")||preparedClosures.contains(first.goal().key())||first.assistance();
 }
 public void forget(UUID actor){duties.remove(actor);}
 public boolean mayReviewAlternative(SettlementCommitments.Mission mission,long blockedAge,boolean survivalPressure){
  var duty=duties.get(mission.actor());
  return !enabled||!durable(mission.goal())||duty==null||!mission.id().equals(duty.mission())||!current(duty)
    ||survivalPressure||blockedAge>=BLOCKED_REVIEW_TICKS;
 }
 /** Prefer a concrete, already admitted next batch, never manufacture a bid.
  * Existing escape, prepared facilities, demand assistance and direct-use
  * ordering remain above continuity. Survival pressure disables preference. */
 public Optional<CollectiveWorkAdvisor.Ranked> continuation(UUID actor,List<CollectiveWorkAdvisor.Ranked> ranked,
       Set<String> preparedClosures,boolean survivalPressure,long now){
  if(!enabled||ranked.isEmpty()||survivalPressure)return Optional.empty();
  var d=duties.get(actor);if(d==null||d.mission()!=null||now>=d.until()||now<d.retryAt()||!current(d))return Optional.empty();
  var first=ranked.get(0).bid();
  if(priorityOverride(first,preparedClosures))return Optional.empty();
  return ranked.stream().filter(r->r.bid().goal().key().equals(d.key())&&r.bid().readiness()>=2
    &&published.contains(r.bid().goal())&&durable(r.bid().goal())).findFirst();
 }
}
