package skylyn.minecraft.core;
import java.util.*;
/** Stable group-owned site intent, independent of task leases and physical registration. */
public final class FacilitySitePlan<T>{
 private final Map<String,T> sites=new LinkedHashMap<>();
 public Optional<T> site(String role){return Optional.ofNullable(sites.get(role));}
 public boolean allows(String role,T site){return site!=null&&(!sites.containsKey(role)||Objects.equals(sites.get(role),site))&&sites.entrySet().stream().noneMatch(e->!e.getKey().equals(role)&&Objects.equals(e.getValue(),site));}
 public boolean assign(String role,T site){if(role==null||role.isBlank()||!allows(role,site)||!sites.containsKey(role)&&sites.size()>=16)return false;sites.putIfAbsent(role,site);return true;}
 public Map<String,T> snapshot(){return Map.copyOf(sites);}
}
