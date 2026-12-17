package skylyn.minecraft.core;
import java.util.*;
/** Single-unit transfer advice. Local reserves are not warehouse stock. */
public final class StorageAdvisor {
 public enum Direction { WITHDRAW, DEPOSIT }
 public record Option(String item,int nutrition,int local,int stored,boolean capacity){}
 public record Choice(String item,Direction direction){}
 public static Optional<Choice> choose(Collection<Option> options,long localNutrition,long target,boolean withdraw,boolean deposit){
  if(localNutrition<0||target<0)throw new IllegalArgumentException();
  return options.stream().filter(o->o.nutrition()>0&&o.local()>=0&&o.stored()>=0&&o.capacity())
   .filter(o->localNutrition<target?withdraw&&o.stored()>0:deposit&&o.local()>0&&localNutrition-o.nutrition()>=target)
   .sorted(Comparator.<Option>comparingLong(o->localNutrition<target?Math.abs(target-localNutrition-o.nutrition()):o.nutrition()).thenComparing(Option::item))
   .findFirst().map(o->new Choice(o.item(),localNutrition<target?Direction.WITHDRAW:Direction.DEPOSIT));
 }
}
