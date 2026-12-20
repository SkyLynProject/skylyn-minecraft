package skylyn.minecraft.core;
import java.util.*;

/** Local two-step feeding plan, bound to one live mission. Never creates offspring. */
public record BreedingPlan(UUID mission,UUID first,UUID second,String feed,long expires) {
 public BreedingPlan{
   Objects.requireNonNull(mission);Objects.requireNonNull(first);Objects.requireNonNull(second);Objects.requireNonNull(feed);
   if(first.equals(second)||feed.isBlank()||expires<0)throw new IllegalArgumentException();
 }
 public boolean live(UUID active,long now){return mission.equals(active)&&now>=0&&now<=expires;}
 public boolean matches(UUID active,long now,UUID target,UUID mate,String item){
   return live(active,now)&&second.equals(target)&&first.equals(mate)&&feed.equals(item);
 }
 public static boolean budget(int hunger,int nutrition,int stock,int floor,int perFeedNutrition,int feeds){
   if(feeds<1||feeds>2||perFeedNutrition<0||stock<0||floor<0||nutrition<0)return false;
   return hunger>=16&&stock-(long)feeds>=floor&&nutrition-(long)feeds*perFeedNutrition>=8;
 }
}
