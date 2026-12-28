package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L0 shared map. Only explicit L4 observations enter; unknown is not air or a route. */
public final class ObservedWorldMap {
 public record Fact(String block,UUID observer,long tick){}
 public record Frontier(Cell cell,int unknown,double score){}
 public static final int ARCHIVE_FACTS=2048,ARCHIVE_STANDS=512,ARCHIVE_SECTORS=512;
 public record CellFact(Cell cell,Fact fact){
   public CellFact{Objects.requireNonNull(cell);Objects.requireNonNull(fact);Objects.requireNonNull(fact.observer());if(fact.tick()<0||fact.block()==null||fact.block().length()>128)throw new IllegalArgumentException();}
 }
 public record Snapshot(List<CellFact> facts,Map<Cell,Long> stands,Map<Cell,Long> surveyed){
   public Snapshot{facts=List.copyOf(facts);stands=Map.copyOf(stands);surveyed=Map.copyOf(surveyed);
     if(facts.size()>ARCHIVE_FACTS||stands.size()>ARCHIVE_STANDS||surveyed.size()>ARCHIVE_SECTORS||facts.stream().map(CellFact::cell).distinct().count()!=facts.size()||stands.values().stream().anyMatch(t->t<0)||surveyed.values().stream().anyMatch(t->t<0))throw new IllegalArgumentException("map snapshot");}
   public static Snapshot empty(){return new Snapshot(List.of(),Map.of(),Map.of());}
 }
 private final LinkedHashMap<Cell,Fact> historical=new LinkedHashMap<>();
 private final LinkedHashMap<Cell,Long> oldStands=new LinkedHashMap<>();
 private long peerReobservations;
 private final int cap;private final LinkedHashMap<Cell,Fact> facts=new LinkedHashMap<>();
 // Monotonic membership-mutation epoch; used only by a single frontier invocation.
 // The map is already a single-thread-owned L0 object, not a concurrent map.
 private long factEpoch;
 private final Map<Cell,Integer> sectorCounts=new HashMap<>();
 // Session-wide, bounded distinct sector identities. At capacity new
 // novelty becomes unknown, not a reason to award repeated discovery.
 private final Set<Cell> discoveredSectors=new HashSet<>();
 private static final int DISCOVERY_CAP=65536;
 private final LinkedHashMap<Cell,Long> stands=new LinkedHashMap<>();
 private final LinkedHashMap<Cell,Long> surveyed=new LinkedHashMap<>();
 public ObservedWorldMap(int cap){if(cap<64||cap>65536)throw new IllegalArgumentException();this.cap=cap;}
 private static <K,V> void bounded(LinkedHashMap<K,V> m,K key,V v,int cap){m.remove(key);m.put(key,v);while(m.size()>cap)m.remove(m.keySet().iterator().next());}
 /** Recent resource facts use insertion-ordered maps. A full cache may
  * evict an old hint but must not reject a newly observed legal source.
  * Older evidence cannot replace a newer observation of the same cell. */
 public static <K,V> boolean rememberRecent(Map<K,V> facts,K key,V value,int limit,java.util.function.ToLongFunction<V> time){
   if(limit<1)throw new IllegalArgumentException("capacity");
   var old=facts.get(key);
   if(old!=null&&time.applyAsLong(old)>time.applyAsLong(value))return false;
   facts.remove(key);facts.put(key,value);
   while(facts.size()>limit)facts.remove(facts.keySet().iterator().next());
   return true;
 }
 public record Observation(boolean newCell,boolean newResidentSector,boolean newDiscoveredSector){
   public Observation(boolean newCell,boolean newResidentSector){this(newCell,newResidentSector,false);}
 }
 public boolean observe(Cell p,String block,UUID actor,long tick){return observeDetailed(p,block,actor,tick).newCell();}
 public Observation observeDetailed(Cell p,String block,UUID actor,long tick){
   Objects.requireNonNull(p);Objects.requireNonNull(block);Objects.requireNonNull(actor);
   var old=facts.get(p);if(old!=null&&old.tick()>tick)return new Observation(false,false);
   var sector=sector(p);boolean newSector=old==null&&!sectorCounts.containsKey(sector);
   if(old!=null&&!old.observer().equals(actor)&&old.block().equals(block))peerReobservations++;
   // A newly resident cell can evict another cell. Replacing the fact for a
   // resident key changes content/recency, not membership; no epoch needed.
   if(old==null)factEpoch++;
   historical.remove(p);facts.remove(p);facts.put(p,new Fact(block,actor,tick));
   if(old==null)sectorCounts.merge(sector,1,Integer::sum);
   while(facts.size()>cap){
     var evicted=facts.keySet().iterator().next();facts.remove(evicted);
     sectorCounts.computeIfPresent(sector(evicted),(k,n)->n==1?null:n-1);
   }
   boolean discovered=discoveredSectors.size()<DISCOVERY_CAP&&discoveredSectors.add(sector);
   return new Observation(old==null,newSector,discovered);
 }
 public Optional<Fact> fact(Cell p){return Optional.ofNullable(facts.get(p));}
 public List<CellFact> localFacts(Cell origin,long now,long age,int radius,int limit,java.util.function.Predicate<String> kind){
   if(radius<0||radius>4||age<0||limit<1||limit>64)throw new IllegalArgumentException();
   var result=new ArrayList<CellFact>();
   for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++)for(int z=-radius;z<=radius;z++){
     if(x*x+y*y+z*z>radius*radius)continue;
     var p=origin.offset(x,y,z);var f=facts.get(p);
     if(f!=null&&now>=f.tick()&&now-f.tick()<=age&&kind.test(f.block()))result.add(new CellFact(p,f));
   }
   return result.stream().sorted(Comparator.comparingDouble((CellFact e)->distance2(e.cell(),origin)).thenComparing(e->e.fact().block())).limit(limit).toList();
 }
 public int size(){return facts.size();}
 public int historicalSize(){return historical.size();}
 public long peerReobservations(){return peerReobservations;}
 public Optional<Fact> historicalFact(Cell p){return Optional.ofNullable(historical.get(p));}
 public List<CellFact> historicalNear(Cell origin,long now,int limit){
   return historical.entrySet().stream().filter(e->now>=e.getValue().tick()&&now-e.getValue().tick()<=168000&&distance2(origin,e.getKey())<=100)
     .sorted(Comparator.comparingDouble(e->distance2(origin,e.getKey()))).limit(Math.max(0,Math.min(32,limit))).map(e->new CellFact(e.getKey(),e.getValue())).toList();
 }
 private static <K,V> Map<K,V> tail(Map<K,V> m,int cap){
   var r=new LinkedHashMap<K,V>();m.entrySet().stream().skip(Math.max(0,m.size()-cap)).forEach(e->r.put(e.getKey(),e.getValue()));return r;
 }
 public Snapshot snapshot(){return snapshot(c->true);}
 public Snapshot snapshot(java.util.function.Predicate<Cell> within){
   var all=new LinkedHashMap<>(historical);all.putAll(facts);
   all.keySet().removeIf(c->!within.test(c));
   var st=new LinkedHashMap<>(oldStands);st.putAll(stands);st.keySet().removeIf(c->!within.test(c));
   var sv=new LinkedHashMap<>(surveyed);sv.keySet().removeIf(c->!within.test(new Cell(c.x()*4,c.y()*3,c.z()*4)));
   return new Snapshot(tail(all,ARCHIVE_FACTS).entrySet().stream().map(e->new CellFact(e.getKey(),e.getValue())).toList(),tail(st,ARCHIVE_STANDS),tail(sv,ARCHIVE_SECTORS));
 }
 public void restoreHistory(Snapshot snap){
   if(!facts.isEmpty()||!historical.isEmpty())throw new IllegalStateException("map already populated");
   for(var e:snap.facts()){historical.put(e.cell(),e.fact());discoveredSectors.add(sector(e.cell()));}
   oldStands.putAll(snap.stands());surveyed.putAll(snap.surveyed());discoveredSectors.addAll(snap.surveyed().keySet());
 }
 public Set<Cell> historicalStands(long now){
   var r=new HashSet<Cell>();oldStands.forEach((p,t)->{if(now>=t&&now-t<=24000)r.add(p);});return Set.copyOf(r);
 }
 /** Recent stand hints, detached from live host and filtered by the caller's region. */
 public Set<Cell> stands(long now,java.util.function.Predicate<Cell> within){
   var out=new HashSet<Cell>();stands.forEach((p,t)->{if(now>=t&&now-t<=1200&&within.test(p))out.add(p);});return Set.copyOf(out);
 }
 /** Coarse observed coverage, not loaded chunks or total world size. */
 public int observedSectors(){return sectorCounts.size();}

 /** Stand evidence is separate from block identity; host must recheck actual traversal. */
 public void stand(Cell p,long now,boolean verified){oldStands.remove(p);if(verified)bounded(stands,p,now,2048);else stands.remove(p);}
 public void surveyed(Cell p,long now){bounded(surveyed,sector(p),now,2048);}
 public boolean recentlySurveyed(Cell p,long now,long age){var t=surveyed.get(sector(p));return t!=null&&now>=t&&now-t<age;}
 public static Cell surveySector(Cell p){return sector(p);}
 private static Cell sector(Cell p){return new Cell(Math.floorDiv(p.x(),4),Math.floorDiv(p.y(),3),Math.floorDiv(p.z(),4));}
 public boolean retry(Cell p,long now){var t=surveyed.get(sector(p));return t==null||now-t>=600;}
 public int unknown(Cell p){return unknown(p,c->true);}
 public int unknown(Cell p,java.util.function.Predicate<Cell> within){
   int n=0;
   for(int dx=-3;dx<=3;dx+=3)for(int dz=-3;dz<=3;dz+=3)for(int dy=0;dy<=2;dy+=2){
     var q=p.offset(dx,dy,dz);if(within.test(q)&&!facts.containsKey(q))n++;
   }
   return n;
 }
 /** One invocation only. Neighbor coordinates lie in a 31 x 11 x 31 box
  * about origin; integer-wrap edges use the authoritative map instead.
  * No callback is memoized. Read the epoch AFTER each callback, so reentry,
  * writes and eviction during a callback invalidate all earlier membership hints. */
 private final class FrontierMemo {
   private static final int WIDTH=31,HEIGHT=11,SIZE=WIDTH*HEIGHT*WIDTH;
   private final Cell origin;
   private final boolean enabled;
   private long epoch;
   private byte[] membership;
   FrontierMemo(Cell origin){
     this.origin=origin;
     // Only enable when the entire possible query box cannot wrap int
     // coordinates. Small maps and integer-boundary origins use the original lookup.
     enabled=facts.size()>=128&&origin!=null
       &&origin.x()>=Integer.MIN_VALUE+15&&origin.x()<=Integer.MAX_VALUE-15
       &&origin.y()>=Integer.MIN_VALUE+4&&origin.y()<=Integer.MAX_VALUE-6
       &&origin.z()>=Integer.MIN_VALUE+15&&origin.z()<=Integer.MAX_VALUE-15;
   }
   boolean observed(Cell q,int i){
     if(membership==null){membership=new byte[SIZE];epoch=factEpoch;}
     else if(epoch!=factEpoch){Arrays.fill(membership,(byte)0);epoch=factEpoch;}
     byte v=membership[i];
     if(v==0){v=(byte)(facts.containsKey(q)?1:2);membership[i]=v;}
     return v==1;
   }
   int unknown(Cell p,java.util.function.Predicate<Cell> within){
     if(!enabled)return ObservedWorldMap.this.unknown(p,within);
     // Distance <=12 and vertical <=4 were checked before each neighborhood.
     // With safe origin bounds, relative coordinates and offsets cannot wrap.
     int base=((p.y()-origin.y()+4)*WIDTH+(p.x()-origin.x()+15))*WIDTH+(p.z()-origin.z()+15);
     int n=0;
     for(int dx=-3;dx<=3;dx+=3)for(int dz=-3;dz<=3;dz+=3)for(int dy=0;dy<=2;dy+=2){
       var q=p.offset(dx,dy,dz);
       if(within.test(q)&&!observed(q,base+dy*WIDTH*WIDTH+dx*WIDTH+dz))n++;
     }
     return n;
   }
 }
 public List<Frontier> frontiers(Cell origin,long now,int limit){return frontiers(origin,now,limit,c->true);}
 public List<Frontier> frontiers(Cell origin,long now,int limit,java.util.function.Predicate<Cell> within){
   return frontiers(origin,now,limit,within,c->true);
 }
 public List<Frontier> frontiers(Cell origin,long now,int limit,java.util.function.Predicate<Cell> within,java.util.function.Predicate<Cell> eligible){
   return rankedFrontiers(origin,now,limit,within,eligible,4,18);
 }
 /** Recovery only: revisit the same bounded recent stand evidence with a lower
  * information threshold. Never offers a wholly known neighborhood. */
 public List<Frontier> recoveryFrontiers(Cell origin,long now,int limit,java.util.function.Predicate<Cell> within,java.util.function.Predicate<Cell> eligible){
   return rankedFrontiers(origin,now,limit,within,eligible,1,3);
 }
 private List<Frontier> rankedFrontiers(Cell origin,long now,int limit,java.util.function.Predicate<Cell> within,java.util.function.Predicate<Cell> eligible,int minimumUnknown,int maximumUnknown){
   if(limit<=0)return List.of();
   // Keep the original LinkedHashMap encounter order and iterator fail-fast
   // behavior. Predicates are arbitrary callbacks: never cache or reorder them.
   Objects.requireNonNull(within);Objects.requireNonNull(eligible);
   var memo=new FrontierMemo(origin);
   var ranked=new ArrayList<Frontier>();
   for(var e:stands.entrySet()){
     if(!(now>=e.getValue()&&now-e.getValue()<=1200&&retry(e.getKey(),now)))continue;
     var p=e.getKey();
     if(!within.test(p)||!eligible.test(p)||Math.abs((long)p.y()-origin.y())>4)continue;
     double d=distance2(p,origin);
     if(d<9||d>144)continue;
     int n=memo.unknown(p,within);
     if(n>=minimumUnknown&&n<=maximumUnknown)ranked.add(new Frontier(p,n,n*1.8-Math.sqrt(d)*.45));
   }
   ranked.sort(Comparator.comparingDouble(Frontier::score).reversed().thenComparingInt(f->f.cell().x()).thenComparingInt(f->f.cell().z()).thenComparingInt(f->f.cell().y()));
   // Offer distinct frontier sectors first, rather than filling the budget with adjacent stands.
   int cap=Math.min(32,limit);var out=new ArrayList<Frontier>();var sectors=new HashSet<Cell>();var chosen=new HashSet<Cell>();
   for(var f:ranked){if(sectors.add(sector(f.cell()))){out.add(f);chosen.add(f.cell());if(out.size()>=cap)return List.copyOf(out);}}
   for(var f:ranked)if(chosen.add(f.cell())){out.add(f);if(out.size()>=cap)break;}
   return List.copyOf(out);
 }
 private static double distance2(Cell a,Cell b){double x=(double)a.x()-b.x(),y=(double)a.y()-b.y(),z=(double)a.z()-b.z();return x*x+y*y+z*z;}
}
