package skylyn.minecraft.host;
import skylyn.minecraft.core.WorldMemory;
import java.nio.file.Path;
import java.util.concurrent.*;

/** Server-thread journal ownership. Only immutable snapshots cross to the single IO worker. */
final class MemoryCheckpoint {
 private final Path path;
 private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"SkyLyn-memory-io");t.setDaemon(true);return t;});
 private WorldMemory memory;
 private boolean enabled=true,dirty=false;
 private Future<?> pending;
 MemoryCheckpoint(Path path){
  this.path=path;
  try{memory=WorldMemory.load(path);SkyLynMod.LOG.info("SKYLYN_MEMORY loaded groups={} historical_only=true",memory.groups());}
  catch(java.io.IOException|RuntimeException ex){
   memory=new WorldMemory();enabled=false;
   SkyLynMod.LOG.warn("SKYLYN_MEMORY load rejected; original file retained; memory-only mode: {}",ex.toString());
  }
 }
 WorldMemory.Journal journal(WorldMemory.Key key){return memory.journal(key);}
 void changed(){dirty=true;}
 private void reconcile(){
  if(pending==null||!pending.isDone())return;
  try{pending.get();}
  catch(InterruptedException ex){Thread.currentThread().interrupt();dirty=true;}
  catch(ExecutionException ex){dirty=true;SkyLynMod.LOG.warn("SKYLYN_MEMORY checkpoint failed: {}",ex.getCause().toString());}
  pending=null;
 }
 void checkpoint(){
  reconcile();if(!enabled||!dirty||pending!=null)return;
  var snapshot=memory.snapshot();dirty=false;
  pending=writer.submit(()->{WorldMemory.save(path,snapshot);return null;});
 }
 void close(){
  // Final serialization is ordered after the existing writer; no concurrent competing rename.
  if(enabled){
   if(pending!=null)try{pending.get();}catch(InterruptedException ex){Thread.currentThread().interrupt();dirty=true;}catch(ExecutionException ex){dirty=true;SkyLynMod.LOG.warn("SKYLYN_MEMORY previous checkpoint failed: {}",ex.getCause().toString());}
   if(dirty&&!Thread.currentThread().isInterrupted())try{WorldMemory.save(path,memory.snapshot());dirty=false;}
   catch(java.io.IOException|RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_MEMORY final checkpoint failed: {}",ex.toString());}
  }
  writer.shutdown();
 }
}
