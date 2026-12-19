package skylyn.minecraft.core;
import java.util.*;
/** Bounded deterministic candidate grid; native host separately checks chunks, terrain and collisions. */
public final class SpawnBatchPlanner {
 public static final int MAX=16;
 public record Offset(int x,int z){}
 private SpawnBatchPlanner(){}
 public static List<Offset> offsets(int count){
  if(count<1||count>MAX)throw new IllegalArgumentException();
  var result=new ArrayList<Offset>();result.add(new Offset(0,0));
  for(int r=1;r<=4;r++)for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++)
    if(Math.max(Math.abs(x),Math.abs(z))==r)result.add(new Offset(x*2,z*2));
  return List.copyOf(result);
 }
}
