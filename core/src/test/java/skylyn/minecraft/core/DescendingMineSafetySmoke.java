package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class DescendingMineSafetySmoke{
 public static void main(String[] args){
  var entrance=new Cell(10,64,10);
  var p=new MineSitePlan(entrance,0,-1,true);
  // First descending section: headroom (+1), body (entrance level), destination (-1).
  assert p.service().equals(entrance);
  assert p.sectionStand().equals(new Cell(10,63,9));
  assert p.next().orElseThrow().equals(new Cell(10,65,9));
  assert p.observedAir(p.id(),p.next().orElseThrow(),true);
  assert p.service().equals(entrance);
  assert p.next().orElseThrow().equals(new Cell(10,64,9));
  assert p.sectionStand().equals(new Cell(10,63,9));
  assert p.observedAir(p.id(),p.next().orElseThrow(),true);
  // At progress=2 the next cell is the final (destination) cell of the section.
  assert p.service().equals(entrance);
  assert p.next().orElseThrow().equals(new Cell(10,63,9));
  assert p.next().orElseThrow().equals(p.sectionStand());
  assert p.observed(p.id(),p.next().orElseThrow(),true);
  // After the final cell the new service stand is exactly that destination stand.
  assert p.service().equals(new Cell(10,63,9));
  assert p.completedStands().equals(List.of(entrance,new Cell(10,63,9)));
  // Section 2: next is an intermediate cell, sectionStand is its future destination.
  assert p.next().orElseThrow().equals(new Cell(10,64,8));
  assert p.sectionStand().equals(new Cell(10,62,8));
  assert !p.next().orElseThrow().equals(p.sectionStand());
  p.block();
  assert p.terminal()&&!p.observedAir(p.id(),new Cell(10,64,8),true);
  System.out.println("PASS: descending section service/destination stand identity, intermediate/final distinction and transition");
 }
}
