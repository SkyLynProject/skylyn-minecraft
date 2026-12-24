package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class TreeWorkEvidenceSmoke {
 public static void main(String[] args){
   var base=new Cell(0,64,0);var tree=new TreeWorkEvidence(base);
   var upper=base.offset(0,1,0);var leaf=upper.offset(1,0,0);
   assert !tree.observe(upper,TreeWorkEvidence.Observation.UNKNOWN);
   assert !tree.complete()&&!tree.topObserved();
   assert !tree.tryClearance(leaf,upper)&&!tree.tryInspection(leaf,upper);
   assert tree.observe(upper,TreeWorkEvidence.Observation.SAME_LOG);
   assert !tree.tryClearance(upper,upper);
   assert !tree.tryClearance(upper.offset(3,0,0),upper);
   assert tree.tryClearance(leaf,upper)&&!tree.tryClearance(leaf,upper);
   assert tree.removed(base)&&!tree.removed(base);
   assert tree.remaining().equals(Set.of(upper))&&!tree.complete();
   assert tree.removed(upper)&&!tree.complete();
   var next=upper.offset(0,1,0);
   assert tree.canInspect(next)&&!tree.canInspect(next.offset(0,1,0));
   assert tree.tryInspection(next.offset(1,0,0),next);
   assert tree.tryInspection(next.offset(-1,0,0),next);
   assert tree.tryInspection(next.offset(0,0,1),next);
   assert !tree.tryInspection(next.offset(0,0,-1),next);
   assert tree.observe(next,TreeWorkEvidence.Observation.NON_LOG)&&tree.complete();
   var tall=new TreeWorkEvidence(base);
   for(int i=1;i<8;i++)assert tall.observe(base.offset(0,i,0),TreeWorkEvidence.Observation.SAME_LOG);
   assert !tall.observe(base.offset(0,8,0),TreeWorkEvidence.Observation.SAME_LOG);
   for(int i=0;i<8;i++)assert tall.removed(base.offset(0,i,0));
   assert !tall.canInspect(tall.next())&&!tall.complete();
   var ledger=new WorkDirector.Ledger();var actor=UUID.randomUUID();
   var offer=new WorkDirector.Offer(WorkDirector.Kind.ACQUIRE,"log",10,1,true,true);
   var task=ledger.start(actor,offer,"tree",1).orElseThrow();
   assert ledger.reserveDrop(task,"wood")&&ledger.reserveDrop(task,"dirt");
   assert ledger.releaseDrop(task,"dirt")&&!ledger.ownsDrop(task,"dirt")&&ledger.ownsDrop(task,"wood");
   assert ledger.finish(task)&&ledger.free("wood");
   System.out.println("PASS: observed stem vs unknown, bounded obstacle/inspection, no lost wood drop claims");
 }
}
