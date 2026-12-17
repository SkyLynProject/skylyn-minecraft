package skylyn.minecraft.core;
import java.util.*;
public class InventoryTransitionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(InventoryTransition.matches(Map.of("a",2),Map.of("a",1,"b",4),Map.of("a",1),Map.of("b",4)));
  check(!InventoryTransition.matches(Map.of("a",2),Map.of("a",2,"b",4),Map.of("a",1),Map.of("b",4)));
  check(!InventoryTransition.matches(Map.of("a",2),Map.of("a",1,"b",4,"extra",1),Map.of("a",1),Map.of("b",4)));
  var t=new ProductionTask("b",4);var id=t.id();
  var answer=new ProductionAdvisor.Answer(ProductionAdvisor.Status.FOUND,List.of(new ProductionAdvisor.Step("r",List.of("a"),"b",2)),1,"test");
  check(t.accept(0,answer));t.replanAfterObservedStep(0,true,2);
  check(t.state()==ProductionTask.State.PLANNING&&t.id().equals(id)&&t.revision()==1);
  check(!t.accept(0,answer)&&t.accept(1,answer));t.replanAfterObservedStep(1,true,4);
  check(t.state()==ProductionTask.State.COMPLETED);
 }
}
