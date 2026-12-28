package skylyn.minecraft.core;
import java.util.*;
/** Owner-thread scope for provisional, non-mutating L2 reservations.
 * Register an exact release immediately after each successful reservation.
 * Returning early or throwing before commit releases in reverse order;
 * after commit the normal task lifecycle owns those reservations.
 * Never register rollback of native inventory or world effects here. */
public final class TaskAdmission implements AutoCloseable {
 private final Deque<Runnable> releases=new ArrayDeque<>();
 private boolean closed;
 public void onRollback(Runnable release){
  if(closed)throw new IllegalStateException("admission closed");
  releases.push(Objects.requireNonNull(release));
 }
 public void commit(){
  if(closed)throw new IllegalStateException("admission closed");
  closed=true;releases.clear();
 }
 @Override public void close(){
  if(closed)return;
  closed=true;
  RuntimeException failure=null;
  while(!releases.isEmpty()){
   try{releases.pop().run();}
   catch(RuntimeException ex){
    // A failed release must not prevent the remaining exact releases.
    if(failure==null)failure=ex;else if(failure!=ex)failure.addSuppressed(ex);
   }
  }
  if(failure!=null)throw failure;
 }
}
