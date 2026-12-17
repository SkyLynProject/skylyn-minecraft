package skylyn.minecraft.core;
import java.util.*;
public class ReplanSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var a=new ResourcePlanner.Answer("FOUND",List.of(new ResourcePlanner.Action("ACQUIRE","tree","log",1)),Map.of("log",1));
   var c=new ReplanController("log",2,2);
   check(c.accept(0,a));check(c.submitted(0));check(c.state()==ReplanController.State.WAIT_EFFECT);
   c.effect(1,Map.of("log",2));check(c.state()==ReplanController.State.WAIT_EFFECT);
   c.effect(0,Map.of("log",1));check(c.state()==ReplanController.State.NEED_PLAN);
   check(!c.accept(0,a));check(c.accept(1,a));check(c.submitted(1));c.effect(1,Map.of("log",2));check(c.state()==ReplanController.State.COMPLETE);
   var d=new ReplanController("log",2,1);d.accept(0,a);d.submitted(0);d.effect(0,Map.of());check(d.state()==ReplanController.State.BLOCKED);
   System.out.println("PASS: observed effect, stale feedback, bounded replanning, goal acceptance");
 }
}
