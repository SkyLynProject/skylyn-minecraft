package skylyn.minecraft.core;

import java.util.*;

/** L0 geometry and bounded semantic evidence. No world reads, ownership or
 * path/interaction authority. Direction convention matches Minecraft yaw. */
public final class DirectionalPerception {
 private DirectionalPerception(){}
 public static final int RAYS=24;
 public static final double RANGE=9.0;
 public record Ray(double x,double y,double z){}
 public record Aim(double yaw,double pitch){}
 public enum Surface {TRUNK,CANOPY,ROCK,ORE,WATER,FOOD,SEED,STRUCTURE,SOIL,AIR,OTHER}
 public record Sample(VoxelTerrain.Cell cell,Surface surface){}
 public record ObjectHint(Surface surface,List<VoxelTerrain.Cell> visibleCells){
   public ObjectHint{visibleCells=List.copyOf(visibleCells);}
 }
 public enum SoundKind {HOSTILE,NEUTRAL,FOOTSTEP,WATER,COMBAT,BLOCK,OTHER}
 public enum RangeBand {NEAR,MIDDLE,FAR}
 public record Hearing(SoundKind kind,int sector,RangeBand band,boolean occluded,long tick){
   public Hearing{
     Objects.requireNonNull(kind);Objects.requireNonNull(band);
     if(sector<0||sector>=8||tick<0)throw new IllegalArgumentException();
   }
   public boolean fresh(long now){return now>=tick&&now-tick<=40;}
   public double yaw(){return sector*45.0;}
 }
 public static double wrap(double a){return ((a+180)%360+360)%360-180;}
 public static Aim turn(Aim from,Aim desired){
   return new Aim(wrap(from.yaw()+Math.max(-45,Math.min(45,wrap(desired.yaw()-from.yaw())))),
       Math.max(-75,Math.min(75,from.pitch()+Math.max(-25,Math.min(25,desired.pitch()-from.pitch())))));
 }
 public static Aim toward(double dx,double dy,double dz){
   return new Aim(Math.toDegrees(Math.atan2(-dx,dz)),-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
 }
 public static Ray direction(double yaw,double pitch){
   double y=Math.toRadians(yaw),p=Math.toRadians(pitch),c=Math.cos(p);
   return new Ray(-Math.sin(y)*c,-Math.sin(p),Math.cos(y)*c);
 }
 /** Six azimuths and four elevation bands, with alternating offsets. This
  * is a sparse first-surface view, not a complete camera image. */
 public static List<Ray> rays(Aim aim,int frame){
   var result=new ArrayList<Ray>(RAYS);
   double jitter=Math.floorMod(frame,2)==0?-3:3;
   for(double pitch:new double[]{-36,-12,12,38})
     for(double yaw:new double[]{-48,-29,-10,10,29,48})
       result.add(direction(aim.yaw()+yaw+jitter,Math.max(-80,Math.min(80,aim.pitch()+pitch))));
   return List.copyOf(result);
 }
 /** Only connect observed, adjacent same-type surface cells. No hidden
  * canopy/volume is filled in. Nearby visible patches may be separate. */
 public static List<ObjectHint> objects(Collection<Sample> samples){
   var left=new LinkedHashMap<VoxelTerrain.Cell,Surface>();
   for(var sample:samples){if(left.size()>=48)break;left.putIfAbsent(sample.cell(),sample.surface());}
   var out=new ArrayList<ObjectHint>();
   while(!left.isEmpty()){
     var first=left.entrySet().iterator().next();
     var kind=first.getValue();var cells=new ArrayList<VoxelTerrain.Cell>();
     var q=new ArrayDeque<VoxelTerrain.Cell>();q.add(first.getKey());left.remove(first.getKey());
     while(!q.isEmpty()){
       var cell=q.remove();cells.add(cell);
       for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
         if(Math.abs(dx)+Math.abs(dy)+Math.abs(dz)!=1)continue;
         var next=cell.offset(dx,dy,dz);if(left.get(next)==kind){left.remove(next);q.add(next);}
       }
     }
     if(kind!=Surface.AIR&&kind!=Surface.OTHER)out.add(new ObjectHint(kind,cells));
   }
   return List.copyOf(out);
 }
 /** Approximate hearing: coarse direction and distance only, no emitter
  * identity, exact coordinate or claim of visual contact. */
 public static Optional<Hearing> hear(SoundKind kind,double dx,double dy,double dz,double volume,boolean occluded,long tick){
   double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
   if(!Double.isFinite(distance)||!Double.isFinite(volume)||volume<=0||distance<0.25||tick<0)return Optional.empty();
   double range=Math.min(12,16*volume)*(occluded?0.4:1);
   if(distance>range)return Optional.empty();
   int sector=Math.floorMod((int)Math.round(toward(dx,dy,dz).yaw()/45),8);
   return Optional.of(new Hearing(kind,sector,distance<=3?RangeBand.NEAR:distance<=7?RangeBand.MIDDLE:RangeBand.FAR,occluded,tick));
 }
 /** Existing natural-canopy neighborhood relation, applied only to actual
  * visible nonpersistent leaf samples selected by the host. */
 public static boolean canopyAbove(VoxelTerrain.Cell trunk,Collection<VoxelTerrain.Cell> leaves){
   for(var leaf:leaves){
     int dy=leaf.y()-trunk.y();
     if(dy>=1&&dy<=5&&Math.abs(leaf.x()-trunk.x())<=2&&Math.abs(leaf.z()-trunk.z())<=2)return true;
   }
   return false;
 }
 public static boolean relevant(Surface kind,String focus){
   return switch(focus){
     case "materials" -> kind==Surface.TRUNK||kind==Surface.CANOPY;
     case "minerals","iron" -> kind==Surface.ROCK||kind==Surface.ORE;
     case "cultivate" -> kind==Surface.WATER||kind==Surface.SEED;
     case "food" -> kind==Surface.FOOD;
     default -> kind!=Surface.AIR&&kind!=Surface.OTHER;
   };
 }
}
