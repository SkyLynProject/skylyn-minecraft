package skylyn.minecraft.core;
import java.util.*;
public final class BreedingPlanSmoke {
 public static void main(String[] args){
   var mission=UUID.randomUUID();var first=UUID.randomUUID();var second=UUID.randomUUID();
   var p=new BreedingPlan(mission,first,second,"minecraft:wheat",200);
   assert p.live(mission,200)&&!p.live(mission,201)&&!p.live(UUID.randomUUID(),10);
   assert p.matches(mission,100,second,first,"minecraft:wheat");
   assert !p.matches(mission,100,first,second,"minecraft:wheat");
   assert !p.matches(mission,100,second,first,"minecraft:wheat_seeds");
   assert !p.matches(mission,201,second,first,"minecraft:wheat");
   assert BreedingPlan.budget(16,8,5,3,0,2);
   assert !BreedingPlan.budget(16,8,4,3,0,2);
   assert BreedingPlan.budget(16,8,4,3,0,1);
   assert !BreedingPlan.budget(15,20,20,3,0,2);
   assert !BreedingPlan.budget(20,13,8,3,3,2);
   assert BreedingPlan.budget(20,14,8,3,3,2);
   assert !BreedingPlan.budget(20,14,8,3,3,3);
   boolean rejected=false;try{new BreedingPlan(mission,first,first,"wheat",100);}catch(IllegalArgumentException e){rejected=true;}assert rejected;
   System.out.println("PASS: exact pair continuation, mission expiry, two-feed material and nutrition floors");
 }
}
