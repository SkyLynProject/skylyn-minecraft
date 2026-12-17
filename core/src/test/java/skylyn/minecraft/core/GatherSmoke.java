package skylyn.minecraft.core;
import java.util.concurrent.*;
public class GatherSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
   var f=new GatherFlow(2,0);
   check(f.advance(0,GatherFlow.Phase.APPROACH,1));
   check(!f.advance(0,GatherFlow.Phase.MINE,2));
   check(f.advance(1,GatherFlow.Phase.MINE,2));
   check(f.advance(2,GatherFlow.Phase.PICKUP,62));
   f.observe(1);check(!f.terminal());
   check(f.advance(3,GatherFlow.Phase.FIND,70));f.observe(2);check(f.phase()==GatherFlow.Phase.COMPLETE);
   var g=new GatherFlow(1,0);g.checkTimeout(1201);check(g.phase()==GatherFlow.Phase.BLOCKED);
   var c=new GatherFlow(1,0);c.cancel();check(!c.advance(0,GatherFlow.Phase.MINE,1));
   var pool=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(2));
   try{var runtime=new Runtime(pool,MovePlanner::plan);runtime.close();check(pool.submit(()->42).get()==42);}finally{pool.shutdownNow();}
   System.out.println("PASS: objective phase transitions, stale revision, observed completion, timeout, cancellation, shared pool ownership");
 }
}
