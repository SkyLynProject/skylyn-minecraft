package skylyn.minecraft.core;
import java.util.*;
/** Group L2 facility registry. It records only confirmed placements and exclusive construction intent.
 * Host still owns all access, block identity, region and inventory checks. */
public final class SharedFacilityBoard<T> {
 private record Lease(UUID owner,long until){}
 private final Map<String,T> facilities=new HashMap<>();
 private final Map<String,Lease> leases=new HashMap<>();
 public Optional<T> site(String role){return Optional.ofNullable(facilities.get(role));}
 public boolean reserved(String role,long now){var lease=leases.get(role);return lease!=null&&lease.until>=now;}
 public boolean mayBuild(String role,UUID actor,long now){
   var p=leases.get(role);return !facilities.containsKey(role)&&(p==null||p.until<now||p.owner.equals(actor));
 }
 public boolean reserve(String role,UUID actor,long now,long until){
   if(until<now||!mayBuild(role,actor,now))return false;leases.put(role,new Lease(actor,until));return true;
 }
 public boolean confirm(String role,UUID actor,T site,long now){
   var p=leases.get(role);if(p==null||p.until<now||!p.owner.equals(actor)||facilities.containsKey(role)||site==null||facilities.containsValue(site))return false;
   facilities.put(role,Objects.requireNonNull(site));leases.remove(role);return true;
 }
 /** New-session recovery, after current host identity, scope and physical evidence checks. */
 public boolean recover(String role,T site,boolean verified){
   if(!verified||site==null||facilities.containsKey(role)||facilities.containsValue(site)||leases.containsKey(role))return false;
   facilities.put(role,site);return true;
 }
 public void invalidate(String role,T site){facilities.remove(role,site);}
 public void release(String role,UUID actor){var p=leases.get(role);if(p!=null&&p.owner.equals(actor))leases.remove(role);}
 public void releaseActor(UUID actor){leases.values().removeIf(p->p.owner.equals(actor));}
 public void expire(long now){leases.values().removeIf(p->p.until<now);}
 public Map<String,T> snapshot(){return Map.copyOf(facilities);}
}
