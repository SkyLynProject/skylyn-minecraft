package skylyn.minecraft.core;
import static skylyn.minecraft.core.ProjectileAdvisor.*;
public class ProjectileSmoke {
 static Bounds box(double x,double y,double z){return new Bounds(new Vec(x,y,z),new Vec(x+1,y+1,z+1));}
 static void check(Kind k,Bounds b,Vec v,double h,double m,double time){
  var e=estimate(b,v,box(0,0,0),h,m);
  if(e.kind()!=k||(k==Kind.POSSIBLE_CONTACT&&Math.abs(e.entryTick()-time)>1e-9))throw new AssertionError(e);
 }
 public static void main(String[] args){
  check(Kind.POSSIBLE_CONTACT,box(-4,0,0),new Vec(1,0,0),5,0,3);
  check(Kind.NO_LINEAR_CONTACT,box(-4,2,0),new Vec(1,0,0),5,0,0);
  check(Kind.NO_LINEAR_CONTACT,box(-4,0,0),new Vec(-1,0,0),5,0,0);
  check(Kind.NO_LINEAR_CONTACT,box(-4,0,0),new Vec(1,0,0),2,0,0);
  check(Kind.POSSIBLE_CONTACT,box(0,0,0),new Vec(0,0,0),5,0,0);
  check(Kind.POSSIBLE_CONTACT,box(-4,1.5,0),new Vec(1,0,0),5,.5,2.5);
  check(Kind.POSSIBLE_CONTACT,box(4,0,0),new Vec(-1,0,0),5,0,3);
  check(Kind.UNKNOWN,box(0,0,0),new Vec(Double.NaN,0,0),5,0,0);
  check(Kind.UNKNOWN,box(0,0,0),new Vec(1,0,0),-1,0,0);
  check(Kind.POSSIBLE_CONTACT,box(-4,-4,0),new Vec(1,1,0),3,0,3);
  System.out.println("ProjectileSmoke OK (10 cases)");
 }
}
