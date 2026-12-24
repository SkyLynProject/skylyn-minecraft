package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ReachAdvisorSmoke {
 public static void main(String[] args){
   var from=new Cell(0,64,0);var target=new Cell(4,64,0);
   var q=new ReachAdvisor.Query(from,target,1.6,3,Set.of(),List.of());
   assert ReachAdvisor.mechanisms().size()==6;
   assert ReachAdvisor.query("unknown",q).isEmpty();
   var exact=ReachAdvisor.query(ReachAdvisor.EXACT,q).orElseThrow();
   assert exact.size()==1&&exact.get(0).station().equals(target);
   assert exact.get(0).descriptor().produces().containsKey("exact_stand_candidate");
   var direct=ReachAdvisor.query(ReachAdvisor.DIRECT,q).orElseThrow();
   assert direct.stream().map(ReachAdvisor.Candidate::station).toList().equals(ApproachAdvisor.stations(from,target,1.6,3,Set.of()));
   assert direct.size()>1&&direct.stream().allMatch(c->c.requiredChecks().contains("actual_interaction_reach"));
   var a=from.offset(1,0,0);var b=from.offset(2,0,0);var worse=from.offset(-1,0,0);
   var evidence=new ReachAdvisor.Query(from,target,1.6,3,Set.of(),List.of(a,b,a,worse));
   assert ReachAdvisor.query(ReachAdvisor.HISTORY,evidence).orElseThrow().stream().map(ReachAdvisor.Candidate::station).toList().equals(List.of(a,b,worse));
   assert ReachAdvisor.query(ReachAdvisor.LOCAL,evidence).orElseThrow().stream().map(ReachAdvisor.Candidate::station).toList().equals(List.of(a,b));
   var placement=ReachAdvisor.query(ReachAdvisor.PLACEMENT,new ReachAdvisor.Query(target,target,1.6,3,Set.of(),List.of(target,b))).orElseThrow();
   assert placement.stream().noneMatch(c->c.station().equals(target)||c.station().equals(b)||c.station().equals(b.offset(0,-1,0)));
   assert placement.stream().allMatch(c->c.finalInteractionCandidate()&&c.requiredChecks().contains("body_clear_of_effect"));
   var elevated=target.offset(-2,4,0);
   var support=ReachAdvisor.query(ReachAdvisor.SUPPORT_BASE,new ReachAdvisor.Query(from,elevated,1.6,3,Set.of(),List.of())).orElseThrow();
   assert support.stream().allMatch(c->c.requiredChecks().contains("temporary_terrain_authority"));
   var plan=VerticalAccessAdvisor.plan(from,new Cell(2,69,0),1.6,3,5,5,c->true,c->true).orElseThrow();
   int n=plan.supports().size();assert n>0;
   var dirt=SupportMaterialAdvisor.DIRT;var cobble=SupportMaterialAdvisor.COBBLE;
   var both=SupportMaterialAdvisor.advise(Optional.of(plan),List.of(new SupportMaterialAdvisor.Stock(dirt,n+1,1,true),new SupportMaterialAdvisor.Stock(cobble,n+2,2,true),new SupportMaterialAdvisor.Stock("minecraft:oak_log",64,0,true)));
   assert both.status()==SupportMaterialAdvisor.Status.READY&&both.candidates().size()==2;
   var cheapest=both.candidates().stream().min(Comparator.comparingInt(SupportMaterialAdvisor.Candidate::preferenceCost)).orElseThrow();
   assert cheapest.item().equals(dirt)&&cheapest.debit()==n&&cheapest.cleanupBlocks()==n;
   assert cheapest.descriptor().consumes().equals(Map.of(dirt,n));
   var reserved=SupportMaterialAdvisor.advise(Optional.of(plan),List.of(new SupportMaterialAdvisor.Stock(dirt,n,n,true),new SupportMaterialAdvisor.Stock(cobble,64,0,false),new SupportMaterialAdvisor.Stock("minecraft:oak_planks",64,0,true)));
   assert reserved.status()==SupportMaterialAdvisor.Status.MATERIAL_SHORTAGE&&reserved.candidates().isEmpty()&&reserved.missing().get(dirt)==n;
   assert !SupportMaterialAdvisor.supported("minecraft:oak_log")&&!SupportMaterialAdvisor.supported("minecraft:oak_planks");
   var deficit=SupportMaterialAdvisor.advise(Optional.of(plan),List.of(new SupportMaterialAdvisor.Stock(dirt,1,3,true)));
   assert deficit.missing().get(dirt)==n+2;
   assert SupportMaterialAdvisor.advise(Optional.empty(),List.of()).status()==SupportMaterialAdvisor.Status.NO_GEOMETRIC_PLAN;
   System.out.println("PASS: registered bounded reach alternatives, explicit constraints, full cheap-material candidates, retention, recovery eligibility and shortage");
 }
}
