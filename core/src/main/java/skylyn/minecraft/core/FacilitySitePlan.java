package skylyn.minecraft.core;
import java.util.*;
/** Stable group-owned site intent, independent of task leases and physical registration. */
public final class FacilitySitePlan<T>{
 private final Map<String,T> sites=new LinkedHashMap<>();
 private record Rejected<T>(String role,T site){}
 private final Map<Rejected<T>,Long> rejected=new LinkedHashMap<>();
 public boolean mayRetry(String role,T site,long now){
   rejected.entrySet().removeIf(e->e.getValue()<=now);
   return !rejected.containsKey(new Rejected<>(role,site));
 }
 /** Host supplies a fresh absence observation and verifies no accepted or
  * unresolved effect. A planned coordinate is not ownership of a building. */
 public boolean releaseUnbuilt(String role,T expected,long now,boolean absenceObserved,boolean registered,boolean unresolved){
   if(now<0||!absenceObserved||registered||unresolved||expected==null||!Objects.equals(sites.get(role),expected))return false;
   rejected.entrySet().removeIf(e->e.getValue()<=now);
   if(rejected.size()>=64)return false;
   sites.remove(role,expected);rejected.put(new Rejected<>(role,expected),now+400);return true;
 }
 /** Prospective check for a replacement: ignore only this role's old site.
  * Other role reservations remain exclusive. */
 public boolean allowsReplacement(String role,T expected,T alternative){
   return role!=null&&expected!=null&&alternative!=null&&!expected.equals(alternative)
     &&Objects.equals(sites.get(role),expected)
     &&sites.entrySet().stream().noneMatch(e->!e.getKey().equals(role)&&Objects.equals(e.getValue(),alternative));
 }
 /** Atomic owner-thread plan update after a qualified review. No physical
  * authority: registered, leased or uncertain effects cannot be relocated. */
 public boolean relocateUnbuilt(String role,T expected,T alternative,long now,boolean absenceObserved,
     boolean registered,boolean leased,boolean unresolved,boolean alternativeAdmitted){
   if(now<0||role==null||role.equals("table")||!absenceObserved||registered||leased||unresolved||!alternativeAdmitted
      ||!allowsReplacement(role,expected,alternative)||!mayRetry(role,alternative,now)||rejected.size()>=64)return false;
   sites.put(role,alternative);rejected.put(new Rejected<>(role,expected),now+2400);return true;
 }
 public Optional<T> site(String role){return Optional.ofNullable(sites.get(role));}
 public boolean allows(String role,T site){return site!=null&&(!sites.containsKey(role)||Objects.equals(sites.get(role),site))&&sites.entrySet().stream().noneMatch(e->!e.getKey().equals(role)&&Objects.equals(e.getValue(),site));}
 public boolean assign(String role,T site){if(role==null||role.isBlank()||!allows(role,site)||!sites.containsKey(role)&&sites.size()>=16)return false;sites.putIfAbsent(role,site);return true;}
 public Map<String,T> snapshot(){return Map.copyOf(sites);}
}
