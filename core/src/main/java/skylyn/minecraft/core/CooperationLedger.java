package skylyn.minecraft.core;
import java.util.*;
/** L2 social commitments, not ownership or native permission. Host must authenticate callers. */
public final class CooperationLedger {
 public enum Kind { REQUEST, OFFER }
 public enum Status { PROPOSED, AGREED, DECLINED, WITHDRAWN, EXPIRED }
 public record Terms(UUID id,UUID proposer,UUID recipient,Kind kind,String world,String purpose,
 Map<String,Long> quantities,Set<String> resources,long expires){
  public Terms{Objects.requireNonNull(id);Objects.requireNonNull(proposer);Objects.requireNonNull(recipient);Objects.requireNonNull(kind);Objects.requireNonNull(world);Objects.requireNonNull(purpose);
   quantities=Map.copyOf(quantities);resources=Set.copyOf(resources);
   if(proposer.equals(recipient)||world.isBlank()||purpose.isBlank()||expires<0||quantities.values().stream().anyMatch(v->v<=0))throw new IllegalArgumentException("terms");}
 }
 public record Agreement(Terms terms,Status status,long revision){}
 private final Map<UUID,Agreement> entries=new HashMap<>();
 public Optional<Agreement> get(UUID id){return Optional.ofNullable(entries.get(id));}
 public boolean propose(UUID caller,Terms t,long now){
  if(!t.proposer().equals(caller)||now<0||now>t.expires()||entries.containsKey(t.id()))return false;
  entries.put(t.id(),new Agreement(t,Status.PROPOSED,1));return true;
 }
 public boolean respond(UUID caller,UUID id,long revision,boolean accept,long now){
  var a=entries.get(id);if(a==null||a.status()!=Status.PROPOSED||a.revision()!=revision||!a.terms().recipient().equals(caller)||now<0||now>a.terms().expires())return false;
  entries.put(id,new Agreement(a.terms(),accept?Status.AGREED:Status.DECLINED,revision+1));return true;
 }
 public boolean withdraw(UUID caller,UUID id,long revision){
  var a=entries.get(id);if(a==null||a.revision()!=revision||!(a.status()==Status.PROPOSED||a.status()==Status.AGREED)||!(a.terms().proposer().equals(caller)||a.terms().recipient().equals(caller)))return false;
  entries.put(id,new Agreement(a.terms(),Status.WITHDRAWN,revision+1));return true;
 }
 public void expire(long now){
  for(var a:List.copyOf(entries.values()))if(now>a.terms().expires()&&(a.status()==Status.PROPOSED||a.status()==Status.AGREED))entries.put(a.terms().id(),new Agreement(a.terms(),Status.EXPIRED,a.revision()+1));
 }
 public boolean current(UUID id,long revision,String world,long now){
  var a=entries.get(id);return a!=null&&a.status()==Status.AGREED&&a.revision()==revision&&a.terms().world().equals(world)&&now>=0&&now<=a.terms().expires();
 }
}
