package skylyn.minecraft.core;
import java.util.UUID;
/** L1 fixed purpose and bounded delegation; no world access. */
public final class StrategicGoal {
 public enum State { PROPOSED, ACTIVE, PAUSED, ACCEPTED, REVOKED }
 public record Intent(UUID id,String team,String dimension,int x,int y,int z){
  public Intent {if(id==null||team==null||!team.matches("[A-Za-z0-9_-]{1,32}")||dimension==null||dimension.isBlank())throw new IllegalArgumentException();}
 }
 private final Intent intent;
 private State state=State.PROPOSED;
 private UUID task;
 private String evidence="NONE";
 public StrategicGoal(Intent intent){this.intent=java.util.Objects.requireNonNull(intent);}
 public Intent intent(){return intent;}
 public State state(){return state;}
 public UUID task(){return task;}
 public String evidence(){return evidence;}
 public boolean admit(UUID id){
  if(state!=State.PROPOSED||id==null)return false;
  task=id;state=State.ACTIVE;return true;
 }
 public void blocked(){if(state==State.PROPOSED){state=State.PAUSED;evidence="NO_ADMISSION";}}
 public boolean observe(UUID id,String result){
  if(state!=State.ACTIVE||!task.equals(id)||result==null)return false;
  evidence=result;
  state="ARRIVAL_OBSERVED".equals(result)?State.ACCEPTED:"REVOKED".equals(result)?State.REVOKED:State.PAUSED;
  return true;
 }
 public boolean resume(){if(state!=State.PAUSED)return false;state=State.PROPOSED;task=null;return true;}
 public void revoke(){if(state!=State.ACCEPTED){state=State.REVOKED;}}
}
