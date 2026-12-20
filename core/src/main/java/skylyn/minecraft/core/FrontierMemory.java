package skylyn.minecraft.core;
import java.util.*;

/** Shared finite L2 observation/travel history. L0 ranks visible traversable candidates.
 * Neither memory nor ranking grants land access or creates a path. */
public final class FrontierMemory<P> {
 private record Entry(int visits,int failures,long retry,long touched){}
 private final int capacity;private final Map<P,Entry> entries=new LinkedHashMap<>();
 public FrontierMemory(int capacity){if(capacity<1||capacity>4096)throw new IllegalArgumentException();this.capacity=capacity;}
 private void write(P p,Entry e){entries.remove(p);entries.put(p,e);while(entries.size()>capacity){var it=entries.keySet().iterator();it.next();it.remove();}}
 public void arrived(P p,long now){var old=entries.get(p);write(p,new Entry(old==null?1:Math.min(1000,old.visits+1),0,old==null?0:old.retry,now));}
 public void surveyed(P p,long now){var old=entries.get(p);write(p,new Entry(old==null?1:old.visits,0,now+300,now));}
 public void blocked(P p,long now){var old=entries.get(p);int n=old==null?1:Math.min(5,old.failures+1);write(p,new Entry(old==null?0:old.visits,n,now+Math.min(1200,80L<<n),now));}
 public boolean retry(P p,long now){var old=entries.get(p);return old==null||now>=old.retry;}
 public int visits(P p){var e=entries.get(p);return e==null?0:e.visits;}
 public int size(){return entries.size();}
 public record Candidate<P>(P site,double distance,int vertical,boolean visible,boolean standable,boolean allowed,boolean hazardous,double opportunity,int neighborhoodVisits){}
 public record Ranked<P>(P site,double score){}
 public List<Ranked<P>> rank(Collection<Candidate<P>> candidates,long now,int limit){
  if(limit<1||limit>64)throw new IllegalArgumentException();
  return candidates.stream().filter(c->c.visible&&c.standable&&c.allowed&&!c.hazardous&&retry(c.site,now)&&c.distance>0&&Double.isFinite(c.distance)&&Double.isFinite(c.opportunity)&&c.neighborhoodVisits>=0)
   .map(c->new Ranked<>(c.site,14.0/(1+visits(c.site))+10.0/(1+Math.min(32,c.neighborhoodVisits))+Math.min(6,c.distance)+Math.min(3,Math.abs(c.vertical))*0.8+Math.max(0,Math.min(6,c.opportunity))))
   .sorted(Comparator.<Ranked<P>>comparingDouble(Ranked::score).reversed()).limit(limit).toList();
 }
}
