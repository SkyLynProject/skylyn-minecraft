package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/** Bounded FIFO detached calculation lane. One outstanding request per actor,
 * including a cancelled request whose worker has not yet exited. No Host calls. */
public final class AdviceRuntime implements AutoCloseable {
 public record Scope(UUID actor,UUID generation,UUID epoch,UUID mission,UUID intent,String revision,String channel){
   public Scope{Objects.requireNonNull(actor);Objects.requireNonNull(generation);Objects.requireNonNull(epoch);Objects.requireNonNull(revision);Objects.requireNonNull(channel);}
 }
 public record Result(Scope scope,UUID request,long submitted,long completed,RecipeNeedAdvisor.QueryResult query){}
 @FunctionalInterface public interface Query {RecipeNeedAdvisor.QueryResult run(long deadline);}
 public record Metrics(long submitted,long completed,long expired,long cancelled,long failed,long rejected,long explored,long queueNanos,long runNanos,long cpuNanos,long cpuSamples,int outstanding,int queued){}
 private final ThreadPoolExecutor pool;
 private final ConcurrentHashMap<UUID,Job> active=new ConcurrentHashMap<>();
 private final LongAdder submitted=new LongAdder(),completed=new LongAdder(),expired=new LongAdder(),cancelled=new LongAdder(),failed=new LongAdder(),rejected=new LongAdder(),explored=new LongAdder(),queueNanos=new LongAdder(),runNanos=new LongAdder(),cpuNanos=new LongAdder(),cpuSamples=new LongAdder();
 private static final java.lang.management.ThreadMXBean CPU=java.lang.management.ManagementFactory.getThreadMXBean();
 private static long cpu(){try{return CPU.isCurrentThreadCpuTimeSupported()&&CPU.isThreadCpuTimeEnabled()?CPU.getCurrentThreadCpuTime():-1;}catch(RuntimeException ex){return -1;}}
 private final class Job extends FutureTask<Result>{
   final Scope scope;final long deadline;
   Job(Scope scope,long at,long deadline,UUID id,Query q){
     super(()->{
       long start=System.nanoTime();queueNanos.add(start-at);
       if(start-deadline>=0){expired.increment();return null;}
       long cpuStart=cpu();
       try{
         var result=q.run(deadline);long end=System.nanoTime();explored.add(result.explored());
         if(end-deadline>=0||Thread.currentThread().isInterrupted()){expired.increment();return null;}
         completed.increment();return new Result(scope,id,at,end,result);
       }catch(RuntimeException ex){failed.increment();throw ex;}
       finally{runNanos.add(System.nanoTime()-start);long endCpu=cpu();if(cpuStart>=0&&endCpu>=cpuStart){cpuNanos.add(endCpu-cpuStart);cpuSamples.increment();}}
     });this.scope=scope;this.deadline=deadline;
   }
   @Override public void run(){try{super.run();}finally{active.remove(scope.actor(),this);}}
   @Override public boolean cancel(boolean interrupt){
     boolean changed=super.cancel(interrupt);
     if(changed){cancelled.increment();if(pool.remove(this))active.remove(scope.actor(),this);}
     return changed;
   }
 }
 public AdviceRuntime(int threads,int capacity){
   if(threads<1||capacity<1)throw new IllegalArgumentException();
   pool=new ThreadPoolExecutor(threads,threads,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(capacity),r->{var t=new Thread(r,"SkyLyn-advice");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
 }
 public Future<Result> submit(Scope scope,long budgetNanos,Query query){
   if(budgetNanos<1||budgetNanos>TimeUnit.SECONDS.toNanos(5))throw new IllegalArgumentException("deadline");
   long now=System.nanoTime();var j=new Job(scope,now,now+budgetNanos,UUID.randomUUID(),query);
   if(active.putIfAbsent(scope.actor(),j)!=null){rejected.increment();return null;}
   try{pool.execute(j);submitted.increment();return j;}
   catch(RejectedExecutionException ex){active.remove(scope.actor(),j);rejected.increment();return null;}
 }
 /** Nonblocking expiry of queued requests; running queries observe their own cutoff. */
 public void expireQueued(){
   long now=System.nanoTime();
   for(var r:pool.getQueue())if(r instanceof Job j&&now-j.deadline>=0&&pool.remove(j)){
     expired.increment();j.cancel(false);active.remove(j.scope.actor(),j);
   }
 }
 public Metrics metrics(){return new Metrics(submitted.sum(),completed.sum(),expired.sum(),cancelled.sum(),failed.sum(),rejected.sum(),explored.sum(),queueNanos.sum(),runNanos.sum(),cpuNanos.sum(),cpuSamples.sum(),active.size(),pool.getQueue().size());}
 public void cancelAll(){for(var j:List.copyOf(active.values()))j.cancel(true);}
 @Override public void close(){cancelAll();pool.shutdownNow();}
 public static boolean matches(Result r,Scope current){return r!=null&&r.scope().equals(current);}
}
