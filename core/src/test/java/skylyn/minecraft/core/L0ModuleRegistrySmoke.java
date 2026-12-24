package skylyn.minecraft.core;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static skylyn.minecraft.core.L0ModuleRegistry.*;

public final class L0ModuleRegistrySmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static void fails(Runnable r){try{r.run();throw new AssertionError("expected failure");}catch(IllegalArgumentException|IllegalStateException expected){}}
 static final Key<Integer,Integer> KEY=new Key<>("test:quantity","1.0.0",Integer.class,Integer.class);
 static Tool<Integer,Integer> tool(java.util.function.Function<Integer,Integer> f){
  return new Tool<>(KEY,new Description(KEY,Kind.CALCULATOR,"quantity","items","one input","offline fixture","self-authored test",DeadlineSupport.NONE,List.of()),f);
 }
 static L0ModuleRegistry.Module mod(String id,Set<ModuleId> deps,Tool<?,?> t){
  return new L0ModuleRegistry.Module(new ModuleId(id,"1.0.0"),deps,Set.of("test:host"),List.of(t));
 }
 static Tool<String,String> alternate(String id){
  var k=new Key<>(id,"1.0.0",String.class,String.class);
  return new Tool<>(k,new Description(k,Kind.CALCULATOR,"test","text","fixture","offline","test",DeadlineSupport.NONE,List.of()),x->x);
 }
 public static void main(String[] args)throws Exception{
  var calls=new AtomicInteger();var first=mod("test:first",Set.of(),tool(x->{calls.incrementAndGet();return x+1;}));
  var snapshot=new Snapshot("test:host",List.of(first));
  check(snapshot.discover().size()==1&&snapshot.provider(KEY).orElseThrow().equals(first.identity()));
  var sameFieldsDifferentSemantic=new Key<>("test:other","1.0.0",Integer.class,Integer.class);
  check(snapshot.bind(sameFieldsDifferentSemantic).isEmpty());
  var wrongType=new Key<>("test:quantity","1.0.0",String.class,String.class);
  check(snapshot.bind(wrongType).isEmpty());
  fails(()->new Snapshot("test:host",List.of(first,first)));
  fails(()->new Snapshot("test:host",List.of(first,mod("test:duplicate",Set.of(),tool(x->x)))));
  fails(()->new Snapshot("test:host",List.of(mod("test:wrong",Set.of(new ModuleId("test:first","2.0.0")),alternate("test:alt")),first)));
  fails(()->new Snapshot("other:host",List.of(first)));
  var a=new ModuleId("test:a","1.0.0");var b=new ModuleId("test:b","1.0.0");
  fails(()->new Snapshot("test:host",List.of(mod(a.id(),Set.of(b),alternate("test:aa")),mod(b.id(),Set.of(a),alternate("test:bb")))));
  check(snapshot.bind(KEY).orElseThrow().apply(2)==3);
  var scope=new Knowledge.Scope("rules1","world",UUID.randomUUID(),1);
  var ctx=new Context(scope,"obs",5);
  var input=new Input<>(scope,"obs",4,9,2,List.of(new Knowledge.Evidence("host",Knowledge.Kind.OBSERVATION,"fixture",4)));
  var pub=new Publication(snapshot,"rules1");
  var result=pub.query(KEY,input,ctx,false);
  check(result.status()==Status.RETURNED&&result.output().orElseThrow()==3&&pub.applicable(result,ctx));
  int before=calls.get();
  check(pub.query(KEY,input,new Context(new Knowledge.Scope("rules1","world",UUID.randomUUID(),1),"obs",5),false).status()==Status.STALE_INPUT);
  check(pub.query(KEY,input,new Context(scope,"obs",10),false).status()==Status.STALE_INPUT);
  check(pub.query(KEY,input,new Context(scope,"other",5),false).status()==Status.STALE_INPUT);
  check(pub.query(KEY,input,new Context(new Knowledge.Scope("rules1","world",scope.observer(),2),"obs",5),false).status()==Status.STALE_INPUT);
  check(pub.query(KEY,input,ctx,true).status()==Status.UNSUPPORTED&&calls.get()==before);
  var update=pub.beginUpdate();
  check(!pub.applicable(result,ctx)&&pub.query(KEY,input,ctx,false).status()==Status.UNAVAILABLE_UPDATING);
  fails(()->pub.publish(UUID.randomUUID(),snapshot,"rules1"));
  // Failed candidate construction cannot silently reactivate old results.
  fails(()->new Snapshot("test:host",List.of(first,first)));
  check(pub.updating());
  var replacement=new Snapshot("test:host",List.of(mod("test:replacement",Set.of(),tool(x->x+2))));
  pub.publish(update,replacement,"rules1");
  var fresh=pub.query(KEY,input,ctx,false);
  check(fresh.output().orElseThrow()==4&&!pub.applicable(result,ctx)&&pub.applicable(fresh,ctx));
  // In-flight query finishes after update; its old result must never become applicable.
  var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
  var slow=new Snapshot("test:host",List.of(mod("test:slow",Set.of(),tool(x->{
   entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("timeout");}
   catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return x;
  }))));
  pub.publish(pub.beginUpdate(),slow,"rules1");
  var pool=Executors.newSingleThreadExecutor();
  try{
   var pending=pool.submit(()->pub.query(KEY,input,ctx,false));
   check(entered.await(5,TimeUnit.SECONDS));
   pub.publish(pub.beginUpdate(),replacement,"rules2");release.countDown();
   var stale=pending.get(5,TimeUnit.SECONDS);
   check(stale.status()==Status.STALE_VERSION&&stale.output().isEmpty()&&!pub.applicable(stale,ctx));
   check(pub.query(KEY,input,ctx,false).status()==Status.STALE_INPUT);
  }finally{release.countDown();pool.shutdownNow();}
  var broken=new Snapshot("test:host",List.of(mod("test:broken",Set.of(),tool(x->{throw new IllegalStateException("fixture");}))));
  pub.publish(pub.beginUpdate(),broken,"rules1");
  check(pub.query(KEY,input,ctx,false).status()==Status.FAILED);
  Thread.currentThread().interrupt();
  try{check(pub.query(KEY,input,ctx,false).status()==Status.CANCELLED);}finally{Thread.interrupted();}
  System.out.println("L0ModuleRegistrySmoke OK: typed identities, conflicts/dependencies/cycles, scope, unsupported deadline, replacement, update race, errors");
 }
}
