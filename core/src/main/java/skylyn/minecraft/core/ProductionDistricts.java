package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L2 organizational intent. Neither a district nor a facility slot grants land access. */
public final class ProductionDistricts {
 public enum Kind { WORKSHOP, STORAGE, FARM, FOREST, MINE, FORAGE, SEED }
 public record District(UUID id,Kind kind,Cell anchor,long observedAt,boolean peripheral){}
 private final Map<Kind,District> base=new EnumMap<>(Kind.class);
 private final Map<UUID,District> outer=new LinkedHashMap<>();
 public Optional<District> base(Kind kind){return Optional.ofNullable(base.get(kind));}
 public boolean establish(Kind kind,Cell anchor,long now){
   Objects.requireNonNull(kind);Objects.requireNonNull(anchor);
   if(!Set.of(Kind.WORKSHOP,Kind.STORAGE,Kind.FARM).contains(kind)||now<0)return false;
   var prior=base.get(kind);
   if(prior!=null)return prior.anchor().equals(anchor);
   if(base.values().stream().anyMatch(d->d.anchor().equals(anchor)))return false;
   base.put(kind,new District(UUID.randomUUID(),kind,anchor,now,false));return true;
 }
 public static Kind facilityKind(String role){return WarehouseNetwork.storageRole(role)?Kind.STORAGE:Kind.WORKSHOP;}
 /** Prefer compact same-function clusters, separate distinct functions without a rigid compass template. */
 public double facilityBias(String role,Cell site){
   Kind kind=facilityKind(role);
   double value=base(kind).map(d->Math.max(-18,12-3*Math.abs(BaseLayoutAdvisor.distance(d.anchor(),site)-3))).orElse(0.0);
   for(var d:base.values())if(d.kind()!=kind)value-=Math.max(0,5-BaseLayoutAdvisor.distance(d.anchor(),site))*5;
   return value;
 }
 public double farmBias(Cell site){
   double value=base(Kind.FARM).map(d->Math.max(-16,12-2*BaseLayoutAdvisor.distance(d.anchor(),site))).orElse(0.0);
   for(var d:base.values())if(d.kind()!=Kind.FARM)value-=Math.max(0,5-BaseLayoutAdvisor.distance(d.anchor(),site))*4;
   return value;
 }
 public static Kind resourceKind(String kind){return switch(kind){
   case "materials" -> Kind.FOREST;case "minerals" -> Kind.MINE;case "food" -> Kind.FORAGE;case "seed" -> Kind.SEED;default -> null;
 };}
 /** Record a station from an actual observed stand, with finite scope and recent evidence.
  * Updating a cluster does not move its anchor or create a building. */
 public Optional<District> observe(Kind kind,Cell station,long now){
   if(kind==null||station==null||now<0||Set.of(Kind.WORKSHOP,Kind.STORAGE,Kind.FARM).contains(kind))return Optional.empty();
   outer.values().removeIf(d->now<d.observedAt()||now-d.observedAt()>2400);
   var near=outer.values().stream().filter(d->d.kind()==kind&&ExpeditionHints.distance2(d.anchor(),station)<=64)
      .min(Comparator.comparingDouble(d->ExpeditionHints.distance2(d.anchor(),station))).orElse(null);
   if(near!=null){outer.put(near.id(),new District(near.id(),kind,near.anchor(),now,true));return Optional.empty();}
   if(outer.size()>=12||outer.values().stream().filter(d->d.kind()==kind).count()>=3)return Optional.empty();
   var created=new District(UUID.randomUUID(),kind,station,now,true);outer.put(created.id(),created);return Optional.of(created);
 }
 public List<District> snapshot(long now){
   var result=new ArrayList<>(base.values());outer.values().stream().filter(d->now>=d.observedAt()&&now-d.observedAt()<=2400).forEach(result::add);return List.copyOf(result);
 }
 /** A later facility must preserve service for earlier real and planned sites. */
 public static boolean admitsSlot(Cell center,Set<Cell> stands,Map<String,Cell> real,Map<String,Cell> planned,Set<Cell> plots,String role,Cell site){
   var all=new TreeMap<>(real);
   planned.forEach(all::putIfAbsent);
   var prior=all.get(role);
   if(prior!=null)return prior.equals(site);
   var before=SettlementSpaceAdvisor.layout(center,stands,all,plots);
   return SettlementSpaceAdvisor.admits(before,stands,all,plots,role,site);
 }
}
