package skylyn.minecraft.core;
import java.util.*;
public final class ResourceRecoveryExactSmoke {
 public static void main(String[] args){
  var r=new ResourceRecovery();var a=UUID.randomUUID();var b=UUID.randomUUID();
  assert r.add(a,3)&&r.add(b,2);
  var p=new CapabilityProcess(UUID.randomUUID(),"skylyn:pickup","minecraft:oak_log",1);
  assert p.transfer(2,a,1)&&p.transfer(3,a,1)&&p.transfer(4,b,1);
  assert p.finish(5,CapabilityProcess.State.OBSERVED,3,"PARTIAL_CONFIRMED");
  assert !p.transfer(6,a,1)&&p.transferQuantities().equals(Map.of(a,2,b,1));
  r.closeSliceExact(p.transferQuantities());
  assert r.recovered()==3&&r.pending().equals(Map.of(a,1,b,1));
  try{r.closeSliceExact(Map.of(a,2));throw new AssertionError();}catch(IllegalArgumentException expected){}
  assert r.recovered()==3&&r.pending().size()==2;
  r.closeSliceExact(Map.of(a,1));assert r.recovered()==4&&r.pending().equals(Map.of(b,1));
  assert !r.add(a,2);r.discardPending();assert r.pending().isEmpty()&&!r.add(b,2);
  r.reset();assert r.recovered()==0&&r.add(a,1);
  System.out.println("ResourceRecoveryExactSmoke OK: exact source receipts, partial retained, replay and over-credit rejected");
 }
}
