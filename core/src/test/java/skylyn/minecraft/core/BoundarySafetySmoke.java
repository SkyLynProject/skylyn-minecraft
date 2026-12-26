package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class BoundarySafetySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  Predicate<Cell> inside=c->Math.abs(c.x())<=24&&Math.abs(c.z())<=24;
  Cell home=new Cell(0,0,0);
  check(inside.test(new Cell(24,0,0))&&inside.test(new Cell(24,0,24)));
  check(!inside.test(new Cell(25,0,0)));
  check(BoundarySafety.safe(inside,new Cell(0,0,0)));
  check(BoundarySafety.safe(inside,new Cell(23,0,0)));
  check(BoundarySafety.safe(inside,new Cell(23,0,23)));
  check(!BoundarySafety.safe(inside,new Cell(24,0,0)));
  check(!BoundarySafety.safe(inside,new Cell(24,0,24)));
  check(!BoundarySafety.safe(inside,new Cell(25,0,0)));
  Predicate<Cell> hole=c->inside.test(c)&&!c.equals(new Cell(10,0,0));
  check(!BoundarySafety.safe(hole,new Cell(9,0,0)));
  check(!BoundarySafety.safe(hole,new Cell(9,0,1)));
  check(BoundarySafety.safe(hole,new Cell(8,0,2)));
  check(BoundarySafety.inward(new Cell(24,0,0),new Cell(23,0,0),home));
  check(BoundarySafety.inward(new Cell(24,0,24),new Cell(23,0,23),home));
  check(BoundarySafety.inward(new Cell(24,0,24),new Cell(23,0,24),home));
  check(BoundarySafety.inward(new Cell(24,0,24),new Cell(24,0,23),home));
  check(!BoundarySafety.inward(new Cell(24,0,0),new Cell(24,0,1),home));
  check(!BoundarySafety.inward(new Cell(24,0,0),new Cell(0,0,24),home));
  check(!BoundarySafety.inward(home,new Cell(1,0,0),home));
  Predicate<Cell> inside4=c->Math.abs(c.x())<=4&&Math.abs(c.z())<=4;
  Set<Cell> air=new HashSet<>(),stand=new HashSet<>();
  for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){stand.add(new Cell(x,0,z));air.add(new Cell(x,0,z));air.add(new Cell(x,1,z));}
  var terrain=new VoxelTerrain(air,stand);
  var answer=VoxelSearch.find(terrain,new Cell(0,0,0),new Cell(3,0,0),1000);
  check(answer.status()==RouteSearch.Status.FOUND);
  for(var p:answer.path())check(BoundarySafety.safe(inside4,p));
  check(!BoundarySafety.safe(inside4,new Cell(4,0,0)));
  System.out.println("PASS: boundary remains inclusive; safe ring excludes boundary and adjacency; inward only");
 }
}
