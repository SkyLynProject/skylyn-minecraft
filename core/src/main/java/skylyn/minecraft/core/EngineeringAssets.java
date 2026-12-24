package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L2 engineering history. Native re-observation is required before current use. */
public final class EngineeringAssets {
 public static final int MAX_ASSETS=64,MAX_CELLS=64;
 public enum Kind { BASE, STORAGE, WORKSHOP, ROAD, SHELTER, LIGHT, MINE }
 public enum Requirement { BLOCK, AIR, STABLE_FLOOR }
 public enum State { UNKNOWN, INTACT, CHANGED }
 public record CellSpec(Cell cell,Requirement requirement,String expected){
   public CellSpec{Objects.requireNonNull(cell);Objects.requireNonNull(requirement);Objects.requireNonNull(expected);
     if(expected.length()>128||requirement==Requirement.BLOCK&&expected.isBlank()||requirement!=Requirement.BLOCK&&!expected.isEmpty())throw new IllegalArgumentException();}
 }
 public record Asset(UUID id,Kind kind,Cell anchor,long at,boolean constructionComplete,List<CellSpec> cells){
   public Asset{Objects.requireNonNull(id);Objects.requireNonNull(kind);Objects.requireNonNull(anchor);cells=List.copyOf(cells);
     if(at<0||cells.isEmpty()||cells.size()>MAX_CELLS||cells.stream().map(CellSpec::cell).distinct().count()!=cells.size())throw new IllegalArgumentException();}
 }
 public record Observation(State state,long at){public Observation{Objects.requireNonNull(state);if(at<0)throw new IllegalArgumentException();}}
 public record Audit(int intact,int changed,int unknown,boolean constructionComplete){}
 private final LinkedHashMap<UUID,Asset> assets=new LinkedHashMap<>();
 private final Map<UUID,Map<Cell,Observation>> current=new HashMap<>();
 private final Map<UUID,LinkedHashSet<UUID>> users=new HashMap<>();
 private final Map<UUID,Long> transitions=new HashMap<>();
 public record Usage(int distinctActors,long transitions){}
 public Usage usage(UUID id){return new Usage(users.getOrDefault(id,new LinkedHashSet<>()).size(),transitions.getOrDefault(id,0L));}
 /** Called only for an observed adjacent ground transition onto an intact
  * documented road; returns the asset identity on first observed use by actor. */
 public Optional<UUID> roadUse(Cell floor,UUID actor,long now){
   Objects.requireNonNull(actor);
   if(!intact(Kind.ROAD,floor,now))return Optional.empty();
   for(var a:assets.values())if(a.kind()==Kind.ROAD&&state(a.id(),floor,now)==State.INTACT){
     var u=users.computeIfAbsent(a.id(),k->new LinkedHashSet<>());
     transitions.merge(a.id(),1L,(x,y)->Math.min(1_000_000L,x+y));
     if(u.size()<128&&u.add(actor))return Optional.of(a.id());
     return Optional.empty();
   }
   return Optional.empty();
 }
 public void record(Asset a){
   var old=assets.get(a.id());if(old!=null&&(old.kind()!=a.kind()||!old.anchor().equals(a.anchor())||a.at()<old.at()))throw new IllegalArgumentException("identity");
   if(old!=null&&old.cells().equals(a.cells())&&old.constructionComplete()==a.constructionComplete())return;
   assets.remove(a.id());assets.put(a.id(),a);
   var observed=current.get(a.id());
   if(observed!=null&&old!=null){
     var unchanged=new HashSet<>(old.cells());unchanged.retainAll(a.cells());
     var retained=new HashSet<Cell>();unchanged.forEach(c->retained.add(c.cell()));
     observed.keySet().retainAll(retained);
   }else current.remove(a.id());
   while(assets.size()>MAX_ASSETS){var id=assets.keySet().iterator().next();assets.remove(id);current.remove(id);users.remove(id);transitions.remove(id);}
 }
 public void restoreHistory(Collection<Asset> list){
   if(!assets.isEmpty()||list.size()>MAX_ASSETS)throw new IllegalArgumentException();
   var checked=new LinkedHashMap<UUID,Asset>();
   for(var a:list)if(checked.putIfAbsent(a.id(),a)!=null)throw new IllegalArgumentException("duplicate asset");
   assets.putAll(checked);
 }
 public List<Asset> snapshot(){return List.copyOf(assets.values());}
 public boolean observe(UUID id,CellSpec spec,boolean matches,long now){
   var a=assets.get(id);if(a==null||now<a.at()||!a.cells().contains(spec))return false;
   var m=current.computeIfAbsent(id,k->new HashMap<>());var old=m.get(spec.cell());
   if(old!=null&&old.at()>now)return false;
   m.put(spec.cell(),new Observation(matches?State.INTACT:State.CHANGED,now));return true;
 }
 public State state(UUID id,Cell cell,long now){
   var o=current.getOrDefault(id,Map.of()).get(cell);return o==null||now<o.at()||now-o.at()>600?State.UNKNOWN:o.state();
 }
 public Audit audit(Asset a,long now){
   int intact=0,changed=0,unknown=0;
   for(var c:a.cells())switch(state(a.id(),c.cell(),now)){case INTACT->intact++;case CHANGED->changed++;case UNKNOWN->unknown++;}
   return new Audit(intact,changed,unknown,a.constructionComplete());
 }
 /** Advisory repair needs only. No permission to replace another's block. */
 public List<CellSpec> maintenance(Asset a,long now){return a.cells().stream().filter(c->state(a.id(),c.cell(),now)==State.CHANGED).toList();}
 private State latest(Kind kind,Cell cell,long now){
   Observation best=null;
   for(var a:assets.values())if(a.kind()==kind){
     var o=current.getOrDefault(a.id(),Map.of()).get(cell);
     if(o!=null&&now>=o.at()&&now-o.at()<=600&&(best==null||o.at()>best.at()||o.at()==best.at()&&o.state()==State.CHANGED))best=o;
   }
   return best==null?State.UNKNOWN:best.state();
 }
 public boolean changed(Kind kind,Cell cell,long now){return latest(kind,cell,now)==State.CHANGED;}
 public boolean intact(Kind kind,Cell cell,long now){return latest(kind,cell,now)==State.INTACT;}
}
