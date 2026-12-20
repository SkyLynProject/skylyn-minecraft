package skylyn.minecraft.core;
import static skylyn.minecraft.core.CultivationSupplyAdvisor.*;
public final class CultivationSupplyAdvisorSmoke {
 public static void main(String[] args){
  assert target(16,0)==16&&target(16,16)==4&&target(0,0)==0;
  assert retention(16,0,true,false,true)==4;
  assert retention(16,0,false,true,true)==1;
  assert retention(16,0,false,false,false)==1;
  assert retention(16,0,false,false,true)==0;
  assert gather(0,1,0,16,0,false,false);
  assert !gather(1,1,0,16,0,true,true);
  assert !gather(0,1,2,16,0,true,true);
  assert !gather(0,16,0,16,0,false,false);
  assert gather(0,16,0,16,0,true,true);
  assert gather(0,16,0,16,0,true,false);
  assert !gather(0,0,0,0,0,true,true);
  assert gatherLocal(0,16,8,16,0,true,false);
  assert !gatherLocal(0,16,8,16,0,true,true);
  assert !gatherLocal(0,16,8,16,0,false,false);
  assert gatherLocal(0,1,0,16,0,false,false);
  assert !gatherLocal(1,16,0,16,0,true,false);
  assert readiness(true,false,false,false)==3;
  assert readiness(false,true,true,true)==2;
  assert readiness(false,true,false,true)==1;
  assert readiness(false,false,false,true)==0;
  System.out.println("PASS: shared seed budget, bounded retention, readiness, no redundant gathering when supply exists");
 }
}
