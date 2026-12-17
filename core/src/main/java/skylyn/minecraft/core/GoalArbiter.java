package skylyn.minecraft.core;
import java.util.*;
/** L1 advisory ordering of already proposed goals; L2 retains resource ownership. */
public final class GoalArbiter {
 public enum Status { RECOMMEND, KEEP_COMMITMENT, AMBIGUOUS, NO_ELIGIBLE }
 public record Proposal(StrategicDecision decision,NeedAdvisor.Need need,Set<String> exclusiveClaims){
  public Proposal{Objects.requireNonNull(decision);Objects.requireNonNull(need);exclusiveClaims=Set.copyOf(exclusiveClaims);}
 }
 public record Result(Status status,Optional<Proposal> proposal,Set<UUID> conflicts){
  public Result{conflicts=Set.copyOf(conflicts);}
 }
 public static Result choose(Collection<Proposal> proposals,Collection<Proposal> commitments,Knowledge.Scope scope,long now,boolean allowPreemption){
  var eligible=new ArrayList<Proposal>();
  for(var p:proposals)if(p.decision().current(scope,now)&&p.need().status()==NeedAdvisor.Status.DEFICIT&&p.need().severity().isPresent()&&scope.equals(p.need().scope())&&now>=p.need().observedAt()&&now<=p.need().validUntil()&&p.decision().object().equals(p.need().target().object()))eligible.add(p);
  if(eligible.isEmpty())return result(Status.NO_ELIGIBLE);
  Comparator<Proposal> order=Comparator.<Proposal>comparingInt(p->p.decision().priority()).thenComparingDouble(p->p.need().severity().orElseThrow()).reversed();
  eligible.sort(order);
  if(eligible.size()>1&&order.compare(eligible.get(0),eligible.get(1))==0)return result(Status.AMBIGUOUS);
  var best=eligible.get(0);var conflicts=new HashSet<UUID>();boolean keep=false;
  for(var active:commitments){
   if(active.decision().id().equals(best.decision().id()))return new Result(Status.KEEP_COMMITMENT,Optional.empty(),Set.of(active.decision().id()));
   if(!Collections.disjoint(active.exclusiveClaims(),best.exclusiveClaims())){
    conflicts.add(active.decision().id());
    if(!allowPreemption||active.decision().priority()>=best.decision().priority())keep=true;
   }
  }
  return new Result(keep?Status.KEEP_COMMITMENT:Status.RECOMMEND,keep?Optional.empty():Optional.of(best),conflicts);
 }
 private static Result result(Status s){return new Result(s,Optional.empty(),Set.of());}
}
