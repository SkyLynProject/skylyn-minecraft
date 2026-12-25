package skylyn.minecraft.core;

import java.util.*;
/** L0: unit-consistent, detached stock/forecast arithmetic.
 * Neither forecast nor demand creates spendable stock, tasks or authority. */
public final class StrategicStockAdvisor {
 private StrategicStockAdvisor(){}
 public enum State { ACQUIRE, DELIVERY_PENDING, SATISFIED, INSPECT }
 public record Input(int target,int confirmedFree,int transferableInbound,boolean completeObservation,boolean creditForecast){
  public Input{if(target<0||confirmedFree<0||transferableInbound<0)throw new IllegalArgumentException("negative quantity");}
 }
 public record Assessment(State state,int actualDeficit,int acquisitionDeficit,int confirmedFree,int transferableInbound,boolean completeObservation){}
 public static Assessment assess(Input i){
  int actual=Math.max(0,i.target()-i.confirmedFree());
  int projected=(int)Math.min(Integer.MAX_VALUE,(long)i.confirmedFree()+(i.creditForecast()?i.transferableInbound():0));
  int acquisition=Math.max(0,i.target()-projected);
  var state=actual==0?State.SATISFIED:!i.completeObservation()?State.INSPECT:
    acquisition==0?State.DELIVERY_PENDING:State.ACQUIRE;
  return new Assessment(state,actual,state==State.ACQUIRE?acquisition:0,i.confirmedFree(),i.transferableInbound(),i.completeObservation());
 }
 /** Forecast at most the surplus in a current, destination-backed delivery.
  * The host supplies the actual current lease/intent and observed capacity.
  * Merely holding goods or having a warehouse in a map is not a commitment.
  * This remains a prediction, never a spendable resource. */
 public static int committedDelivery(int held,int retained,int requested,int observedRoom,
                                     boolean currentCommitment,boolean destinationReady){
  if(held<0||retained<0||requested<0||observedRoom<0)throw new IllegalArgumentException("negative quantity");
  if(!currentCommitment||!destinationReady)return 0;
  return Math.min(Math.min(requested,observedRoom),Math.max(0,held-retained));
 }
 /** A finite offer catalog (RelayAdvisor caps it at eight). Count a maximum
  * set of endpoint-disjoint opportunities, not the number of raw proposals.
  * Existing leases/endpoint exclusion are supplied by the current L2 owner. */
 public static int disjointRelays(Collection<RelayAdvisor.Proposal> proposals,Set<UUID> occupied,int limit){
  if(limit<0||limit>16||proposals.size()>8)throw new IllegalArgumentException("relay bound");
  return match(List.copyOf(proposals),0,new HashSet<>(occupied),limit);
 }
 private static int match(List<RelayAdvisor.Proposal> ps,int index,Set<UUID> occupied,int limit){
  if(index==ps.size()||limit==0)return 0;
  var p=ps.get(index);int best=match(ps,index+1,occupied,limit);
  if(!p.source().equals(p.destination())&&!occupied.contains(p.source())&&!occupied.contains(p.destination())&&p.quantity()>0){
   occupied.add(p.source());occupied.add(p.destination());
   best=Math.max(best,1+match(ps,index+1,occupied,limit-1));
   occupied.remove(p.source());occupied.remove(p.destination());
  }
  return best;
 }
}
