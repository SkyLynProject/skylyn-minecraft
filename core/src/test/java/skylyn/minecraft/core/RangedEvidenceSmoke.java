package skylyn.minecraft.core;
import java.util.*;
public final class RangedEvidenceSmoke {
 public static void main(String[] args){
  var projectile=UUID.randomUUID();var actor=UUID.randomUUID();var target=UUID.randomUUID();
  var shot=new RangedEvidence(projectile,target,actor,40);
  assert !shot.launched(0,true)&&!shot.launched(1,false);
  assert !shot.damage(projectile,target,actor,2,true,3);
  assert shot.launched(1,true)&&!shot.launched(1,true);
  assert !shot.permits(projectile,target,actor,41,true);
  assert !shot.permits(projectile,target,actor,10,false);
  assert !shot.permits(UUID.randomUUID(),target,actor,10,true);
  assert !shot.permits(projectile,UUID.randomUUID(),actor,10,true);
  assert !shot.permits(projectile,target,UUID.randomUUID(),10,true);
  assert !shot.damage(projectile,target,actor,10,true,0);
  assert !shot.damage(projectile,target,actor,10,true,Float.NaN);
  assert shot.damage(projectile,target,actor,10,true,3.5f);
  assert !shot.damage(projectile,target,actor,11,true,3.5f);
  shot.end(true);assert shot.state()==RangedEvidence.State.DAMAGE_OBSERVED&&shot.damage()==3.5f;
  var miss=new RangedEvidence(projectile,target,actor,40);assert miss.launched(1,true);miss.end(false);
  assert miss.state()==RangedEvidence.State.NO_CONFIRMED_DAMAGE&&!miss.permits(projectile,target,actor,20,true);
  var cancelled=new RangedEvidence(projectile,target,actor,40);assert cancelled.launched(1,true);cancelled.end(true);
  assert cancelled.state()==RangedEvidence.State.CANCELLED;
  System.out.println("PASS: actual launch debit, identity/authority/deadline, exact damage receipt, miss/cancellation");
 }
}
