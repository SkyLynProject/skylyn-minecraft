package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ResourceProcessAdvisorSmoke {
 public static void main(String[] args){
  var a=new Cell(0,0,0);var b=a.offset(0,1,0);var c=a.offset(1,0,0);var d=a.offset(0,2,0);
  var p=new ResourceProcessAdvisor(a,"log",3);
  assert p.candidates().isEmpty()&&!p.observedRemoval(a)&&!p.attempt(b);
  assert p.attempt(a)&&p.observedRemoval(a)&&!p.observedRemoval(a);
  assert p.candidates().contains(b)&&p.candidates().contains(c);
  assert p.attempt(b)&&p.observedRemoval(b);
  assert p.candidates().contains(c)&&p.candidates().contains(d)&&!p.candidates().contains(b);
  assert !p.attempt(a.offset(3,0,0))&&!p.attempt(a.offset(0,5,0));
  assert p.attempt(c)&&p.observedRemoval(c)&&p.candidates().isEmpty()&&p.removedCount()==3;
  var ledger=new WorkDirector.Ledger();var actor=UUID.randomUUID();var other=UUID.randomUUID();
  var offer=new WorkDirector.Offer(WorkDirector.Kind.ACQUIRE,"log",1,0,true,true);
  var task=ledger.start(actor,offer,"initial",0).orElseThrow();
  assert ledger.extend(task,"extra")&&!ledger.releaseExtra(task,"initial");
  assert ledger.releaseExtra(task,"extra")&&ledger.start(other,offer,"extra",1).isPresent();
  assert ledger.finish(task)&&!ledger.free("extra");
  var up=VerticalAccessAdvisor.plan(a.offset(0,3,0),a.offset(1,8,0),1.6,3,2,2,q->true,q->true).orElseThrow();
  assert up.supports().size()==2;
  assert VerticalAccessAdvisor.plan(a.offset(0,3,0),a.offset(1,8,0),1.6,3,1,2,q->true,q->true).isEmpty();
  System.out.println("PASS: observed removal frontier, retained branches, bounded targets, extra claim release, vertical extension budget");
 }
}
