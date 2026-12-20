package skylyn.minecraft.core;
import java.util.*;
/** L0 information gain counter; movement and information gain are separate facts. */
public final class SurveyEvidence {
 public enum Topic { WATER, SEED, MATERIAL, MINERAL, FOOD }
 private final Set<String> seen=new HashSet<>();
 private final EnumMap<Topic,Integer> counts=new EnumMap<>(Topic.class);
 private final String focus;private int samples;
 public SurveyEvidence(String focus){this.focus=Objects.requireNonNull(focus);}
 public void sample(){samples++;}
 public int samples(){return samples;}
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
