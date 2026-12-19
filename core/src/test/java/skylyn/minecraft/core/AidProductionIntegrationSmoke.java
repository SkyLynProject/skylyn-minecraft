package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class AidProductionIntegrationSmoke {
 public static void main(String[] args){
  for(int n:new int[]{4,16}){
   UUID owner=UUID.randomUUID(),actor=UUID.randomUUID(),warehouse=UUID.randomUUID();
   var req=new PlayerAidRequest(owner,"equipment","tool",1,200);
   var goal=PlayerAidAdvisor.goal(req);var m=new SettlementCommitments();var stocks=new WarehouseLedger();
   var mission=m.assign(actor,goal,0).orElseThrow();
   for(int i=1;i<n;i++)assert m.assign(UUID.randomUUID(),goal,0).isEmpty();
   stocks.observe(warehouse,Map.of("raw",10),0);
   int spendable=PlayerAidAdvisor.shared(stocks.available(warehouse,"raw",0,100),6,1,8);
   assert spendable==4;
   var ticket=stocks.reserve(warehouse,"raw",actor,mission.id(),spendable,0,100,100).orElseThrow();
   assert stocks.confirm(ticket,10,6,4,1);
   assert req.delivered()==0&&m.current(actor).orElseThrow().progress()==0;
   var heat=new HeatWork(actor,mission.id(),new HeatWork.Spec("heat#1","raw","coal","iron",1,10),1);
   assert !heat.due(2)&&req.delivered()==0;
   assert heat.inspect(actor,true,0,1,0,11)==HeatWork.State.READY&&heat.collect(actor,1,1);
   assert m.observe(actor,mission.id(),UUID.randomUUID(),true,0,"heat collected").orElseThrow().progress()==0;
   var rawRecipe=new RuleCatalog.Recipe("tool",List.of(new RuleCatalog.Ingredient(Set.of("iron"),1)),"tool",1,"table");
   var index=new Index(new RuleCatalog("n",List.of(rawRecipe)),new RuleCatalog("s",List.of(rawRecipe)));
   var stock=Map.of("iron",2,"tool",1);var floor=Map.of("iron",1,"tool",1);
   var plan=RecipeNeedAdvisor.plan(index,stock,List.of(),true,false,new Root(goal.key(),"tool",2,84),200,floor);
   assert plan.status()==Status.FOUND&&PlayerAidAdvisor.canConsume(stock,floor,Map.of("iron",1));
   assert m.observe(actor,mission.id(),UUID.randomUUID(),true,0,"craft observed").orElseThrow().progress()==0;
   assert req.delivered()==0; // output is ordinary actual stock, no delivery credit
   var claim=req.reserve(actor,"tool","equipment",1,12).orElseThrow();
   assert !req.confirm(claim,UUID.randomUUID(),1,1,12);
   assert req.confirm(claim,owner,1,1,12)&&req.state()==PlayerAidRequest.State.FULFILLED;
   var effect=UUID.randomUUID();
   assert m.observe(actor,mission.id(),effect,true,1,"AID_DELIVERED").orElseThrow().progress()==1;
   assert m.observe(actor,mission.id(),effect,true,1,"duplicate").isEmpty();
   assert m.close(actor,mission.id(),SettlementCommitments.State.ACCEPTED,"delivered").isPresent();
   var old=new PlayerAidRequest(owner,"equipment","tool",1,200);
   var oldGoal=PlayerAidAdvisor.goal(old);assert old.cancel(owner);
   var replacement=new PlayerAidRequest(owner,"equipment","tool",1,200);
   assert !old.open(13)&&!PlayerAidAdvisor.matches(oldGoal,replacement);
   assert !oldGoal.key().equals(PlayerAidAdvisor.goal(replacement).key());
   assert stocks.available(warehouse,"raw",13,100)==6;
  }
  System.out.println("AidProductionIntegrationSmoke OK");
 }
}
