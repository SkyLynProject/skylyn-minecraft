package skylyn.minecraft.core;
import static skylyn.minecraft.core.SettlementPolicy.Purpose.*;
import static skylyn.minecraft.core.IdleWorkAdvisor.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class S01LocalSolvingSmoke {
 public static void main(String[] args){
   // Feasible continuation without first action does not form a bid.
   assert CollectiveWorkAdvisor.admittedReadiness(0,true,true,true,true)==-1;
   assert CollectiveWorkAdvisor.admittedReadiness(1,false,false,false,false)==1;
   assert CollectiveWorkAdvisor.admittedReadiness(1,false,false,false,true)==2;
   assert CollectiveWorkAdvisor.admittedReadiness(1,false,false,true,false)==2;
   assert CollectiveWorkAdvisor.admittedReadiness(1,false,true,true,false)==3;
   // A real but generic transfer is not better by itself than blocked production.
   assert !replacementWorth(DELIVER,true,false,false,false,false,false);
   assert !replacementWorth(DELIVER,false,true,false,false,true,false);
   assert replacementWorth(DELIVER,true,false,false,false,true,true);
   assert replacementWorth(SUPPLY,true,false,false,false,false,true);
   assert !replacementWorth(SURVEY,false,false,false,false,false,false);
   assert replacementWorth(SURVEY,false,false,false,true,false,false);
   assert !replacementWorth(SURVEY,false,false,false,true,false,true);
   assert replacementWorth(SUPPLY,false,true,false,false,false,false);
   assert replacementWorth(INFRASTRUCTURE,false,false,true,false,false,true);
   assert reconcile(3,90,false,false,true,true)==Action.WAIT;
   assert reconcile(3,90,true,false,false,true)==Action.WAIT;
   assert reconcile(3,250,false,false,false,false)==Action.KEEP;
   // Nearby mineral across terrain: distinct known observation pose,
   // not just geometric source proximity. Scope and freshness still apply.
   var origin=new Cell(0,64,0);var ore=new Cell(3,63,0);var observer=new Cell(3,64,4);
   var hints=new ExpeditionHints();hints.observe(ore,observer,"minerals",100);
   assert hints.remote(origin,"minerals",101,c->true).isEmpty();
   assert hints.approachable(origin,"minerals",101,c->true).size()==1;
   assert hints.approachable(observer,"minerals",101,c->true).isEmpty();
   assert hints.approachable(origin,"minerals",101,c->c.z()<4).isEmpty();
   assert hints.approachable(origin,"minerals",2501,c->true).isEmpty();
   assert ExpeditionHints.observerProgress(origin,new Cell(0,64,3),hints.at(ore,101).orElseThrow());
   hints.invalidate(ore);
   assert hints.approachable(origin,"minerals",102,c->true).isEmpty();
   System.out.println("PASS: admitted first step, valuable substitution, bounded pending work, nearby observation pose");
 }
}
