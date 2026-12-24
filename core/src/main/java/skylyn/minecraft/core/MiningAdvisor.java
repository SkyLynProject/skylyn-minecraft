package skylyn.minecraft.core;
import java.util.*;
/** L0 estimates for grounded, dry, unenchanted vanilla mining. Not execution authority. */
public final class MiningAdvisor {
 public record Evidence(String block,double hardness,double speed,boolean correctTool,boolean harvestable){
   public Evidence{Objects.requireNonNull(block);if(!Double.isFinite(hardness)||!Double.isFinite(speed)||speed<=0)throw new IllegalArgumentException();}
 }
 public enum Status { SUPPORTED, UNBREAKABLE, NO_HARVEST, OUT_OF_RANGE }
 public record Estimate(Status status,int ticks){}
 /** Breaking solely to create geometry; no loot eligibility or stock credit. */
 public static Estimate emptyHandGeometry(String block,double hardness){
   return estimate(new Evidence(block,hardness,1,false,true));
 }
 public static Estimate estimate(Evidence e){
   if(e.hardness()<0)return new Estimate(Status.UNBREAKABLE,0);
   if(!e.harvestable())return new Estimate(Status.NO_HARVEST,0);
   double ticks=e.hardness()*(e.correctTool()?30:100)/e.speed();
   if(!Double.isFinite(ticks)||ticks>12000)return new Estimate(Status.OUT_OF_RANGE,0);
   return new Estimate(Status.SUPPORTED,Math.max(1,(int)Math.ceil(ticks)));
 }
}
