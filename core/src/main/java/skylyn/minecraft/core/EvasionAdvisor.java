package skylyn.minecraft.core;
import java.util.List;
import static skylyn.minecraft.core.ProjectileAdvisor.*;

/** L0 endpoint exposure estimate; neither a route nor a dodge execution guarantee. */
public final class EvasionAdvisor {
 private EvasionAdvisor(){}
 public record Flight(Bounds bounds,Vec velocity){}
 public record Exposure(int possible,int unknown){}
 public static Exposure exposure(Bounds actor,List<Flight> flights,double horizon,double margin){
  int possible=0,unknown=0;
  for(var flight:flights){
   var e=estimate(flight.bounds(),flight.velocity(),actor,horizon,margin);
   if(e.kind()==Kind.POSSIBLE_CONTACT)possible++;
   if(e.kind()==Kind.UNKNOWN)unknown++;
  }
  return new Exposure(possible,unknown);
 }
 public static Bounds translate(Bounds b,Vec d){
  return new Bounds(new Vec(b.min().x()+d.x(),b.min().y()+d.y(),b.min().z()+d.z()),
   new Vec(b.max().x()+d.x(),b.max().y()+d.y(),b.max().z()+d.z()));
 }
 public static boolean improves(Exposure before,Exposure after){
  return before.unknown()==0&&after.unknown()==0&&after.possible()<before.possible();
 }
}
