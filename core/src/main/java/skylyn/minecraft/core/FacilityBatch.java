package skylyn.minecraft.core;
import java.util.*;
/** Tracks a single admitted batch; inventory observations are not causal attribution. */
public final class FacilityBatch {
 public enum State { RESERVED, WAIT_OUTPUT, READY, COMPLETE, UNKNOWN, CANCELLED }
 private State state=State.RESERVED;
 private final int expected;private final long deadline;
 public FacilityBatch(int expected,long deadline){if(expected<1)throw new IllegalArgumentException();this.expected=expected;this.deadline=deadline;}
 public State state(){return state;}
 public void loaded(boolean confirmed){if(state==State.RESERVED)state=confirmed?State.WAIT_OUTPUT:State.UNKNOWN;}
 public void observe(int output,boolean identityValid,long now){
   if(state!=State.WAIT_OUTPUT&&state!=State.READY)return;
   if(!identityValid||now>deadline||output>expected||output<0){state=State.UNKNOWN;return;}
   state=output==expected?State.READY:State.WAIT_OUTPUT;
 }
 public void collected(int observedTransfer){if(state==State.READY)state=observedTransfer==expected?State.COMPLETE:State.UNKNOWN;}
 public void cancel(){if(state==State.RESERVED||state==State.WAIT_OUTPUT||state==State.READY)state=State.CANCELLED;}
}
