package skylyn.minecraft.host;
import skylyn.minecraft.core.OrganizationArchive;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
final class OrganizationCheckpoint {
 private final Path path;
 private final Map<UUID,OrganizationArchive.Entry> entries=new LinkedHashMap<>();
 private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"SkyLyn-organization-io");t.setDaemon(true);return t;});
 private Future<?> pending;
 private boolean enabled=true,dirty;
 OrganizationCheckpoint(Path path){
   this.path=path;
   try{for(var e:OrganizationArchive.load(path))entries.put(e.key().group(),e);}
   catch(java.io.IOException|RuntimeException ex){entries.clear();enabled=false;SkyLynMod.LOG.warn("SKYLYN_ORG_ARCHIVE rejected; preserved original; recovery unavailable: {}",ex.toString());}
 }
 boolean enabled(){return enabled;}
 Optional<OrganizationArchive.Entry> entry(UUID group){return Optional.ofNullable(entries.get(group));}
 List<OrganizationArchive.Entry> entries(){return List.copyOf(entries.values());}
 boolean permits(OrganizationArchive.Key key){
   var old=entries.get(key.group());return enabled&&(old==null?entries.size()<OrganizationArchive.MAX_GROUPS:old.key().equals(key));
 }
 boolean record(OrganizationArchive.Entry entry){
   if(!permits(entry.key()))return false;
   var old=entries.put(entry.key().group(),entry);dirty|=!entry.equals(old);return true;
 }
 private void reconcile(){
   if(pending==null||!pending.isDone())return;
   try{pending.get();}catch(InterruptedException ex){Thread.currentThread().interrupt();dirty=true;}
   catch(ExecutionException ex){dirty=true;SkyLynMod.LOG.warn("SKYLYN_ORG_ARCHIVE write failed: {}",ex.getCause().toString());}pending=null;
 }
 void checkpoint(){
   reconcile();if(!enabled||!dirty||pending!=null)return;
   var snapshot=entries();dirty=false;pending=writer.submit(()->{OrganizationArchive.save(path,snapshot);return null;});
 }
 void close(){
   if(enabled){
     if(pending!=null)try{pending.get();}catch(InterruptedException ex){Thread.currentThread().interrupt();dirty=true;}catch(ExecutionException ex){dirty=true;}
     if(dirty&&!Thread.currentThread().isInterrupted())try{OrganizationArchive.save(path,entries());}
     catch(java.io.IOException|RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_ORG_ARCHIVE final write failed: {}",ex.toString());}
   }
   writer.shutdown();
 }
}
