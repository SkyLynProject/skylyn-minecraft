package skylyn.minecraft.core;
import java.util.*;
public final class TravelMemorySmoke {
 public static void main(String[] args){
  var t=new TravelMemory<String>(8,4);
  t.traveled("cave","turn",10);t.traveled("turn","step",11);t.traveled("step","home",12);
  assert t.route("cave","home"::equals,x->true,13,8).equals(List.of("turn","step","home"));
  assert t.route("home","cave"::equals,x->true,13,8).equals(List.of("step","turn","cave"));
  assert t.route("cave","home"::equals,x->!x.equals("turn"),13,8).isEmpty();
  assert t.route("cave","home"::equals,x->true,13,1).isEmpty();
  t.failed("cave","turn",14);assert t.route("cave","home"::equals,x->true,213,8).isEmpty();
  assert !t.route("cave","home"::equals,x->true,214,8).isEmpty();
  assert t.route("cave","home"::equals,x->true,24030,8).isEmpty();
  for(int i=0;i<20;i++)t.traveled("p"+i,"p"+(i+1),25000+i);assert t.size()==8;
  System.out.println("TravelMemorySmoke OK — observed route, tentative reversal, scope, failure expiry and bounds");
 }
}
