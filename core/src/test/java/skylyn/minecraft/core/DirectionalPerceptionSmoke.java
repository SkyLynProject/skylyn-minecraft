package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.DirectionalPerception.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class DirectionalPerceptionSmoke {
 public static void main(String[] args){
  var forward=direction(0,0);assert Math.abs(forward.z()-1)<1e-9;
  var left=direction(90,0);assert Math.abs(left.x()+1)<1e-9;
  var turn=turn(new Aim(170,0),new Aim(-170,80));
  assert Math.abs(turn.yaw()+170)<1e-9&&turn.pitch()==25;
  var rays=rays(new Aim(0,0),0);
  assert rays.size()==24&&rays.stream().allMatch(r->r.z()>0&&Math.abs(r.x()*r.x()+r.y()*r.y()+r.z()*r.z()-1)<1e-9);
  assert !rays.equals(rays(new Aim(0,0),1));
  var a=new Cell(0,64,0);var b=a.offset(0,1,0);var gap=a.offset(0,3,0);
  var objs=objects(List.of(new Sample(a,Surface.TRUNK),new Sample(b,Surface.TRUNK),new Sample(gap,Surface.TRUNK),new Sample(a.offset(1,0,0),Surface.AIR)));
  assert objs.size()==2&&objs.get(0).visibleCells().size()==2&&objs.get(1).visibleCells().equals(List.of(gap));
  assert canopyAbove(a,List.of(a.offset(2,5,2)));
  assert !canopyAbove(a,List.of(a.offset(3,2,0),a.offset(0,-1,0),a.offset(0,6,0)));
  var sound=hear(SoundKind.HOSTILE,0,0,8,1,false,100).orElseThrow();
  assert sound.sector()==0&&sound.band()==RangeBand.FAR&&sound.fresh(140)&&!sound.fresh(141)&&!sound.fresh(99);
  assert hear(SoundKind.HOSTILE,0,0,8,1,true,100).isEmpty();
  assert hear(SoundKind.WATER,0,0,2,1,true,100).orElseThrow().occluded();
  assert hear(SoundKind.OTHER,0,0,13,1,false,100).isEmpty();
  assert hear(SoundKind.OTHER,0,0,2,0,false,100).isEmpty();
  assert hear(SoundKind.FOOTSTEP,-2,0,0,1,false,100).orElseThrow().sector()==2;
  assert relevant(Surface.TRUNK,"materials")&&!relevant(Surface.ROCK,"materials");
  System.out.println("PASS: view direction, bounded turns, visible patch grouping, canopy association and coarse hearing");
 }
}
