package skylyn.minecraft.core;
import java.util.*;
public final class ReplanController {
 public enum State { NEED_PLAN, READY, WAIT_EFFECT, COMPLETE, BLOCKED, CANCELLED }
 private final String goal;private final int quantity,maxAttempts;
 private int attempts;private long revision;private State state=State.NEED_PLAN;
 private ResourcePlanner.Action action;
 public ReplanController(String goal,int quantity,int maxAttempts){this.goal=Objects.requireNonNull(goal);if(quantity<1||maxAttempts<1)throw new IllegalArgumentException();this.quantity=quantity;this.maxAttempts=maxAttempts;}
 public State state(){return state;} public long revision(){return revision;}
 public void observe(Map<String,Integer> stock){if(state!=State.CANCELLED&&state!=State.BLOCKED&&stock.getOrDefault(goal,0)>=quantity){state=State.COMPLETE;revision++;action=null;}}
 public boolean accept(long rev,ResourcePlanner.Answer answer){
   if(rev!=revision||state!=State.NEED_PLAN)return false;
   if(++attempts>maxAttempts||!answer.status().equals("FOUND")||answer.actions().isEmpty()){state=State.BLOCKED;return false;}
   action=answer.actions().get(0);state=State.READY;return true;
 }
 public Optional<ResourcePlanner.Action> next(){return state==State.READY?Optional.of(action):Optional.empty();}
 public boolean submitted(long rev){if(rev!=revision||state!=State.READY)return false;state=State.WAIT_EFFECT;return true;}
 public void effect(long rev,Map<String,Integer> stock){if(rev!=revision||state!=State.WAIT_EFFECT)return;state=State.NEED_PLAN;revision++;action=null;observe(stock);if(state==State.NEED_PLAN&&attempts>=maxAttempts)state=State.BLOCKED;}
 public void cancel(){if(state!=State.COMPLETE){state=State.CANCELLED;revision++;action=null;}}
}
