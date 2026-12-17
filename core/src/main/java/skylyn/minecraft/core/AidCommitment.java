package skylyn.minecraft.core;
import java.util.*;
/** One-shot agreement consumption; uncertain effects cannot be retried. */
public final class AidCommitment {
 public enum State { READY, SUBMITTED, OBSERVED, REJECTED, UNCONFIRMED }
 private State state=State.READY;
 public State state(){return state;}
 public boolean submit(boolean agreementCurrent,boolean admission){
  if(state!=State.READY||!agreementCurrent||!admission)return false;
  state=State.SUBMITTED;return true;
 }
 public boolean finish(boolean observed,boolean unchanged){
  if(state!=State.SUBMITTED)return false;
  state=observed?State.OBSERVED:unchanged?State.REJECTED:State.UNCONFIRMED;return true;
 }
}
