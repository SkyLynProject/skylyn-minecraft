package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.IdleWorkAdvisor.*;
public final class IdleWorkAdvisorSmoke {
 public static void main(String[] args){
   assert reconcile(1,10,false,false,false,true)==Action.KEEP;
   assert reconcile(2,20,false,false,false,true)==Action.RELEASE;
   assert reconcile(4,40,false,false,false,false)==Action.KEEP;
   assert reconcile(5,50,false,false,false,false)==Action.KEEP;
   assert reconcile(40,600,false,false,false,false)==Action.KEEP;
   assert reconcile(5,50,false,false,false,true)==Action.RELEASE;
   assert reconcile(5,100,true,false,false,true)==Action.WAIT;
   assert reconcile(5,200,true,false,false,true)==Action.RELEASE;
   assert reconcile(5,39,false,true,false,true)==Action.WAIT;
   assert reconcile(5,40,false,true,false,true)==Action.RELEASE;
   assert reconcile(20,900,false,false,true,true)==Action.WAIT;
   assert classify(4,4,0,5,0,0,false)==Reason.GOAL_CAPACITY;
   assert classify(4,4,3,5,0,0,false)==Reason.SCOPE_MISMATCH;
   assert classify(4,4,3,5,3,0,false)==Reason.CANDIDATE_COOLDOWN;
   assert classify(4,4,3,0,0,0,true)==Reason.RECIPE_PENDING;
   assert surveyCapacity(16,3,0,false,true)==3;
   assert surveyCapacity(16,3,8,false,true)==5;
   assert surveyCapacity(16,3,8,false,false)==3;
   assert surveyCapacity(16,3,0,true,false)==8;
   assert surveyCapacity(1,1,1,true,true)==1;
   var a=new UUID(0,1);var b=new UUID(0,2);var c=new UUID(0,3);
   assert oldest(List.of(new Ready(a,50),new Ready(b,10),new Ready(c,20)),2).equals(List.of(b,c));
   assert oldest(List.of(new Ready(a,50),new Ready(c,20)),1).equals(List.of(c));
   System.out.println("PASS: bounded pending work, alternative release, fair ready selection, diagnostic categories, shortage-driven survey capacity");
 }
}
