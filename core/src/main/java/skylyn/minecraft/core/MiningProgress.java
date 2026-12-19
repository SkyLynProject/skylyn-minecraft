package skylyn.minecraft.core;
/** Host-owned progress; every tick must be validated by the caller. */
public final class MiningProgress {
 public enum State { ACTIVE, READY, CANCELLED, SUBMITTED }
 private final int required;
 private int elapsed;
 private State state=State.ACTIVE;
 public MiningProgress(int required){if(required<1)throw new IllegalArgumentException();this.required=required;}
 public State advance(boolean valid){
   if(state!=State.ACTIVE)return state;
   if(!valid){state=State.CANCELLED;return state;}
   if(++elapsed>=required)state=State.READY;
   return state;
 }
 public void cancel(){if(state!=State.SUBMITTED)state=State.CANCELLED;}
 public boolean submit(){if(state!=State.READY)return false;state=State.SUBMITTED;return true;}
 public int elapsed(){return elapsed;}
 /** UI crack stage, 0..9; negative clears a cancelled/submitted overlay. */
 public int crackStage(){return state==State.CANCELLED||state==State.SUBMITTED?-1:(int)Math.min(9,10L*elapsed/required);}
 public State state(){return state;}
}
