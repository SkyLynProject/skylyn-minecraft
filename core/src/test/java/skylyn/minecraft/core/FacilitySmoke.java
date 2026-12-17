package skylyn.minecraft.core;
public class FacilitySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var f=new FacilityBatch(3,1000);f.loaded(true);f.observe(2,true,100);check(f.state()==FacilityBatch.State.WAIT_OUTPUT);f.observe(3,true,200);check(f.state()==FacilityBatch.State.READY);f.collected(3);check(f.state()==FacilityBatch.State.COMPLETE);
   var g=new FacilityBatch(3,100);g.loaded(true);g.observe(3,false,10);check(g.state()==FacilityBatch.State.UNKNOWN);
   var h=new FacilityBatch(3,100);h.loaded(true);h.observe(4,true,10);check(h.state()==FacilityBatch.State.UNKNOWN);
   System.out.println("PASS: batch output acceptance, identity invalidation, unexpected output");
 }
}
