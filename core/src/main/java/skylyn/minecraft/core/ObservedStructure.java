package skylyn.minecraft.core;
import java.util.*;
/** Detached finite observation graph. Missing cells remain unknown, never air. */
public final class ObservedStructure {
 public record Pos(int x,int y,int z){}
 public record Cell(Pos pos,Set<String> properties){
  public Cell {Objects.requireNonNull(pos);properties=Set.copyOf(properties);}
 }
 private final Map<Pos,Cell> cells;
 public ObservedStructure(Collection<Cell> observations){
  var map=new HashMap<Pos,Cell>();
  for(var c:observations)if(map.putIfAbsent(c.pos(),c)!=null)throw new IllegalArgumentException("duplicate cell");
  cells=Map.copyOf(map);
 }
 public Optional<Cell> at(Pos p){return Optional.ofNullable(cells.get(p));}
 private static List<Pos> neighbors(Pos p){
  var result=new ArrayList<Pos>();
  for(int[] d:new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}){
   long x=(long)p.x()+d[0],y=(long)p.y()+d[1],z=(long)p.z()+d[2];
   if(x>=Integer.MIN_VALUE&&x<=Integer.MAX_VALUE&&y>=Integer.MIN_VALUE&&y<=Integer.MAX_VALUE&&z>=Integer.MIN_VALUE&&z<=Integer.MAX_VALUE)result.add(new Pos((int)x,(int)y,(int)z));
  }
  return result;
 }
 public record Component(Set<Pos> observed,boolean unknownBoundary,boolean truncated){
  public Component {observed=Set.copyOf(observed);}
 }
 public Component connected(Pos start,String property,int budget){
  if(budget<1)throw new IllegalArgumentException("budget");
  var seen=new HashSet<Pos>();var queue=new ArrayDeque<Pos>();boolean unknown=false,truncated=false;
  var first=cells.get(start);
  if(first==null)return new Component(seen,true,false);
  if(!first.properties().contains(property))return new Component(seen,false,false);
  seen.add(start);queue.add(start);
  while(!queue.isEmpty()){
   for(var n:neighbors(queue.remove())){
    var cell=cells.get(n);
    if(cell==null){unknown=true;continue;}
    if(!cell.properties().contains(property)||seen.contains(n))continue;
    if(seen.size()==budget){truncated=true;continue;}
    seen.add(n);queue.add(n);
   }
  }
  return new Component(seen,unknown,truncated);
 }
}
