package skylyn.minecraft.core;
import java.util.*;
/** L0 nutrition and cultivation needs, relative to the observed population and risk horizon.
 * Grow-time/harvest variability is not assumed to be a guaranteed periodic income. */
public final class FoodSecurityAdvisor {
 public record Member(int hunger,int heldNutrition,boolean pick,boolean weapon){public Member{if(hunger<0||hunger>20||heldNutrition<0)throw new IllegalArgumentException();}}
 public record Need(int sharedNutrition,int materialUnits,int mineralUnits,int desiredPlots,int personalDeficit){}
 public static Need evaluate(Collection<Member> members,int sharedNutrition,int planted,int horizonTicks,int ticksPerHunger){
  if(sharedNutrition<0||planted<0||horizonTicks<0||ticksPerHunger<=0)throw new IllegalArgumentException();
  int n=members.size(),horizon=(horizonTicks+ticksPerHunger-1)/ticksPerHunger,deficit=0,picks=0,weapons=0;
  for(var m:members){deficit+=Math.max(0,16-m.hunger()+horizon-m.heldNutrition());if(!m.pick())picks++;if(!m.weapon())weapons++;}
  // Shared buffer is an explicit policy horizon; actual nutrition only, not seed/wheat counts.
  int desired=Math.max(0,deficit)+n*horizon;
  // Establish a bounded renewable capacity even if immediate stock is sufficient.
  int plotTarget=Math.min(32,Math.max(n,Math.min(n*2,Math.max(0,desired-sharedNutrition))));
  return new Need(desired,picks+weapons+Math.max(1,n/2),picks+Math.max(1,n/2),plotTarget,deficit);
 }
 /** L1 urgency hint: real unmet member nutrition, not an inventory credit
  * or a mandate to replace a running job. */
 public static int cultivationPriority(int base,int personalDeficit,int members){
   if(personalDeficit<0||members<1)throw new IllegalArgumentException();
   return base+(int)Math.min(24L,2L*personalDeficit/members);
 }
 /** Severe personal hunger with no held food and no recent edible-source notice
  * merits food-focused survey before routine supply scouting. Only advice;
  * existing profile, frontier, mission and native safety gates still apply. */
 public static boolean urgentSurveyFood(int hunger,int groupDeficit,java.util.function.BooleanSupplier recentSource,
                                        java.util.function.IntSupplier heldNutrition){
   return urgentSurveyFood(hunger,groupDeficit,recentSource,heldNutrition,7);
 }
 public static boolean urgentSurveyFood(int hunger,int groupDeficit,java.util.function.BooleanSupplier recentSource,
                                        java.util.function.IntSupplier heldNutrition,int threshold){
   return hunger<=threshold&&groupDeficit>0&&!recentSource.getAsBoolean()&&heldNutrition.getAsInt()==0;
 }
 /** At a safe action boundary, consume available nutrition before gathering more.
  * Threat/retreat remains higher priority; all offers still use normal admission. */
 public static Optional<WorkDirector.Decision> survivalChoice(Collection<WorkDirector.Offer> offers,Set<String> cooling){
   var safety=WorkDirector.choose(offers.stream().filter(o->o.kind()==WorkDirector.Kind.DEFEND||o.kind()==WorkDirector.Kind.EVADE).toList(),cooling);
   if(safety.isPresent())return safety;
   var eating=WorkDirector.choose(offers.stream().filter(o->o.kind()==WorkDirector.Kind.EAT).toList(),cooling);
   return eating.isPresent()?eating:WorkDirector.choose(offers,cooling);
 }
 public record Soil(String id,boolean natural,boolean observedWater,boolean light,boolean clear,boolean protectedLand,boolean traveled,boolean adjacentFacility,int nearbyPlots,double distance){
  public Soil{Objects.requireNonNull(id);if(nearbyPlots<0||distance<0||!Double.isFinite(distance))throw new IllegalArgumentException();}
 }
 public static List<Soil> rank(Collection<Soil> soils){
  return rank(soils,false);
 }
 public static List<Soil> rank(Collection<Soil> soils,boolean dryPilot){
  return soils.stream().filter(x->x.natural()&&(x.observedWater()||dryPilot)&&x.light()&&x.clear()&&!x.protectedLand()&&!x.traveled()&&!x.adjacentFacility())
   .sorted(Comparator.<Soil>comparingInt(x->x.observedWater()?0:1).thenComparingDouble(x->x.distance()-Math.min(4,x.nearbyPlots())*2).thenComparing(Soil::id)).toList();
 }
}
