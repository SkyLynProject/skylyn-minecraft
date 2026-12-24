package skylyn.minecraft.core;
import java.util.*;
public final class PickupRecoveryProgressSmoke {
 public static void main(String[] args){
   var actor=new UUID(0,1);var drop=new UUID(0,2);
   assert PickupAdvisor.choose(new PickupAdvisor.Query(actor,1,0,"log",
     List.of(new PickupAdvisor.Drop(drop,"log",1,2.26)))).isEmpty();
   assert PickupAdvisor.choose(new PickupAdvisor.Query(actor,1,0,"log",
     List.of(new PickupAdvisor.Drop(drop,"log",1,2.25)))).orElseThrow().drop().equals(drop);
   assert PickupAdvisor.approachProgress(36,16);
   assert PickupAdvisor.approachProgress(9,4);
   assert !PickupAdvisor.approachProgress(9,8);
   assert !PickupAdvisor.approachProgress(4,9);
   assert !PickupAdvisor.approachProgress(9,9);
   assert !PickupAdvisor.approachProgress(Double.NaN,1);
   var attempts=new PickupApproachBudget<String>();
   assert attempts.record(drop,"nearer","start");
   assert !attempts.mayTry(drop,"nearer","other");
   System.out.println("PASS: bounded approach progress is not pickup admission; no no-op or repeated stand");
 }
}
