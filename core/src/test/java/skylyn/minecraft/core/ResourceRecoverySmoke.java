package skylyn.minecraft.core;
import java.util.*;
public final class ResourceRecoverySmoke {
 public static void main(String[] args){
   var r=new ResourceRecovery();var a=UUID.randomUUID();var b=UUID.randomUUID();
   assert r.add(a,2)&&!r.add(a,99);
   assert r.pending().get(a)==2&&!r.shouldRecover(1,false)&&r.shouldRecover(2,false)&&!r.shouldRecover(2,true);
   r.closeSlice(1);assert r.recovered()==1&&r.allowance()==15&&r.pending().isEmpty();
   assert r.add(b,40)&&r.pending().get(b)==16&&r.shouldRecover(1,false);
   r.closeSlice(15);assert r.allowance()==0;
   boolean rejected=false;try{r.closeSlice(1);}catch(IllegalArgumentException e){rejected=true;}assert rejected;
   r.reset();assert r.recovered()==0&&r.allowance()==16;
   // A partially collected ground slice retains exact identities while
   // the same tree continues, without chasing them on every new cut.
   var oldDrop=UUID.randomUUID();var freshDrop=UUID.randomUUID();
   assert r.add(oldDrop,3);
   r.closeSliceExact(Map.of(oldDrop,1));r.deferPending();
   assert r.pending().get(oldDrop)==2&&r.freshPending().isEmpty();
   assert !r.shouldRecover(2,false);
   assert r.add(freshDrop,2)&&r.shouldRecover(2,false);
   assert r.freshPending().equals(Map.of(freshDrop,2));
   r.closeSliceExact(Map.of(freshDrop,2));
   assert r.pending().equals(Map.of(oldDrop,2));
   r.closeSliceExact(Map.of(oldDrop,2));assert r.recovered()==5;
   r.reset();
   // A zero-confirmed slice leaves the same pending identity intact for the post-return retry.
    var zero=new ResourceRecovery();var keep=UUID.randomUUID();
    assert zero.add(keep,1)&&zero.allowance()>0;zero.closeSliceExact(Map.of());
    assert zero.pending().equals(Map.of(keep,1))&&zero.recovered()==0;
    zero.closeSliceExact(Map.of(keep,1));assert zero.pending().isEmpty()&&zero.recovered()==1;
    var l=new WorkDirector.Ledger();
   var offer=new WorkDirector.Offer(WorkDirector.Kind.ACQUIRE,"tree",10,1,true,true);
   var other=new WorkDirector.Offer(WorkDirector.Kind.PICKUP,"drop",10,1,true,true);
   var t=l.start(a,offer,"block",0).orElseThrow();
   assert l.reserveDrop(t,"dimension:drop:x")&&l.ownsDrop(t,"dimension:drop:x");
   assert !l.free("dimension:drop:x")&&l.start(b,other,"dimension:drop:x",0).isEmpty();
   for(int i=0;i<7;i++)assert l.extend(t,"block"+i);
   assert l.reserveDrop(t,"dimension:drop:y");
   l.releaseDrops(t);assert l.free("dimension:drop:x")&&l.free("dimension:drop:y")&&!l.free("block");
   assert l.reserveDrop(t,"dimension:drop:z")&&l.finish(t)&&l.free("dimension:drop:z");
   assert !l.reserveDrop(t,"old")&&!l.ownsDrop(t,"dimension:drop:z");
   assert l.start(b,other,"dimension:drop:z",1).isPresent();
   System.out.println("PASS: slice budget, platform deferral, quantity caps, cross-task claims, release and stale identity");
 }
}
