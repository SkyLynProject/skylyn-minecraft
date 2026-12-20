package skylyn.minecraft.core;
import java.util.*;
/** L0 observed local animal opportunities; neither ownership nor population census. */
public final class HusbandryAdvisor {
 private HusbandryAdvisor(){}
 public record Animal(UUID id,String species,boolean ready,boolean inLove,double x,double y,double z){
  public Animal{Objects.requireNonNull(id);Objects.requireNonNull(species);
   if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException();}
 }
 public record Pair(UUID target,UUID mate,boolean completing){}
 public static List<Pair> pairs(List<Animal> observed){
  if(observed.size()>32)throw new IllegalArgumentException();
  var counts=new HashMap<String,Integer>();for(var a:observed)counts.merge(a.species(),1,Integer::sum);
  var out=new ArrayList<Pair>();
  for(var a:observed){
   if(!a.ready()||a.inLove()||counts.get(a.species())>=8)continue;
   for(var b:observed){
    if(a.id().equals(b.id())||!a.species().equals(b.species())||!b.ready()&&!b.inLove())continue;
    double dx=a.x()-b.x(),dy=a.y()-b.y(),dz=a.z()-b.z();
    if(dx*dx+dy*dy+dz*dz<=16)out.add(new Pair(a.id(),b.id(),b.inLove()));
   }
  }
  return out.stream().sorted(Comparator.comparing(Pair::completing).reversed().thenComparing(Pair::target).thenComparing(Pair::mate)).toList();
 }
 /** Retain current crop seed demand and a minimum food reserve before animal feed.
  * Completion of a previously started pair does not waive these floors. */
 public static boolean feedAllowed(int hunger,int nutrition,int stock,int protectedUnits){
   return hunger>=16&&nutrition>=8&&stock>Math.max(0,protectedUnits);
 }
}
