package skylyn.minecraft.core;
import java.util.*;
/** Single-owner production lifecycle; proposals never count as observed output. */
public final class ProductionTask {
 public enum State { PLANNING, EXECUTING, COMPLETED, BLOCKED, CANCELLED }
 private final UUID id=UUID.randomUUID();
 private final String goal;private final int quantity;
 private State state=State.PLANNING;private long revision;
 private List<ProductionAdvisor.Step> steps=List.of();private int cursor;
 public ProductionTask(String goal,int quantity){this.goal=Objects.requireNonNull(goal);if(quantity<1)throw new IllegalArgumentException();this.quantity=quantity;}
 public UUID id(){return id;} public long revision(){return revision;} public State state(){return state;}
 public boolean accept(long rev,ProductionAdvisor.Answer answer){
   if(rev!=revision||state!=State.PLANNING)return false;
   if(answer.status()!=ProductionAdvisor.Status.FOUND||answer.steps().isEmpty()){state=State.BLOCKED;return false;}
   steps=answer.steps();cursor=0;state=State.EXECUTING;return true;
 }
 public Optional<ProductionAdvisor.Step> next(){return state==State.EXECUTING?Optional.of(steps.get(cursor)):Optional.empty();}
 public void observe(long rev,boolean committed,long actualGoalCount){
   if(rev!=revision||state!=State.EXECUTING)return;
   if(!committed){state=State.BLOCKED;return;}
   revision++;
   if(actualGoalCount>=quantity){state=State.COMPLETED;return;}
   if(++cursor>=steps.size())state=State.BLOCKED;
 }
 public void replanAfterObservedStep(long rev,boolean committed,long actualGoalCount){
   if(rev!=revision||state!=State.EXECUTING)return;
   revision++;
   steps=List.of();cursor=0;
   state=!committed?State.BLOCKED:actualGoalCount>=quantity?State.COMPLETED:State.PLANNING;
 }
 public void initialObservation(long count){if(state==State.PLANNING&&count>=quantity)state=State.COMPLETED;}
 public void cancel(){if(state!=State.COMPLETED){revision++;state=State.CANCELLED;}}
 public String goal(){return goal;}
}
