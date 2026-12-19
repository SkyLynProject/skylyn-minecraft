package skylyn.minecraft.core;
import java.util.*;
public final class WorkDirectorSmoke {
 public static void main(String[] args){
   var scout=new WorkDirector.Offer(WorkDirector.Kind.SCOUT,"frontier",8,0,true,true);
   var food=new WorkDirector.Offer(WorkDirector.Kind.EAT,"food",100,0,true,true);
   var unknown=new WorkDirector.Offer(WorkDirector.Kind.ACQUIRE,"hidden",1000,0,false,true);
   var denied=new WorkDirector.Offer(WorkDirector.Kind.ROAD,"player-house",1000,0,true,false);
   assert WorkDirector.choose(List.of(food,scout,unknown,denied),Set.of()).orElseThrow().offer()==food;
   assert WorkDirector.choose(List.of(food,scout,unknown,denied),Set.of(food.identity())).orElseThrow().offer()==scout;
   var ledger=new WorkDirector.Ledger();var a=UUID.randomUUID();var b=UUID.randomUUID();
   var t=ledger.start(a,scout,"cell",0).orElseThrow();
   assert ledger.start(a,food,null,1).isEmpty();
   assert ledger.start(b,scout,"cell",1).isEmpty();
   assert ledger.finish(t);assert !ledger.finish(t);assert ledger.start(b,scout,"cell",2).isPresent();
   var list=InfrastructureAdvisor.evaluate(List.of(new InfrastructureAdvisor.Cell("road",4,true,false,false,true,false,0,false),new InfrastructureAdvisor.Cell("torch",0,true,false,false,false,true,2,true),new InfrastructureAdvisor.Cell("protected",9,true,true,false,true,true,0,true)));
   assert list.size()==2;
   assert InfrastructureAdvisor.surplus(32,12,8)==8;
   assert InfrastructureAdvisor.surplus(5,12,8)==0;
   System.out.println("WorkDirectorSmoke OK");
 }
}
