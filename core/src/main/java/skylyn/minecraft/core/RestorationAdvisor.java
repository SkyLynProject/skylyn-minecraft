package skylyn.minecraft.core;
import java.util.*;
/** L0 comparison of observed restorative mechanisms. No item identities or authority. */
public final class RestorationAdvisor {
 public record Option(String id,int amount,int duration,boolean effectsUnderstood){
  public Option{Objects.requireNonNull(id);if(amount<=0||duration<=0)throw new IllegalArgumentException();}
 }
 public static Optional<Option> choose(int current,int target,int maximum,Collection<Option> options){
  if(current<0||target<0||maximum<target||current>maximum)throw new IllegalArgumentException();
  if(current>=target)return Optional.empty();
  return options.stream().filter(Option::effectsUnderstood)
   .min(Comparator.<Option>comparingLong(o->Math.max(0L,(long)target-current-o.amount()))
    .thenComparingLong(o->Math.max(0L,(long)current+o.amount()-maximum))
    .thenComparingInt(Option::duration).thenComparing(Option::id));
 }
}
