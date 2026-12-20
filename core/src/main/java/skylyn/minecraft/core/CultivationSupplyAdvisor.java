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
 public static int readiness(boolean plotAction,boolean seed,boolean hoe,boolean water){
   if(plotAction)return 3;
   if(seed&&hoe&&water)return 2;
   if(seed||hoe)return 1;
   return 0;
 }
}
