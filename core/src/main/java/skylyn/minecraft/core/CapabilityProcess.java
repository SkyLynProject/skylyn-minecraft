package skylyn.minecraft.core;

import java.util.*;

/** L0 caller-owned process bookkeeping, independent of the operation's purpose.
 * Does not schedule, choose goals, grant authority or invoke native operations.
 * The caller retains the handle and supplies actual progress/terminal observations. */
public final class CapabilityProcess {
 public enum State { RUNNING, OBSERVED, BLOCKED, CANCELLED, UNCONFIRMED }
 public record Snapshot(UUID id,UUID actor,String capability,String target,long started,long updated,
                        State state,int confirmed,String detail){}
 private final Thread owner=Thread.currentThread();
 private final UUID id=UUID.randomUUID(),actor;
 private final String capability,target;
 private final long started;
 private long updated;
 private State state=State.RUNNING;
 private int confirmed;
 private final Map<UUID,Integer> transfers=new LinkedHashMap<>();
 private String detail="STARTED";
 public CapabilityProcess(UUID actor,String capability,String target,long now){
  this.actor=Objects.requireNonNull(actor);
  if(capability==null||capability.isBlank()||target==null||target.isBlank()||now<0)throw new IllegalArgumentException();
  this.capability=capability;this.target=target;started=updated=now;
 }
 private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("process owner thread");}
 public boolean running(){thread();return state==State.RUNNING;}
 public Snapshot snapshot(){thread();return new Snapshot(id,actor,capability,target,started,updated,state,confirmed,detail);}
 /** Record only an independently verified source debit + destination credit.
  * Each source identity is retained across a partial/cancelled pickup job. */
 public boolean transfer(long now,UUID source,int actual){
  thread();Objects.requireNonNull(source);
  if(!capability.equals("skylyn:pickup")||actual<=0||!running()||now<updated)return false;
  int next=Math.addExact(confirmed,actual),total=Math.addExact(transfers.getOrDefault(source,0),actual);
  if(!progress(now,next,"TRANSFER_CONFIRMED"))return false;
  transfers.put(source,total);return true;
 }
 public Map<UUID,Integer> transferQuantities(){thread();return Map.copyOf(transfers);}
 /** Absolute observed quantity, not a predicted effect or an incremental replay. */
 public boolean progress(long now,int actual,String detail){
  thread();Objects.requireNonNull(detail);
  if(!running()||now<updated||actual<confirmed)return false;
  updated=now;confirmed=actual;this.detail=detail;return true;
 }
 public boolean finish(long now,State result,int actual,String detail){
  thread();Objects.requireNonNull(result);
  if(result==State.RUNNING||!progress(now,actual,detail))return false;
  state=result;return true;
 }
 public boolean cancel(long now,String reason){return finish(now,State.CANCELLED,confirmed,reason);}
}
