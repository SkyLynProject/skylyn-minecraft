package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;

/** Historical traversal hints, not a world pathfinder: the host must validate each next local leg.
 * Reverse travel is only a suggestion; blocked segments have a bounded backoff. */
public final class TravelMemory<P> {
 public record Traversal<P>(P from,P to,long at){
  public Traversal{Objects.requireNonNull(from);Objects.requireNonNull(to);if(from.equals(to)||at<0)throw new IllegalArgumentException();}
 }
 public List<Traversal<P>> snapshot(int limit){
  var out=new ArrayList<Traversal<P>>();
  graph.forEach((from,edges)->edges.forEach((to,link)->{if(link.retry==0)out.add(new Traversal<>(from,to,link.seen));}));
  return out.stream().sorted(Comparator.comparingLong((Traversal<P> t)->t.at()).reversed()).limit(Math.max(0,Math.min(512,limit))).toList();
 }
 public void restoreHints(Collection<Traversal<P>> edges){
   edges.stream().sorted(Comparator.comparingLong(Traversal<P>::at)).forEach(edge->link(edge.from(),edge.to(),edge.at()));
 }
 private record Link(long seen,long retry){}
 private final int capacity,degree;
 private final Map<P,LinkedHashMap<P,Link>> graph=new LinkedHashMap<>();
 public TravelMemory(int capacity,int degree){
  if(capacity<2||capacity>8192||degree<1||degree>16)throw new IllegalArgumentException();
  this.capacity=capacity;this.degree=degree;
 }
 private Map<P,Link> touch(P p){
  var m=graph.remove(p);if(m==null)m=new LinkedHashMap<>();
  graph.put(p,m);while(graph.size()>capacity){var iter=graph.keySet().iterator();iter.next();iter.remove();}
  return m;
 }
 private void link(P from,P to,long tick){
  var m=touch(from);m.remove(to);m.put(to,new Link(tick,0));while(m.size()>degree){var it=m.keySet().iterator();it.next();it.remove();}
 }
 public void traveled(P from,P to,long tick){if(from==null||to==null||from.equals(to))return;link(from,to,tick);link(to,from,tick);}
 public void failed(P from,P to,long now){var m=graph.get(from);if(m==null)return;var l=m.get(to);if(l!=null)m.put(to,new Link(l.seen,now+200));}
 public int size(){return graph.size();}
 public List<P> route(P start,Predicate<P> goal,Predicate<P> withinScope,long now,int budget){
  if(budget<1||budget>4096||!withinScope.test(start)||!graph.containsKey(start))return List.of();
  var queue=new ArrayDeque<P>();var prev=new HashMap<P,P>();queue.add(start);prev.put(start,start);
  P finish=null;int expanded=0;
  while(!queue.isEmpty()&&expanded++<budget){
   P at=queue.remove();if(!at.equals(start)&&goal.test(at)){finish=at;break;}
   var edges=graph.get(at);if(edges==null)continue;
   for(var e:edges.entrySet()){
    P next=e.getKey();var l=e.getValue();
    if(now<l.seen||now<l.retry||now-l.seen>24000||prev.containsKey(next)||!graph.containsKey(next)||!withinScope.test(next))continue;
    prev.put(next,at);queue.add(next);
   }
  }
  if(finish==null)return List.of();var result=new ArrayList<P>();
  for(P p=finish;!p.equals(start);p=prev.get(p))result.add(p);Collections.reverse(result);return List.copyOf(result);
 }
}
