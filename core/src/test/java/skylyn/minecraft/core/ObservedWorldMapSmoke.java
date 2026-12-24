package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ObservedWorldMapSmoke {
 public static void main(String[] args){
  var map=new ObservedWorldMap(64);var a=UUID.randomUUID();var b=UUID.randomUUID();
  var p=new Cell(0,64,0);var q=p.offset(5,0,0);
  assert map.fact(p).isEmpty()&&map.size()==0;
  assert map.observe(p,"minecraft:stone",a,10);
  assert !map.observe(p,"minecraft:air",b,9);
  assert map.fact(p).orElseThrow().block().equals("minecraft:stone");
  assert !map.observe(p,"minecraft:air",b,11);
  assert map.fact(p).orElseThrow().observer().equals(b);
  assert map.frontiers(p,11,8).isEmpty();
  map.stand(q,11,true);assert map.frontiers(p,11,8).get(0).cell().equals(q);
  assert map.frontiers(p,11,8,c->false).isEmpty();
  map.surveyed(q,12);assert map.frontiers(p,13,8).isEmpty();
  assert !map.retry(q.offset(1,0,0),13);
  assert map.retry(q,612);
  map.stand(q,612,false);assert map.frontiers(p,612,8).isEmpty();
  for(int i=0;i<100;i++)map.observe(p.offset(i,0,0),"air",a,700+i);
  assert map.size()==64&&map.fact(p).isEmpty();
  var frontierMap=new ObservedWorldMap(64);
  frontierMap.stand(p.offset(4,0,0),10,true);frontierMap.stand(p.offset(5,0,0),10,true);frontierMap.stand(p.offset(0,0,7),10,true);
  var diverse=frontierMap.frontiers(p,11,2);
  assert diverse.size()==2&&diverse.stream().anyMatch(f->f.cell().z()==7);
  var recent=new LinkedHashMap<Cell,Long>();
  var third=p.offset(9,0,0);
  assert ObservedWorldMap.rememberRecent(recent,p,10L,2,Long::longValue);
  assert ObservedWorldMap.rememberRecent(recent,q,11L,2,Long::longValue);
  assert ObservedWorldMap.rememberRecent(recent,third,12L,2,Long::longValue);
  assert !recent.containsKey(p)&&recent.containsKey(third)&&recent.size()==2;
  assert !ObservedWorldMap.rememberRecent(recent,third,9L,2,Long::longValue)&&recent.get(third)==12L;
  var filtered=frontierMap.frontiers(p,11,1,c->true,c->c.z()==7);
  assert filtered.size()==1&&filtered.get(0).cell().z()==7;
  System.out.println("PASS: explicit facts, stale observation rejection, mapped frontier, sector cooldown and capacity");
 }
}
