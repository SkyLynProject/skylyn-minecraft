package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** L1 continuation policy. Does not allocate a mission or grant a native operation.
 * A continuation is for an existing mission, not a new admission portfolio entry. */
public final class StrategicContinuity {
 private StrategicContinuity(){}
 public enum Reason { FORECAST_COVERS_ACQUISITION, RESERVED_OR_PAID_HAUL, PAID_HEAT }
 public record Retention(UUID actor,UUID mission,String goal,Optional<UUID> task,Reason reason){
  public Retention{
   Objects.requireNonNull(actor);Objects.requireNonNull(mission);Objects.requireNonNull(goal);
   Objects.requireNonNull(task);Objects.requireNonNull(reason);
   if(goal.isBlank()||(reason==Reason.FORECAST_COVERS_ACQUISITION&&task.isEmpty()))throw new IllegalArgumentException("retention scope");
  }
  public boolean matches(SettlementCommitments.Mission m,UUID taskId,Goal g,boolean policyPermits){
   return policyPermits&&m!=null&&m.state()==SettlementCommitments.State.ACTIVE&&actor.equals(m.actor())&&
     mission.equals(m.id())&&goal.equals(m.goal().key())&&goal.equals(g.key())&&
     (task.isEmpty()||task.get().equals(taskId));
  }
 }
 public static Optional<Retention> finishLocalSlice(SettlementCommitments.Mission m,UUID task,StrategicStockAdvisor.Assessment demand,boolean currentLease,boolean permitted){
  if(m==null||m.state()!=SettlementCommitments.State.ACTIVE||task==null||!currentLease||!permitted||
     demand==null||demand.state()!=StrategicStockAdvisor.State.DELIVERY_PENDING||m.goal().purpose()!=Purpose.SUPPLY||
     !Set.of("materials","minerals").contains(m.goal().subject()))return Optional.empty();
  return Optional.of(new Retention(m.actor(),m.id(),m.goal().key(),Optional.of(task),Reason.FORECAST_COVERS_ACQUISITION));
 }
 public static Optional<Retention> retainNative(SettlementCommitments.Mission m,Reason reason,boolean currentNativeEvidence,boolean permitted){
  if(m==null||m.state()!=SettlementCommitments.State.ACTIVE||!currentNativeEvidence||!permitted)return Optional.empty();
  if(reason==Reason.RESERVED_OR_PAID_HAUL&&m.goal().purpose()==Purpose.REBALANCE||
     reason==Reason.PAID_HEAT&&Set.of(Purpose.EQUIP,Purpose.SUPPLY,Purpose.INFRASTRUCTURE).contains(m.goal().purpose()))
   return Optional.of(new Retention(m.actor(),m.id(),m.goal().key(),Optional.empty(),reason));
  return Optional.empty();
 }
 /** A loaded ordinary batch is an existing bounded obligation even when its
  * originating project is terminal. The caller supplies live owner and facility
  * authorization; neither portfolio membership nor project state is evidence of payment.
  * This never admits a new mission or authorizes a native mutation. */
 public static Optional<Retention> retainPaidHeat(SettlementCommitments.Mission m,HeatWork batch,long now,boolean ownerLive,boolean facilityAuthorized,boolean permitted){
  if(m==null||batch==null||!ownerLive||!facilityAuthorized||now>batch.deadline()||
     !batch.actor().equals(m.actor())||!Objects.equals(batch.mission(),m.id())||
     (batch.state()!=HeatWork.State.WAITING&&batch.state()!=HeatWork.State.READY))return Optional.empty();
  return retainNative(m,Reason.PAID_HEAT,true,permitted);
 }
 /** Example of an explicit L1 selected staffing policy, not a universal default.
  * Ratio rounded up over live members, zero idle demand permits zero new slots.
  * Lowering the admission limit cannot revoke existing L2 leases. */
 public record RelayPolicy(int maximum,int membersPerSlot){
  public RelayPolicy{if(maximum<0||maximum>16||membersPerSlot<1)throw new IllegalArgumentException();}
  public int admissionLimit(int liveMembers,int active,int disjointNew){
   if(liveMembers<0||active<0||disjointNew<0)throw new IllegalArgumentException();
   int cap=(int)Math.min(maximum,((long)liveMembers+membersPerSlot-1)/membersPerSlot);
   return (int)Math.min(cap,(long)active+disjointNew);
  }
 }
}
