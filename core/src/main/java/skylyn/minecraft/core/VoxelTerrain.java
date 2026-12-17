package skylyn.minecraft.core;
import java.util.*;
/** Observed voxel evidence. Unknown is not air; observed records visible solid cells too. */
public record VoxelTerrain(Set<Cell> air,Set<Cell> standing,Set<Cell> observed,Set<Cell> hazardous,List<ThreatSource> threatSources) {
 public record Cell(int x,int y,int z) {
   public Cell offset(int dx,int dy,int dz){return new Cell(x+dx,y+dy,z+dz);}
 }
 public record ThreatSource(Cell position,int radius){public ThreatSource{Objects.requireNonNull(position);if(radius<0)throw new IllegalArgumentException();}}
 public VoxelTerrain(Set<Cell> air,Set<Cell> standing){this(air,standing,air,Set.of(),List.of());}
 public VoxelTerrain(Set<Cell> air,Set<Cell> standing,Set<Cell> observed){this(air,standing,observed,Set.of(),List.of());}
 public VoxelTerrain(Set<Cell> air,Set<Cell> standing,Set<Cell> observed,Set<Cell> hazardous){this(air,standing,observed,hazardous,List.of());}
 public VoxelTerrain {
   air=Set.copyOf(air);standing=Set.copyOf(standing);hazardous=Set.copyOf(hazardous);threatSources=List.copyOf(threatSources);
   var all=new HashSet<>(observed);all.addAll(air);all.addAll(standing);all.addAll(hazardous);observed=Set.copyOf(all);
 }
 public boolean observed(Cell c){return observed.contains(c);}
 public boolean occupiable(Cell c){return standing.contains(c)&&air.contains(c)&&air.contains(c.offset(0,1,0));}
 public boolean threatened(Cell c){
   for(var threat:threatSources){var source=threat.position();int dx=c.x()-source.x(),dy=c.y()-source.y(),dz=c.z()-source.z();if(Math.abs(dy)<=1&&dx*dx+dz*dz<=threat.radius()*threat.radius())return true;}
   return false;
 }
 private boolean safeGeometry(Cell c){return occupiable(c)&&!hazardous.contains(c)&&!hazardous.contains(c.offset(0,1,0))&&!hazardous.contains(c.offset(0,-1,0));}
 public boolean stand(Cell c){return safeGeometry(c)&&!threatened(c);}
 private boolean movingAway(Cell a,Cell b){
   boolean farther=false;
   for(var threat:threatSources){var source=threat.position();long ax=a.x()-source.x(),ay=a.y()-source.y(),az=a.z()-source.z();long bx=b.x()-source.x(),by=b.y()-source.y(),bz=b.z()-source.z();
     long from=ax*ax+az*az+4L*ay*ay,to=bx*bx+bz*bz+4L*by*by;if(to<from)return false;if(to>from)farther=true;
   }
   return farther;
 }
 public boolean edge(Cell a,Cell b){
   int dy=b.y-a.y;
   if(Math.abs(b.x-a.x)+Math.abs(b.z-a.z)!=1||Math.abs(dy)>1||!occupiable(a)||!safeGeometry(b))return false;
   if(threatened(b)&&(!threatened(a)||!movingAway(a,b)))return false;
   if(dy==1)return air.contains(a.offset(0,2,0));
   if(dy==-1)return air.contains(b.offset(0,2,0));
   return true;
 }
}
