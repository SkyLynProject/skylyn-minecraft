package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.*;
public class LifecycleSmoke {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
   var started=new CountDownLatch(1);var release=new CountDownLatch(1);
   try(var r=new Runtime(2,4,o->{started.countDown();try{release.await();}catch(InterruptedException e){return null;}return new Runtime.Intent(o.lease(),o.tick(),o.tick()+1,1,0);})){
     UUID id=UUID.randomUUID();var a=r.authorize(id,UUID.randomUUID(),1);
     check(r.offer(new Runtime.Observation(a,1,0,0,0,true)));check(started.await(2,TimeUnit.SECONDS));
     r.revoke(id);var b=r.authorize(id,UUID.randomUUID(),2);
     check(!r.offer(new Runtime.Observation(b,2,0,0,0,true)));release.countDown();
     long deadline=System.nanoTime()+2_000_000_000L;
     while(!r.offer(new Runtime.Observation(b,2,0,0,0,true))){check(System.nanoTime()<deadline);Thread.sleep(1);}
     var result=new java.util.concurrent.atomic.AtomicReference<Runtime.Result>();
     Runtime.Host host=new Runtime.Host(){public boolean valid(Runtime.Intent i){throw new AssertionError("expired intent reached host");}public Runtime.Result submit(Runtime.Intent i){throw new AssertionError();}};
     while(result.get()==null){check(System.nanoTime()<deadline);r.drain(4,4,2_000_000,host,(i,v)->result.set(v));Thread.sleep(1);}
     check(result.get()==Runtime.Result.STALE);
   }
   var l=new TaskLedger();var actor=UUID.randomUUID();var t=l.assign(actor,"collect logs",10);
   try{l.assign(actor,"other",1);throw new AssertionError();}catch(IllegalArgumentException expected){}
   t=l.observe(t.id(),t.revision(),6);t=l.pause(t.id(),t.revision());check(t.observed()==6&&t.state()==TaskLedger.State.PAUSED);
   System.out.println("PASS: cross-epoch exclusion, expiry, single task, partial progress retained");
 }
}
