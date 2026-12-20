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
