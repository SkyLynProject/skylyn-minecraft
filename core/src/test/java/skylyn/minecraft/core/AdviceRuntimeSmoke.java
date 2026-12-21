package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class AdviceRuntimeSmoke {
 static AdviceRuntime.Scope scope(UUID actor){return new AdviceRuntime.Scope(actor,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"r","ordinary");}
 static QueryResult result(){return new QueryResult(List.of(),0,0,0,true,false);}
 public static void main(String[] args)throws Exception{
   var a=scope(UUID.randomUUID());var b=scope(UUID.randomUUID());var c=scope(UUID.randomUUID());var d=scope(UUID.randomUUID());
   var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
   try(var runtime=new AdviceRuntime(1,2)){
     var first=runtime.submit(a,TimeUnit.SECONDS.toNanos(5),end->{
       entered.countDown();
       // Deliberately ignore interruption until test releases the latch: proves no overlap.
       for(;;)try{release.await();break;}catch(InterruptedException ex){}
       return result();
     });
     assert entered.await(2,TimeUnit.SECONDS);
     var order=new CopyOnWriteArrayList<UUID>();
     var second=runtime.submit(b,TimeUnit.SECONDS.toNanos(5),end->{order.add(b.actor());return result();});
     var third=runtime.submit(c,TimeUnit.SECONDS.toNanos(5),end->{order.add(c.actor());return result();});
     assert second!=null&&third!=null;
     assert runtime.submit(d,TimeUnit.SECONDS.toNanos(5),end->result())==null;
     assert first.cancel(true);
     assert runtime.submit(a,TimeUnit.SECONDS.toNanos(5),end->result())==null;
     release.countDown();
     var r=second.get(2,TimeUnit.SECONDS);assert AdviceRuntime.matches(r,b);
     assert !AdviceRuntime.matches(r,scope(b.actor()));
     assert third.get(2,TimeUnit.SECONDS)!=null;
     assert order.equals(List.of(b.actor(),c.actor()));
     assert runtime.metrics().rejected()>=2;
   }finally{release.countDown();}
   try(var runtime=new AdviceRuntime(1,2)){
     var in=new CountDownLatch(1);var out=new CountDownLatch(1);
     var first=runtime.submit(a,TimeUnit.SECONDS.toNanos(5),end->{in.countDown();try{out.await();}catch(InterruptedException ex){Thread.currentThread().interrupt();}return result();});
     try{
       assert in.await(2,TimeUnit.SECONDS);
       var late=runtime.submit(b,1,end->{throw new AssertionError("expired queue must not execute");});
       runtime.expireQueued();assert late.isCancelled();assert runtime.metrics().expired()==1;
     }finally{out.countDown();}
     assert first.get(2,TimeUnit.SECONDS)!=null;
   }
   try(var runtime=new AdviceRuntime(1,2)){
     var partial=runtime.submit(a,TimeUnit.SECONDS.toNanos(2),end->new QueryResult(List.of(),1,0,1,false,true)).get(2,TimeUnit.SECONDS);
     assert partial!=null&&partial.query().deadlineReached()&&!partial.query().complete();
   }
   var recipe=new RuleCatalog.Recipe("table",List.of(new RuleCatalog.Ingredient(Set.of("a"),1),new RuleCatalog.Ingredient(Set.of("b"),1),new RuleCatalog.Ingredient(Set.of("missing"),1)),"target",1,"table");
   var rules=new RuleCatalog("r",List.of(recipe));var idx=new Index(rules,rules);
   var roots=List.of(new Root("g","target",1,1));
   var sources=List.of(new Source("sa","a",1),new Source("sb","b",1));
   var q=bounded(idx,Map.of(),sources,true,false,roots,Map.of(),true,1200,System.nanoTime()+TimeUnit.SECONDS.toNanos(2));
   assert q.explored()<=1200;
   assert q.candidates().stream().filter(x->x.status()==Status.PARTIAL).count()==2:q;
   assert q.candidates().stream().filter(x->x.status()==Status.PARTIAL).allMatch(x->revalidate(idx,x,Map.of(),sources,true,false).isPresent());
   var tiny=bounded(idx,Map.of(),sources,true,false,roots,Map.of(),true,1,System.nanoTime()+TimeUnit.SECONDS.toNanos(2));
   assert tiny.explored()<=1&&!tiny.complete();
   var expired=bounded(idx,Map.of(),sources,true,false,roots,Map.of(),true,1200,System.nanoTime()-1);
   assert expired.deadlineReached()&&expired.candidates().isEmpty()&&expired.explored()==0;
   System.out.println("PASS: scoped result, bounded FIFO, cancellation occupancy, queue expiry, all obtained partial candidates and shared node budget");
 }
}
