package skylyn.minecraft.core;
import java.util.List;
import static skylyn.minecraft.core.ProjectileAdvisor.*;
import static skylyn.minecraft.core.EvasionAdvisor.*;
public class EvasionSmoke {
 static Bounds box(double x,double z){return new Bounds(new Vec(x,0,z),new Vec(x+0.5,1,z+0.5));}
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  var actor=box(0,0);var flight=new Flight(box(-3,0),new Vec(1,0,0));
  var before=exposure(actor,List.of(flight),5,.1);
  var side=exposure(translate(actor,new Vec(0,0,1)),List.of(flight),5,.1);
  check(before.possible()==1);check(side.possible()==0);check(improves(before,side));
  check(!improves(before,before));
  check(!improves(new Exposure(1,1),side));
  check(!improves(before,new Exposure(0,1)));
  check(exposure(actor,List.of(),5,.1).possible()==0);
  check(exposure(actor,List.of(flight,flight),5,.1).possible()==2);
  check(exposure(actor,List.of(new Flight(box(-3,0),new Vec(Double.NaN,0,0))),5,.1).unknown()==1);
  System.out.println("EvasionSmoke OK (9 checks)");
 }
}
