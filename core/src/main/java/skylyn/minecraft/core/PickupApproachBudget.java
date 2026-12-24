package skylyn.minecraft.core;

import java.util.*;
/** Per pickup job, bounded station attempts. An arrival is not a pickup receipt. */
public final class PickupApproachBudget<T> {
 private static final int MAX_DROPS=32, MAX_STATIONS=4;
 private final Map<UUID,Set<T>> tried=new HashMap<>();
 public boolean mayTry(UUID drop,T station,T current){
   Objects.requireNonNull(drop);Objects.requireNonNull(station);
   if(station.equals(current))return false;
   var sites=tried.get(drop);
   return sites==null?tried.size()<MAX_DROPS:sites.size()<MAX_STATIONS&&!sites.contains(station);
 }
 public boolean hasAttempts(UUID drop){
   var sites=tried.get(drop);
   return sites==null?tried.size()<MAX_DROPS:sites.size()<MAX_STATIONS;
 }
 public boolean record(UUID drop,T station,T current){
   if(!mayTry(drop,station,current))return false;
   return tried.computeIfAbsent(drop,k->new HashSet<>()).add(station);
 }
}
