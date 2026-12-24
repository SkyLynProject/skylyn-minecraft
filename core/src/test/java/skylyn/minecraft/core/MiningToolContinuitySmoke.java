package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.ToolAdvisor.*;
public final class MiningToolContinuitySmoke {
 public static void main(String[] args){
   assert supportedVanillaTool(true,false,1,true,1);
   assert !supportedVanillaTool(true,false,1,true,0);
   assert !supportedVanillaTool(true,true,1,true,50);
   assert !supportedVanillaTool(false,false,1,true,50);
   assert !supportedVanillaTool(true,false,2,true,50);
   assert !supportedVanillaTool(true,false,1,false,50);
   assert basicPickRetention(false,0)==1;
   assert basicPickRetention(true,0)==0;
   assert basicPickRetention(true,2)==2;
   var wooden=new Tool("wood",0,2,true,30,true);
   var stone=new Tool("stone",1,4,true,100,true);
   assert choose(List.of(wooden,stone),1.5).orElseThrow().equals(stone);
   assert choose(List.of(wooden,stone),1.5,new Policy(OptionalInt.empty(),Set.of(1))).orElseThrow().equals(wooden);
   assert choose(List.of(new Tool("wood",0,2,false,30,true),stone),3).orElseThrow().equals(stone);
   System.out.println("PASS: actual supported tool envelope, redundant wooden pick retention, better tool and reserve selection");
 }
}
