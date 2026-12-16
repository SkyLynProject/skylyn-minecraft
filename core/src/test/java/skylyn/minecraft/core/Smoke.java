package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class Smoke {
 static void require(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
   CountDownLatch entered=new CountDownLatch(1), release=new CountDownLatch(1);
   AtomicInteger calls=new AtomicInteger();
   try(Runtime r=new Runtime(2,128,o->{
     entered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
     return new Runtime.Intent(o.lease(),o.tick(),o.tick()+100,1,0);
   })){
     var a=r.authorize(UUID.randomUUID(),UUID.randomUUID(),1);
     var o=new Runtime.Observation(a,1,0,0,0,true);
     require(r.offer(o));require(entered.await(2,TimeUnit.SECONDS));require(!r.offer(o));
     Runtime.Host host=new Runtime.Host(){public boolean valid(Runtime.Intent i){return true;}
       public Runtime.Result submit(Runtime.Intent i){calls.incrementAndGet();return Runtime.Result.SUBMITTED;}};
     for(int j=0;j<100;j++)require(r.drain(2,10,2_000_000,host,(i,v)->{})==0);
     r.revoke(a.actor());release.countDown();
     for(int j=0;j<100;j++){var l=r.authorize(UUID.randomUUID(),UUID.randomUUID(),1);
       require(r.offer(new Runtime.Observation(l,2,0,0,0,true)));}
     long deadline=System.nanoTime()+5_000_000_000L;
     while(calls.get()<100&&System.nanoTime()<deadline){r.drain(3,20,2_000_000,host,(i,v)->require(v==Runtime.Result.SUBMITTED));Thread.sleep(1);}
     require(calls.get()==100);
     System.out.println("PASS: pending planner, no reentry, revoked result excluded, 100 actors submitted");
   }
 }
}
