package skylyn.minecraft.core;
import java.util.*;
/** Detached observations from one observer and one capture. No implicit visibility. */
public record ObservationFrame(Knowledge.Scope scope,long tick,List<ObservedStructure.Cell> cells,boolean truncated){
 public ObservationFrame {Objects.requireNonNull(scope);cells=List.copyOf(cells);new ObservedStructure(cells);}
 public boolean applicable(Knowledge.Scope current,long now,long maxAge){
  return maxAge>=0&&scope.equals(current)&&now>=tick&&tick>=0&&now-tick<=maxAge;
 }
 public ObservedStructure structure(){return new ObservedStructure(cells);}
}
