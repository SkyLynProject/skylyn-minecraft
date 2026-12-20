package skylyn.minecraft.core;
import java.util.*;
/** L0 bounded seed budget and readiness advice. No permanent farmer identity or task assignment. */
public final class CultivationSupplyAdvisor {
 private CultivationSupplyAdvisor(){}
 public static int target(int desired,int planted){
   return Math.max(0,desired-planted)+Math.min(4,Math.max(0,planted));
 }
 public static int retention(int desired,int planted,boolean cultivating,boolean hoe,boolean sharedStore){
   int need=target(desired,planted);if(need==0)return 0;
   if(cultivating)return Math.min(4,need);
   return sharedStore?(hoe?1:0):1;
 }
 public static boolean gather(int held,int groupHeld,int shared,int desired,int planted,boolean cultivating,boolean hoe){
   if(target(desired,planted)==0||held>0)return false;
   if(shared>0)return false;
   return groupHeld<target(desired,planted)||cultivating;
 }
 public static boolean gatherLocal(int held,int groupHeld,int shared,int desired,int planted,boolean cultivating,boolean localWithdrawal){
   if(target(desired,planted)==0||held>0||localWithdrawal)return false;
   return cultivating||shared==0&&groupHeld<target(desired,planted);
 }
 /** A hoe is an enabling dependency only when a real seed is held for planting.
  * Do not manufacture hoes for every member merely because a group has a plot deficit. */
 public static boolean hoeNeeded(int heldSeeds,boolean hasHoe){return heldSeeds>0&&!hasHoe;}
 /** Hydration geometry only. The host must verify land, actual water, sight and access. */
 public static List<VoxelTerrain.Cell> shorelineOffsets(){
   var cells=new ArrayList<VoxelTerrain.Cell>();
   for(int dy=0;dy<=1;dy++)for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
     if(dx==0&&dz==0)continue;
     cells.add(new VoxelTerrain.Cell(dx,dy,dz));
   }
   cells.sort(Comparator.comparingInt((VoxelTerrain.Cell c)->Math.abs(c.x())+Math.abs(c.z())).thenComparingInt(VoxelTerrain.Cell::y).thenComparingInt(VoxelTerrain.Cell::x).thenComparingInt(VoxelTerrain.Cell::z));
   return List.copyOf(cells);
 }
 public static int readiness(boolean plotAction,boolean seed,boolean hoe,boolean water){
   if(plotAction)return 3;
   if(seed&&hoe&&water)return 2;
   if(seed||hoe)return 1;
   return 0;
 }
}
