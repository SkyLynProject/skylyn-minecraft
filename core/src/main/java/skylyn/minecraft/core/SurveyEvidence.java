package skylyn.minecraft.core;
import java.util.*;
/** L0 information gain counter; movement and information gain are separate facts. */
public final class SurveyEvidence {
 public enum Topic { WATER, SEED, MATERIAL, MINERAL, FOOD }
 private final Set<String> seen=new HashSet<>();
 private final EnumMap<Topic,Integer> counts=new EnumMap<>(Topic.class);
 private final String focus;private int samples;private final Set<Integer> arrivalHeadings=new HashSet<>();
 public SurveyEvidence(String focus){this.focus=Objects.requireNonNull(focus);}
 public void sample(){samples++;}
 public int samples(){return samples;}
 /** Only actual sampled head orientations at the arrived observation pose.
  * No planned turn or elapsed time is counted as observation coverage. */
 public void arrivalHeading(double yaw){
   if(Double.isFinite(yaw))arrivalHeadings.add(Math.floorMod((int)Math.floor((DirectionalPerception.wrap(yaw)+22.5)/45),8));
 }
 public int arrivalHeadings(){return arrivalHeadings.size();}
 public void beginArrival(){arrivalHeadings.clear();}
 public boolean useful(boolean independent,int newSectors){
   return relevant()>0||independent&&total()>0||(independent||focus.equals("frontier"))&&newSectors>0;
 }
 /** Positive information can end sampling early; otherwise try multiple
  * actual views within the existing bounded observation window. */
 public boolean samplingComplete(int sinceArrival,long elapsed,boolean independent,int newSectors){
   return elapsed>=60||sinceArrival>=2&&(useful(independent,newSectors)||arrivalHeadings.size()>=3);
 }

 public void observe(Topic topic,String cell,boolean novel){
   if(!novel||seen.size()>=128||!seen.add(topic+":"+cell))return;
   counts.merge(topic,1,Integer::sum);
 }
 public int relevant(){
   return switch(focus){
     case "cultivate" -> counts.getOrDefault(Topic.WATER,0)+counts.getOrDefault(Topic.SEED,0);
     case "materials" -> counts.getOrDefault(Topic.MATERIAL,0);
     case "minerals" -> counts.getOrDefault(Topic.MINERAL,0);
     case "food" -> counts.getOrDefault(Topic.FOOD,0);
     default -> seen.size();
   };
 }
 public String focus(){return focus;}
 public int total(){return seen.size();}
}
