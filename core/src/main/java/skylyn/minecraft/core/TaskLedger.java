package skylyn.minecraft.core;
import java.util.*;
/** Minimal L2 ledger. All mutation belongs to its creating thread. */
public final class TaskLedger {
 public enum State { RUNNING, PAUSED, COMPLETED, CANCELLED }
 public record Task(UUID id, UUID actor, String purpose, int required, int observed, State state, long revision) {}
 private final Thread owner=Thread.currentThread();
 private final Map<UUID,Task> tasks=new LinkedHashMap<>();
 private final Map<UUID,UUID> active=new HashMap<>();
 private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException("ledger owner only");}
 public Task assign(UUID actor,String purpose,int required){
   check();Objects.requireNonNull(actor);Objects.requireNonNull(purpose);
   if(required<1||active.containsKey(actor))throw new IllegalArgumentException("invalid or occupied");
   Task t=new Task(UUID.randomUUID(),actor,purpose,required,0,State.RUNNING,1);
   tasks.put(t.id,t);active.put(actor,t.id);return t;
 }
 public Task observe(UUID id,long revision,int observed){
   check();Task t=require(id,revision);
   if(t.state!=State.RUNNING||observed<t.observed)throw new IllegalStateException("invalid evidence");
   return replace(t,observed,observed>=t.required?State.COMPLETED:State.RUNNING);
 }
 public Task pause(UUID id,long revision){check();Task t=require(id,revision);if(t.state!=State.RUNNING)throw new IllegalStateException();return replace(t,t.observed,State.PAUSED);}
 public Task cancel(UUID id,long revision){check();Task t=require(id,revision);if(t.state!=State.RUNNING&&t.state!=State.PAUSED)throw new IllegalStateException();return replace(t,t.observed,State.CANCELLED);}
 private Task require(UUID id,long revision){Task t=tasks.get(id);if(t==null||t.revision!=revision)throw new IllegalStateException("stale task");return t;}
 private Task replace(Task t,int n,State state){
   Task next=new Task(t.id,t.actor,t.purpose,t.required,n,state,t.revision+1);
   tasks.put(t.id,next);if(state!=State.RUNNING)active.remove(t.actor,t.id);return next;
 }
 public List<Task> snapshot(){check();return List.copyOf(tasks.values());}
}
