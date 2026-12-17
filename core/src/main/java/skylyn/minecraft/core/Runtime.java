package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Host-thread owned registry; workers only receive immutable values. */
public final class Runtime implements AutoCloseable {
 public record Lease(UUID actor,long epoch,long revision,UUID task) {}
 public record Observation(Lease lease,long tick,int x,int y,int z,boolean grounded,int targetX,int targetY,int targetZ,Terrain terrain) {
 public Observation(Lease l,long t,int x,int y,int z,boolean g,int tx,int ty,int tz){this(l,t,x,y,z,g,tx,ty,tz,null);}
 public Observation(Lease l,long t,int x,int y,int z,boolean g){this(l,t,x,y,z,g,x,y,z);}
 }
 public record Intent(Lease lease,long observedTick,long expiresTick,int dx,int dz,Integer originX,Integer originZ) {
 public Intent(Lease l,long o,long e,int dx,int dz){this(l,o,e,dx,dz,null,null);}
 }
 public enum Result { SUBMITTED, REJECTED, STALE, FAILED }
 public interface Host {
   boolean valid(Intent intent);
   Result submit(Intent intent);
 }
 private static final class Slot {
   final Lease lease;
   final AtomicBoolean busy=new AtomicBoolean();
   final AtomicReference<Intent> ready=new AtomicReference<>();
   Slot(Lease l){lease=l;}
 }
 private final Thread owner=Thread.currentThread();
 private final Map<UUID,Slot> slots=new LinkedHashMap<>();
 private final ConcurrentHashMap<UUID,Slot> inFlight=new ConcurrentHashMap<>();
 private final ThreadPoolExecutor pool;
 private final boolean ownsPool;
 private final Function<Observation,Intent> planner;
 private long epoch;
 private boolean closed;
 private int cursor;
 public final LongAdder rejected=new LongAdder(), failures=new LongAdder();
 public Runtime(int workers,int capacity,Function<Observation,Intent> planner){
   this(new ThreadPoolExecutor(workers,workers,0,TimeUnit.MILLISECONDS,
      new ArrayBlockingQueue<>(capacity),r->{Thread t=new Thread(r,"skylyn-cognition");t.setDaemon(true);return t;},
      new ThreadPoolExecutor.AbortPolicy()),planner,true);
 }
 public Runtime(ThreadPoolExecutor pool,Function<Observation,Intent> planner){this(pool,planner,false);}
 private Runtime(ThreadPoolExecutor pool,Function<Observation,Intent> planner,boolean ownsPool){this.pool=Objects.requireNonNull(pool);this.planner=Objects.requireNonNull(planner);this.ownsPool=ownsPool;}
 private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException("host thread only");}
 public Lease authorize(UUID actor,UUID task,long revision){
   check();if(closed)throw new IllegalStateException("closed");
   Lease l=new Lease(actor,++epoch,revision,task);slots.put(actor,new Slot(l));return l;
 }
 public void revoke(UUID actor){check();slots.remove(actor);}
 public boolean offer(Observation o){
   check();Slot s=slots.get(o.lease.actor);
   if(closed||s==null||!s.lease.equals(o.lease)||s.ready.get()!=null||!s.busy.compareAndSet(false,true))return false;
   if(inFlight.putIfAbsent(o.lease.actor,s)!=null){s.busy.set(false);return false;}
   try {
     pool.execute(()->{try{
       Intent i=planner.apply(o);
       if(i!=null&&i.lease.equals(o.lease)&&i.observedTick==o.tick)s.ready.set(i);
     }catch(RuntimeException e){failures.increment();}finally{inFlight.remove(o.lease.actor,s);s.busy.set(false);}});
     return true;
   }catch(RejectedExecutionException e){inFlight.remove(o.lease.actor,s);s.busy.set(false);rejected.increment();return false;}
 }
 public int drain(long tick,int limit,long nanos,Host host,BiConsumer<Intent,Result> feedback){
   check();if(closed||limit<=0||nanos<=0)return 0;
   long start=System.nanoTime();int done=0;
   var list=new ArrayList<>(slots.values());int size=list.size();
   for(int j=0;j<size&&done<limit&&System.nanoTime()-start<nanos;j++){
     Slot s=list.get(Math.floorMod(cursor++,size));
     Intent i=s.ready.getAndSet(null);if(i==null)continue;
     Result result;
     try {
       result=slots.get(i.lease.actor)!=s||!s.lease.equals(i.lease)||tick<i.observedTick||tick>i.expiresTick
          ?Result.STALE:!host.valid(i)?Result.REJECTED:slots.get(i.lease.actor)!=s?Result.STALE:host.submit(i);
     }catch(RuntimeException e){failures.increment();result=Result.FAILED;}
     feedback.accept(i,result);done++;
   }
   return done;
 }
 public int queued(){return pool.getQueue().size();}
 @Override public void close(){check();closed=true;slots.clear();if(ownsPool)pool.shutdownNow();}
}
