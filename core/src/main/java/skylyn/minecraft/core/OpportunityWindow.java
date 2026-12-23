package skylyn.minecraft.core;
import java.util.*;
/** Prospective information only; no ownership, reservation or native authority.
 * Repeated observation does not extend the hard deadline. */
public record OpportunityWindow<T>(UUID id,T target,long opened,long expires){
 public OpportunityWindow{Objects.requireNonNull(id);Objects.requireNonNull(target);if(opened<0||expires<=opened)throw new IllegalArgumentException();}
 public static <T> OpportunityWindow<T> open(T target,long now,long duration){
   return new OpportunityWindow<>(UUID.randomUUID(),target,now,Math.addExact(now,duration));
 }
 public boolean live(long now){return now>=opened&&now<expires;}
}
