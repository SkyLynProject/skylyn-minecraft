package skylyn.minecraft.core;
import java.util.*;
public class PickupApproachBudgetSmoke {
 public static void main(String[] args){
   var b=new PickupApproachBudget<String>();var drop=UUID.randomUUID();
   // Regression: an already occupied block coordinate cannot be reissued.
   if(b.record(drop,"same","same"))throw new AssertionError("no-op arrival");
   if(!b.record(drop,"a","same")||b.record(drop,"a","same"))throw new AssertionError("duplicate station");
   for(String s:List.of("b","c","d"))if(!b.record(drop,s,"same"))throw new AssertionError();
   if(b.hasAttempts(drop)||b.record(drop,"e","same"))throw new AssertionError("bounded attempts");
   if(!b.hasAttempts(UUID.randomUUID())||!b.record(UUID.randomUUID(),"a","same"))throw new AssertionError("independent drop");
   var fresh=new PickupApproachBudget<String>();
   if(!fresh.record(drop,"a","same"))throw new AssertionError("fresh pickup job");
   var bounded=new PickupApproachBudget<String>();
   for(int i=0;i<32;i++)if(!bounded.record(UUID.randomUUID(),"a","same"))throw new AssertionError();
   if(bounded.record(UUID.randomUUID(),"a","same"))throw new AssertionError("bounded drop memory");
   System.out.println("PASS: no-op pickup station, duplicate station, bounded attempts, independent drop/job");
 }
}
