package skylyn.minecraft.core;

/** L0 linear swept-AABB estimate, in blocks and ticks. Not a native collision result. */
public final class ProjectileAdvisor {
 private ProjectileAdvisor(){}
 public record Vec(double x,double y,double z){}
 public record Bounds(Vec min,Vec max){}
 public enum Kind { POSSIBLE_CONTACT, NO_LINEAR_CONTACT, UNKNOWN }
 public record Estimate(Kind kind,double entryTick){}
 public static Estimate estimate(Bounds moving,Vec velocity,Bounds target,double horizon,double margin){
  if(!valid(moving)||!valid(target)||!finite(velocity)||!Double.isFinite(horizon)
      ||!Double.isFinite(margin)||horizon<0||margin<0)return new Estimate(Kind.UNKNOWN,Double.NaN);
  double[] lo={moving.min.x,moving.min.y,moving.min.z},hi={moving.max.x,moving.max.y,moving.max.z};
  double[] tl={target.min.x,target.min.y,target.min.z},th={target.max.x,target.max.y,target.max.z};
  double[] v={velocity.x,velocity.y,velocity.z};
  double enter=0,exit=horizon;
  for(int i=0;i<3;i++){
   double lower=tl[i]-margin-hi[i],upper=th[i]+margin-lo[i];
   if(v[i]==0){
    if(lower>0||upper<0)return new Estimate(Kind.NO_LINEAR_CONTACT,Double.NaN);
   }else{
    double a=lower/v[i],b=upper/v[i];
    enter=Math.max(enter,Math.min(a,b));exit=Math.min(exit,Math.max(a,b));
    if(enter>exit)return new Estimate(Kind.NO_LINEAR_CONTACT,Double.NaN);
   }
  }
  return new Estimate(Kind.POSSIBLE_CONTACT,enter);
 }
 private static boolean finite(Vec v){return v!=null&&Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
 private static boolean valid(Bounds b){return b!=null&&finite(b.min)&&finite(b.max)
  &&b.min.x<=b.max.x&&b.min.y<=b.max.y&&b.min.z<=b.max.z;}
}
