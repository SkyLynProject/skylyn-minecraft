package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.CapabilityProcess.State.*;

public final class CapabilityProcessSmoke {
 public static void main(String[] args){
   var actor=UUID.randomUUID();
   var movement=new CapabilityProcess(actor,"move","site:a",10);
   assert movement.running();
   assert movement.progress(12,0,"PATH_PROGRESS");
   assert !movement.progress(11,0,"STALE");
   assert movement.finish(15,OBSERVED,1,"ARRIVED");
   assert !movement.cancel(16,"STOPPED");
   var replacement=new CapabilityProcess(actor,"move","site:b",16);
   assert !replacement.snapshot().id().equals(movement.snapshot().id());
   assert replacement.cancel(17,"REPLACED");
   assert movement.snapshot().detail().equals("ARRIVED");
   var pickup=new CapabilityProcess(actor,"pickup","item:wood",20);
   assert pickup.progress(21,2,"TRANSFER_CONFIRMED");
   assert !pickup.progress(22,1,"LOWER_QUANTITY");
   assert pickup.finish(23,OBSERVED,2,"PARTIAL_CONFIRMED");
   assert pickup.snapshot().confirmed()==2;
   var uncertain=new CapabilityProcess(actor,"pickup","item:ore",30);
   assert uncertain.progress(31,1,"TRANSFER_CONFIRMED");
   assert uncertain.finish(32,UNCONFIRMED,1,"TRANSFER_EFFECT_UNCONFIRMED");
   assert !uncertain.finish(33,OBSERVED,2,"REPLAY");
   assert uncertain.snapshot().confirmed()==1;
   var mining=new CapabilityProcess(actor,"break_block","site:c",40);
   assert mining.finish(41,BLOCKED,0,"INVALIDATED");
   assert !mining.running();
   System.out.println("PASS: independent process identity, monotonic confirmed progress, immutable terminal receipt, cancellation and unknown effect");
 }
}
