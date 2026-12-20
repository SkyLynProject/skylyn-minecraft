package skylyn.minecraft.core;
import java.util.*;
public final class CapabilitySequenceSmoke {
 public static void main(String[] args){
  var unlock=new CapabilitySequence.Action("prepare",Map.of("wood",2),Map.of(),Set.of("allowed"),Set.of("station"),Set.of());
  var use=new CapabilitySequence.Action("produce",Map.of("wood",1),Map.of("tool",1),Set.of("station"),Set.of(),Set.of("station"));
  var trace=CapabilitySequence.verify(List.of(unlock,use),Map.of("wood",3),Set.of("allowed"));
  assert trace.feasible()&&trace.stock().get("tool")==1&&trace.heldRequired().get("wood")==3;
  assert !trace.facts().contains("station");
  assert !CapabilitySequence.verify(List.of(unlock,use),Map.of("wood",2),Set.of("allowed")).feasible();
  assert !CapabilitySequence.verify(List.of(use),Map.of("wood",3),Set.of()).feasible();
  assert !CapabilitySequence.observed(use,Map.of("wood",3),Map.of("wood",3,"tool",1));
  assert CapabilitySequence.observed(use,Map.of("wood",3),Map.of("wood",2,"tool",1));
  System.out.println("PASS: capability condition transitions, input conservation, observed stock effects");
 }
}
