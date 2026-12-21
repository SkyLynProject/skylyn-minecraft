package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.MissionIntent.*;
import static skylyn.minecraft.core.WorkDirector.Kind.*;
public final class MissionIntentSmoke {
 public static void main(String[] args){
   UUID mission=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID();
   var i=new MissionIntent(mission,new Constraint(Form.EXACT,"site",Set.of(ROAD),Set.of(Effect.TEMPORARY_TERRAIN)));
   assert i.observe("held",1,0,1);
   assert !i.observe("held",1,1,0);
   assert !i.permits(FACILITY,"wrong",Relation.TARGET,Set.of());
   assert i.permits(ACQUIRE,"tree",Relation.DEPENDENCY,Set.of());
   assert !i.permits(ACQUIRE,"tree",Relation.DEPENDENCY,Set.of(Effect.TEMPORARY_TERRAIN));
   assert !i.permits(ROAD,"site",Relation.TARGET,Set.of());
   assert !i.permits(PRODUCE,"anything",Relation.OTHER,Set.of());
   assert i.begin(a,ACQUIRE,"tree",Relation.DEPENDENCY);
   assert !i.begin(b,PRODUCE,"table",Relation.DEPENDENCY);
   assert !i.feedback(b,Feedback.OBSERVED,"late",2);
   assert i.feedback(a,Feedback.INTERRUPTED,"threat",2);
   assert i.state()==State.INTERRUPTED;
   assert !i.begin(a,ACQUIRE,"tree",Relation.DEPENDENCY);
   assert i.begin(b,PRODUCE,"table",Relation.DEPENDENCY);
   assert !i.feedback(a,Feedback.OBSERVED,"late",3);
   assert i.feedback(b,Feedback.OBSERVED,"actual effect",3);
   assert i.state()==State.READY;
   i.replaceConditions("recipe:",Map.of("log",1),Map.of("log",1),4);
   assert i.conditions().size()==2;
   i.replaceConditions("recipe:",Map.of("planks",4),Map.of("planks",2),5);
   assert i.conditions().stream().noneMatch(c->c.key().equals("recipe:log"));
   assert i.conditions().stream().anyMatch(c->c.key().equals("recipe:planks")&&c.missing()==2);
   i.replaceConditions("recipe:",Map.of(),Map.of(),4);
   assert i.conditions().size()==2;
   assert i.observe("held",1,1,6);
   assert i.state()==State.READY; // inventory is not placement or acceptance
   i.replaceConditions("recipe:",Map.of(),Map.of(),6);
   assert i.conditions().size()==1;
   assert i.observe("held",1,0,7); // actual loss reopens the condition
   i.blocked("no route",8);i.blocked("still blocked",9);
   assert i.blockedAt()==8;
   var c=UUID.randomUUID();assert i.begin(c,FACILITY,"site",Relation.TARGET);
   assert i.feedback(c,Feedback.UNKNOWN,"unknown native effect",10);
   assert !i.begin(UUID.randomUUID(),FACILITY,"site",Relation.TARGET);
   i.close(false,"revoked");assert i.state()==State.CLOSED;
   var open=new MissionIntent(UUID.randomUUID(),new Constraint(Form.OPEN,null,Set.of(ACQUIRE),Set.of()));
   assert open.permits(SCOUT,"any",Relation.TARGET,Set.of());
   assert !open.permits(ACQUIRE,"any",Relation.DEPENDENCY,Set.of());
   assert open.observe("mission_credit",2,2,1);
   assert open.state()==State.READY;
   open.close(true,"L2 acceptance");assert open.state()==State.SATISFIED;
   var facility=new FacilityIntent(UUID.randomUUID(),mission,new PlacementInteraction.Site("world",4,64,0));
   assert facility.intent().id().equals(facility.id());
   assert facility.observe(0)==FacilityIntent.Condition.ACQUIRE_ITEM;
   assert facility.observe(1)==FacilityIntent.Condition.REACH_AND_PLACE;
   assert !facility.permits(FacilityIntent.Action.DEPENDENCY);
   assert facility.observe(0)==FacilityIntent.Condition.ACQUIRE_ITEM;
   var plank=new RuleCatalog.Recipe("planks",List.of(new RuleCatalog.Ingredient(Set.of("log"),1)),"planks",4,"table");
   var table=new RuleCatalog.Recipe("table",List.of(new RuleCatalog.Ingredient(Set.of("planks"),4)),"table",1,"table");
   var catalog=new RuleCatalog("small",List.of(plank,table));
   var index=new RecipeNeedAdvisor.Index(new RuleCatalog("native",List.of(plank,table)),catalog);
   var root=new RecipeNeedAdvisor.Root("FACILITY:table","table",1,100);
   var sources=List.of(new RecipeNeedAdvisor.Source("tree","log",1));
   var advice=RecipeNeedAdvisor.plan(index,Map.of(),sources,false,root,1000);
   // The native index uses the actual recipe station semantics, not a scripted action list.
   assert advice.status()==RecipeNeedAdvisor.Status.FOUND:advice;
   var plan=new LocalProductionPlan(mission,advice,0);
   var before=Map.<String,Integer>of();
   var acquired=Map.of("log",1);var boards=Map.of("planks",4);var finished=Map.of("table",1);
   var step=plan.suffix().first().orElseThrow();
   assert !plan.advance(index,step,before,before,1);
   assert plan.advance(index,step,before,acquired,1);
   assert plan.advance(index,plan.suffix().first().orElseThrow(),acquired,boards,2);
   assert plan.advance(index,plan.suffix().first().orElseThrow(),boards,finished,3);
   assert plan.suffix().steps().isEmpty();
   assert facility.observe(1)==FacilityIntent.Condition.REACH_AND_PLACE;
   assert facility.intent().state()==State.READY;
   System.out.println("PASS: common intent constraints, actual conditions, exact lease, interruption, late effects and closure");
 }
}
