package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** Server-thread L2 task management. A local action never creates or replaces a commitment.
 * Bounded trace retains partial work and terminal reasons. No implicit resume. */
public final class SettlementCommitments {
 public enum State { ACTIVE, ACCEPTED, PAUSED, REVOKED }
 public record Mission(UUID id,UUID actor,Goal goal,long issued,int progress,int failures,
                       int steps,State state,String reason) {}
 public record Event(UUID mission,UUID effect,boolean confirmed,int quantity,String detail){}
 public record Assistance(UUID parent,UUID requester,String goalKey,long expires){}
 private final Map<UUID,Assistance> requests=new LinkedHashMap<>();
 private record SupportLink(Assistance request,UUID helper,int attachedSteps){}
 public record SupportReceipt(UUID parent,UUID requester,UUID helper,UUID effect,String goalKey,long expires){}
 private final Map<UUID,SupportLink> supportLinks=new LinkedHashMap<>();
 private final Map<UUID,SupportReceipt> supportReceipts=new LinkedHashMap<>();
 private final Map<UUID,Mission> active=new HashMap<>();
 private final SettlementWorkPool workPool=new SettlementWorkPool();
 public SettlementWorkPool workPool(){return workPool;}
 private DevelopmentBudget developmentBudget;
 /** Strategy changes affect new admission only; no existing mission is revoked. */
 public boolean developmentBudget(DevelopmentBudget next){
  if(Objects.equals(developmentBudget,next))return false;developmentBudget=next;return true;
 }
 private final ArrayDeque<Mission> history=new ArrayDeque<>();
 private final ArrayDeque<Event> events=new ArrayDeque<>();
 private final Map<UUID,Set<UUID>> applied=new HashMap<>();
 /** A request is not an assignment. Only compatible existing L1 goals may receive help. */
 public boolean request(UUID actor,String goalKey,long now,long expires){
  var m=active.get(actor);if(m==null||expires<=now||m.goal().key().equals(goalKey))return false;
  pruneSupport(now);
  if(supportLinks.containsKey(m.id())||supportReceipts.containsKey(m.id()))return false;
  requests.put(m.id(),new Assistance(m.id(),actor,goalKey,expires));return true;
 }
 public List<Assistance> pending(long now){
  pruneSupport(now);
  requests.values().removeIf(r->r.expires()<=now||current(r.requester()).filter(m->m.id().equals(r.parent())).isEmpty());
  return List.copyOf(requests.values());
 }
 public boolean requested(Goal g,long now){return pending(now).stream().anyMatch(r->r.goalKey().equals(g.key()));}
 public List<Assistance> claimSupport(Mission helper,long now){
  if(!helper.equals(active.get(helper.actor())))return List.of();
  var waiting=pending(now); // prune expired links before counting live capacity
  long attached=supportLinks.values().stream().filter(l->l.helper().equals(helper.id())).count();
  long slots=(helper.goal().purpose()==Purpose.FACILITY?16:1)-attached;
  if(slots<=0)return List.of();
  var out=waiting.stream().filter(r->r.goalKey().equals(helper.goal().key())&&!r.requester().equals(helper.actor())).limit(slots).toList();
  out.forEach(r->{requests.remove(r.parent());supportLinks.put(r.parent(),new SupportLink(r,helper.id(),helper.steps()));});return out;
 }
 private void pruneSupport(long now){
  supportLinks.values().removeIf(l->l.request().expires()<=now
      ||current(l.request().requester()).filter(m->m.id().equals(l.request().parent())).isEmpty()
      ||active.values().stream().noneMatch(m->m.id().equals(l.helper())));
  supportReceipts.values().removeIf(r->r.expires()<=now||current(r.requester()).filter(m->m.id().equals(r.parent())).isEmpty());
 }
 public boolean supporting(UUID parent,long now){
  pruneSupport(now);return supportLinks.containsKey(parent);
 }
 /** Only matching live parent may consume once; callers must re-observe actual
  * usability. A receipt alone is neither availability nor authorization. */
 public Optional<SupportReceipt> takeSupport(UUID actor,UUID parent,long now){
  pruneSupport(now);
  if(current(actor).filter(m->m.id().equals(parent)).isEmpty())return Optional.empty();
  return Optional.ofNullable(supportReceipts.remove(parent));
 }
 public Optional<Mission> current(UUID actor){return Optional.ofNullable(active.get(actor));}
 public List<Mission> active(){return List.copyOf(active.values());}
 public List<Mission> history(){return List.copyOf(history);}
 public List<Event> events(){return List.copyOf(events);}
 public int assigned(Goal g){return (int)active.values().stream().filter(m->m.goal().key().equals(g.key())).count();}
 public int remaining(Goal g){return active.values().stream().filter(m->m.goal().key().equals(g.key())).mapToInt(m->Math.max(0,m.goal().quantity()-m.progress())).sum();}
 public boolean available(Goal g){return assigned(g)<g.concurrency()&&remaining(g)<g.ceiling()&&(developmentBudget==null||developmentBudget.available(g,active.values()));}
 public boolean facilityAssigned(String role,UUID except){return active.values().stream().anyMatch(m->m.goal().purpose()==Purpose.FACILITY&&m.goal().subject().equals(role)&&!m.actor().equals(except));}
 public Optional<Mission> assign(UUID actor,Goal g,long now){
  if(active.containsKey(actor)||!available(g)||!workPool.accepts(g))return Optional.empty();
  int qty=Math.min(g.quantity(),g.ceiling()-remaining(g));
  var delegated=qty==g.quantity()?g:new Goal(g.purpose(),g.subject(),qty,g.priority(),g.delivery(),g.concurrency(),g.ceiling());
  var m=new Mission(UUID.randomUUID(),actor,delegated,now,0,0,0,State.ACTIVE,"");active.put(actor,m);applied.put(m.id(),new HashSet<>());workPool.bind(m,now);return Optional.of(m);
 }
 public Optional<Mission> observe(UUID actor,UUID mission,UUID effect,boolean confirmed,int quantity,String detail){
  var m=active.get(actor);
  if(m==null||!m.id().equals(mission)||quantity<0||!confirmed&&quantity!=0||!applied.get(mission).add(effect))return Optional.empty();
  var revised=new Mission(m.id(),actor,m.goal(),m.issued(),Math.addExact(m.progress(),quantity),
    confirmed?0:m.failures()+1,m.steps()+1,State.ACTIVE,detail);
  active.put(actor,revised);events.addLast(new Event(mission,effect,confirmed,quantity,detail));while(events.size()>2048)events.removeFirst();
  return Optional.of(revised);
 }
 public int publishSupport(UUID actor,UUID helper,UUID effect,long now){
  if(supportLinks.isEmpty())return 0;
  pruneSupport(now);
  var m=current(actor).filter(x->x.id().equals(helper)).orElse(null);
  if(m==null)return 0;
  Event latest=null;for(var it=events.descendingIterator();it.hasNext();){var e=it.next();if(e.mission().equals(helper)){latest=e;break;}}
  if(latest==null||!latest.effect().equals(effect)||!latest.confirmed()||latest.quantity()<=0)return 0;
  int n=0;
  for(var l:List.copyOf(supportLinks.values())){
   var r=l.request();
   if(l.helper().equals(helper)&&m.steps()>l.attachedSteps()&&r.goalKey().equals(m.goal().key())){
    supportReceipts.put(r.parent(),new SupportReceipt(r.parent(),r.requester(),helper,effect,r.goalKey(),r.expires()));
    supportLinks.remove(r.parent());n++;
   }
  }
  return n;
 }
 public Optional<Mission> close(UUID actor,UUID mission,State state,String reason){return close(actor,mission,state,reason,-1);}
 public Optional<Mission> close(UUID actor,UUID mission,State state,String reason,long now){
  return close(actor,mission,state,reason,now,SettlementWorkPool.PausePolicy.RELEASE);
 }
 public Optional<Mission> close(UUID actor,UUID mission,State state,String reason,long now,SettlementWorkPool.PausePolicy policy){
  Objects.requireNonNull(policy);
  var m=active.get(actor);
  if(m==null||!m.id().equals(mission)||state==State.ACTIVE||state==State.ACCEPTED&&m.progress()<m.goal().quantity())return Optional.empty();
  workPool.close(m,state,now,policy);active.remove(actor);applied.remove(m.id());requests.remove(m.id());supportReceipts.remove(m.id());
  supportLinks.remove(m.id());
  // A paused helper is not a fulfilled request. Keep the original parent
  // and expiry available for ordinary L2 ranking; never resume or assign
  // a helper here. Expired requests are removed by pending(now).
  for(var it=supportLinks.values().iterator();it.hasNext();){
   var link=it.next();if(!link.helper().equals(m.id()))continue;
   it.remove();
   var r=link.request();
   if(state==State.PAUSED&&current(r.requester()).filter(x->x.id().equals(r.parent())).isPresent())
    requests.putIfAbsent(r.parent(),r);
  }
  var done=new Mission(m.id(),actor,m.goal(),m.issued(),m.progress(),m.failures(),m.steps(),state,reason);
  history.addLast(done);while(history.size()>512)history.removeFirst();return Optional.of(done);
 }
}
