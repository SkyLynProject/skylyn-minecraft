package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.PlacementInteraction.*;
import static skylyn.minecraft.core.FacilityCommitment.State.*;
public final class FacilityCommitmentSmoke {
 static final String TABLE="minecraft:crafting_table";
 static UUID id(){return UUID.randomUUID();}
 static Scope bind(PlacementInteractionSmoke.Mock port,UUID task,UUID actor,UUID mission,FacilityIntent intent){
   var scope=new Scope(id(),"test-world",actor,id(),id(),Optional.of(id()),task,mission,intent.id(),id());
   port.live=scope;port.issued=scope;return scope;
 }
 public static void main(String[] args){
   var org=new FacilityCommitment();var site=new Site("test-world",4,64,0);
   var task=org.ensure("table",TABLE,site).orElseThrow();
   assert org.ensure("table",TABLE,site).orElseThrow().id().equals(task.id());
   assert org.ensure("table",TABLE,new Site("test-world",5,64,0)).isEmpty();
   UUID actor=id(),mission=id();
   assert org.attach("table",actor,mission).isPresent();
   var intent=new FacilityIntent(task.id(),mission,site);
   assert intent.observe(0)==FacilityIntent.Condition.ACQUIRE_ITEM;
   assert FacilityIntent.permits(0,FacilityIntent.Action.DEPENDENCY);
   assert !FacilityIntent.permits(0,FacilityIntent.Action.PLACE);
   assert intent.observe(1)==FacilityIntent.Condition.REACH_AND_PLACE;
   assert !FacilityIntent.permits(1,FacilityIntent.Action.DEPENDENCY);
   assert !FacilityIntent.permits(1,FacilityIntent.Action.OTHER);
   assert FacilityIntent.permits(1,FacilityIntent.Action.TARGET_TRAVEL);
   assert FacilityIntent.permits(1,FacilityIntent.Action.PLACE);
   assert intent.observe(0)==FacilityIntent.Condition.ACQUIRE_ITEM;
   assert !org.available("table");
   assert org.attach("table",id(),id()).isEmpty();
   var stale=new PlacementInteractionSmoke.Mock();
   bind(stale,task.id(),actor,mission,intent);
   var oldReceipt=new PlacementInteraction(8).execute(stale.proposal(),stale);
   assert oldReceipt.confirmed();
   assert !org.accept(task.id(),actor,mission,oldReceipt,false);
   assert org.detach(task.id(),mission,"release member");
   assert org.current("table").orElseThrow().state()==PAUSED;
   assert !org.accept(task.id(),actor,mission,oldReceipt,true);
   UUID other=id(),second=id();
   assert org.attach("table",other,second).orElseThrow().id().equals(task.id());
   var newIntent=new FacilityIntent(task.id(),second,site);
   var port=new PlacementInteractionSmoke.Mock();
   bind(port,task.id(),other,second,newIntent);
   var proposal=port.proposal();
   var receipt=new PlacementInteraction(8).execute(proposal,port);
   assert receipt.confirmed();
   assert !org.accept(task.id(),other,second,oldReceipt,true);
   assert !org.accept(task.id(),other,second,receipt,false);
   assert org.accept(task.id(),other,second,receipt,true);
   assert !org.accept(task.id(),other,second,receipt,true);
   assert !org.available("table")&&org.current("table").orElseThrow().state()==ACCEPTED;
   assert !org.detach(task.id(),second,"late close");
   assert org.snapshot().size()==1;
   assert org.ensure("table",TABLE,site).orElseThrow().id().equals(task.id());
   assert !org.observedLoss("table",new Site("test-world",6,64,0));
   assert org.observedLoss("table",site);
   var replacement=org.ensure("table",TABLE,site).orElseThrow();
   assert !replacement.id().equals(task.id())&&org.snapshot().size()==2;
   UUID next=id();
   assert org.attach("table",actor,next).isPresent();
   assert org.detach(replacement.id(),next,"callback revoked");
   assert org.uncertain(replacement.id(),next,id());
   assert !org.available("table")&&org.current("table").orElseThrow().state()==UNCERTAIN;
   assert !org.observedLoss("table",site);
   assert org.snapshot().stream().anyMatch(t->t.id().equals(task.id())&&t.state()==ACCEPTED&&receipt.operation().equals(t.effect()));
   System.out.println("PASS: stable task, member handover, condition invalidation, receipt/registration, accepted stub, observed loss, uncertain quarantine");
 }
}
