package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** Synthetic host-effects fixture, not a Minecraft or TPS test.
 * Combine L0 rule evidence, L1 demand, L2 assignment/reservations, L3 scope, L4 typed observations. */
public final class SettlementLoopSmoke {
 public static void main(String[] args){
  for(int population:List.of(4,16)){
   var bread=new RuleCatalog.Recipe("native:bread",List.of(new RuleCatalog.Ingredient(Set.of("wheat"),3)),"bread",1,"table");
   var rules=new RecipeNeedAdvisor.Index(new RuleCatalog("fixture",List.of(bread)),new RuleCatalog("small",List.of()));
   assert rules.inputForEffect("wheat",Map.of("bread",5),11).orElseThrow()==9;
   var farmers=new FarmLedger<Integer>();int total=population*3;
   for(int p=0;p<total;p++){assert farmers.prepare(p,1,true)&&farmers.plant(p,2,true)&&farmers.observe(p,FarmLedger.Stage.MATURE,3);}
   var wh=new WarehouseLedger();UUID store=UUID.randomUUID();wh.observe(store,Map.of("wheat",total),4);
   var book=new SettlementCommitments();
   var goal=new Goal(Purpose.SUPPLY,"food",5,76,true,population,population*5);
   assert DelegationProfile.PRODUCTION.permits(goal)&&!DelegationProfile.EXPLORATION.permits(goal);
   var actors=new ArrayList<UUID>();var missions=new ArrayList<SettlementCommitments.Mission>();var tickets=new ArrayList<WarehouseLedger.Claim>();
   for(int i=0;i<population;i++){
    var actor=UUID.randomUUID();actors.add(actor);var mission=book.assign(actor,goal,4).orElseThrow();missions.add(mission);
    var plan=RecipeNeedAdvisor.plan(rules,Map.of(),List.of(new RecipeNeedAdvisor.Source("warehouse-wheat","wheat",3)),true,new RecipeNeedAdvisor.Root(goal.key(),"bread",1,76),600);
    assert plan.status()==RecipeNeedAdvisor.Status.FOUND&&plan.first().orElseThrow().mode()==RecipeNeedAdvisor.Mode.ACQUIRE;
    tickets.add(wh.reserve(store,"wheat",actor,mission.id(),3,4,100,600).orElseThrow());
    assert book.observe(actor,mission.id(),UUID.randomUUID(),true,0,"planned only / no food credit").isPresent();
    assert book.close(actor,mission.id(),SettlementCommitments.State.ACCEPTED,"not yet delivered").isEmpty();
   }
   assert wh.available(store,"wheat",4,600)==0&&book.remaining(goal)==population*5;
   assert book.assign(UUID.randomUUID(),goal,4).isEmpty();
   int remaining=total;
   for(int i=0;i<population;i++){
    var actor=actors.get(i);var mission=missions.get(i);
    assert wh.confirm(tickets.get(i),remaining,remaining-3,3,5);remaining-=3;
    assert book.observe(actor,mission.id(),UUID.randomUUID(),true,0,"wheat transferred, not nutrition").isPresent();
    assert book.observe(actor,mission.id(),UUID.randomUUID(),true,0,"bread crafted, not delivered").isPresent();
    assert book.observe(actor,mission.id(),UUID.randomUUID(),true,5,"actual bread delivery").orElseThrow().progress()==5;
    assert book.close(actor,mission.id(),SettlementCommitments.State.ACCEPTED,"delivered 5 nutrition").isPresent();
   }
   assert remaining==0&&book.history().size()==population;
   for(int p=0;p<total;p++){assert farmers.renew(p,6,true);assert farmers.observe(p,FarmLedger.Stage.MATURE,12);assert farmers.renew(p,13,true);}
   assert farmers.planted()==total&&farmers.get(0).orElseThrow().harvests()==2;
  }
  System.out.println("SettlementLoopSmoke OK — synthetic 4/16 group dependencies, quantity limits, two renewal cycles, confirmed nutrition delivery");
 }
}
