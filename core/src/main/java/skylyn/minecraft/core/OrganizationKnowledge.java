package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
/** L2 group-owned facts. Observations are neither native stock nor permission. */
public final class OrganizationKnowledge {
 public static final int MAX_MEMBERS=128,MAX_SLOTS=48,MAX_DETAIL=2048;
 public enum Detail { PLAIN, ENCODED, OMITTED, UNAVAILABLE }
 public record Slot(String location,String item,int count,int damage,int maxDamage,Detail detail,String data){
   public Slot{
     Objects.requireNonNull(location);Objects.requireNonNull(item);Objects.requireNonNull(detail);Objects.requireNonNull(data);
     if(location.isBlank()||location.length()>48||item.isBlank()||item.length()>256||count<=0||count>1_000_000||
        damage<0||maxDamage<0||data.length()>MAX_DETAIL||
        (detail==Detail.PLAIN||detail==Detail.UNAVAILABLE)&&!data.isEmpty()||
        detail==Detail.ENCODED&&data.isEmpty()||detail==Detail.OMITTED&&!data.matches("[0-9a-f]{64}"))
       throw new IllegalArgumentException("asset slot");
   }
 }
 public record Withdrawal(UUID claim,UUID store,String item,int quantity,long expires){
   public Withdrawal{Objects.requireNonNull(claim);Objects.requireNonNull(store);Objects.requireNonNull(item);
     if(item.isBlank()||item.length()>256||quantity<=0||quantity>1_000_000||expires<0)throw new IllegalArgumentException("withdrawal fact");}
 }
 /** All occupied slots; absence of a location means empty at observation.
  * Work IDs and capabilities are descriptive, never restored as handles. */
 public record Assets(UUID actor,UUID generation,long at,List<Slot> slots,Set<String> capabilities,UUID mission,UUID task,Withdrawal withdrawal){
   public Assets(UUID actor,UUID generation,long at,List<Slot> slots,Set<String> capabilities,UUID mission,UUID task){
     this(actor,generation,at,slots,capabilities,mission,task,null);
   }
   public Assets{
     Objects.requireNonNull(actor);Objects.requireNonNull(generation);slots=List.copyOf(slots);capabilities=Set.copyOf(capabilities);
     if(at<0||slots.size()>MAX_SLOTS||slots.stream().map(Slot::location).distinct().count()!=slots.size()||
        capabilities.size()>32||capabilities.stream().anyMatch(c->c.isBlank()||c.length()>64))
       throw new IllegalArgumentException("asset snapshot");
   }
   public Map<String,Integer> holdings(){
     var out=new TreeMap<String,Integer>();
     for(var s:slots)out.merge(s.item(),s.count(),Math::addExact);
     return Collections.unmodifiableMap(out);
   }
   public int inventoryPlain(String item){
     return slots.stream().filter(s->s.location().startsWith("inventory:")&&s.item().equals(item)&&s.detail()==Detail.PLAIN).mapToInt(Slot::count).sum();
   }
 }
 /** Current estimated transferable quantity, NOT a claim or a withdrawal. */
 public record Member(UUID actor,UUID generation,long at,Map<String,Integer> transferable){
   public Member{Objects.requireNonNull(actor);Objects.requireNonNull(generation);transferable=Map.copyOf(transferable);
     if(at<0||transferable.size()>MAX_SLOTS||transferable.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();}
 }
 public enum Freshness { CURRENT, STALE, HISTORICAL }
 public record View(Assets assets,Freshness freshness,Map<String,Integer> transferable,long transferableAt){
   public View{transferable=Map.copyOf(transferable);}
 }
 private final Map<UUID,UUID> active=new HashMap<>();
 private final Map<UUID,Assets> assets=new HashMap<>();
 private final Set<UUID> invalidated=new HashSet<>();
 private final Map<UUID,Member> members=new HashMap<>();
 private long historyEvictions;
 public long historyEvictions(){return historyEvictions;}
 /** Only called from the existing host's successful grant path. */
 public boolean activate(UUID actor,UUID generation){
   Objects.requireNonNull(actor);Objects.requireNonNull(generation);
   var old=active.get(actor);if(old!=null)return old.equals(generation);
   if(active.size()>=MAX_MEMBERS)return false;
   if(!assets.containsKey(actor)&&assets.size()>=MAX_MEMBERS){
     var victim=assets.values().stream().filter(a->!active.containsKey(a.actor()))
       .min(Comparator.comparingLong(Assets::at).thenComparing(Assets::actor)).orElse(null);
     if(victim==null)return false;
     assets.remove(victim.actor());historyEvictions++;
   }
   active.put(actor,generation);members.remove(actor);invalidated.remove(actor);return true;
 }
 public boolean observe(Assets observation){
   if(!observation.generation().equals(active.get(observation.actor())))return false;
   var old=assets.get(observation.actor());
   if(old==null&&assets.size()>=MAX_MEMBERS||old!=null&&old.at()>observation.at())return false;
   assets.put(observation.actor(),observation);invalidated.remove(observation.actor());
   // Old estimates may not survive a newer observation of changed holdings.
   if(old==null||!old.generation().equals(observation.generation())||!old.slots().equals(observation.slots())||
       !Objects.equals(old.mission(),observation.mission())||!Objects.equals(old.task(),observation.task())||!Objects.equals(old.withdrawal(),observation.withdrawal()))members.remove(observation.actor());
   return true;
 }
 public boolean publish(Member observation){
   if(!observation.generation().equals(active.get(observation.actor())))return false;
   var a=assets.get(observation.actor());var old=members.get(observation.actor());
   if(a==null||invalidated.contains(observation.actor())||!a.generation().equals(observation.generation())||a.at()!=observation.at()||
      old!=null&&old.at()>observation.at()||observation.transferable().entrySet().stream().anyMatch(e->e.getValue()>a.inventoryPlain(e.getKey())))return false;
   members.put(observation.actor(),observation);return true;
 }
 /** Invalidate transfer advice on a native mutation without losing identity. */
 public void invalidateTransfer(UUID actor,UUID generation){
   members.computeIfPresent(actor,(k,v)->v.generation().equals(generation)?null:v);
 }
 public void invalidateObservation(UUID actor,UUID generation){
   if(generation.equals(active.get(actor))){invalidated.add(actor);invalidateTransfer(actor,generation);}
 }
 public void remove(UUID actor,UUID generation){
   if(active.remove(actor,generation)){members.remove(actor);invalidated.remove(actor);}
 }
 public List<Assets> history(){return assets.values().stream().sorted(Comparator.comparing(Assets::actor)).toList();}
 /** Archived observations enter as historical only. No transfer estimate is
  * loaded, no actor is activated, no inventory or mission is recreated. */
 public void restoreHistory(Collection<Assets> history){
   if(!active.isEmpty()||!assets.isEmpty()||history.size()>MAX_MEMBERS)throw new IllegalArgumentException("restore state");
   var checked=new HashMap<UUID,Assets>();
   for(var a:history)if(checked.putIfAbsent(a.actor(),a)!=null)throw new IllegalArgumentException("duplicate actor");
   assets.putAll(checked);
 }
 private Freshness freshness(Assets a,long now,long age){
   if(!a.generation().equals(active.get(a.actor())))return Freshness.HISTORICAL;
   return !invalidated.contains(a.actor())&&age>=0&&now>=a.at()&&now-a.at()<=age?Freshness.CURRENT:Freshness.STALE;
 }
 /** Query access is explicit; current requester must be a live member.
  * Historical/stale facts require opt-in and never include transfer advice. */
 public List<View> view(UUID requester,long now,long age,boolean historical,Predicate<UUID> allowed){
   if(!active.containsKey(requester))return List.of();
   return history().stream().filter(a->allowed.test(a.actor())).map(a->{
     var state=freshness(a,now,age);var m=members.get(a.actor());
     boolean eligible=state==Freshness.CURRENT&&m!=null&&m.generation().equals(a.generation())&&m.at()<=a.at()&&now>=m.at()&&now-m.at()<=age;
     return new View(a,state,eligible?m.transferable():Map.of(),eligible?m.at():-1);
   }).filter(v->historical||v.freshness()==Freshness.CURRENT).toList();
 }
 public List<Member> query(UUID requester,String item,long now,long age,Predicate<UUID> allowed){
   return view(requester,now,age,false,allowed).stream().filter(v->!v.assets().actor().equals(requester)&&v.transferable().getOrDefault(item,0)>0)
      .map(v->new Member(v.assets().actor(),v.assets().generation(),v.transferableAt(),v.transferable())).toList();
 }
}
