package skylyn.minecraft.core;
import java.util.*;
public class BatchClaimSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var claims=new ResourceClaims();var a=UUID.randomUUID();var b=UUID.randomUUID();
   var c=claims.acquire("overworld:1",a,UUID.randomUUID(),0,100).orElseThrow();
   check(claims.acquire("overworld:1",b,UUID.randomUUID(),1,100).isEmpty());
   var f=new FacilityBatch(8,99);f.loaded(true);f.observe(8,true,50);f.collected(7);check(f.state()==FacilityBatch.State.UNKNOWN);
   check(claims.release(c));var d=claims.acquire("overworld:1",b,UUID.randomUUID(),51,100).orElseThrow();check(!claims.release(c));check(claims.valid(d,52));
   var g=new FacilityBatch(1,99);g.loaded(true);g.cancel();g.observe(1,true,50);check(g.state()==FacilityBatch.State.CANCELLED);
   System.out.println("PASS: exclusive batch claim, stale release, partial transfer, cancellation");
 }
}
