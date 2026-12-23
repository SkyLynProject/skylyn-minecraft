package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class ProductionContinuitySmoke {
 static RuleCatalog.Ingredient in(String k,int n){return new RuleCatalog.Ingredient(Set.of(k),n);}
 public static void main(String[] args){
   var pick=new RuleCatalog.Recipe("native:pick",List.of(in("ingot",3),in("stick",2)),"pick",1,"table");
   var furnace=new RuleCatalog.Recipe("native:furnace",List.of(in("stone",8)),"furnace",1,"table");
   var heat=new RuleCatalog.Recipe("native:cook#3",List.of(in("ore",3),in("fuel",1)),"ingot",3,"furnace");
   var index=new Index(new RuleCatalog("r",List.of(pick,furnace)),new RuleCatalog("small",List.of()),List.of(heat));
   var root=new Root("EQUIP:deep_pick","pick",1,80);
   var stock=Map.of("ore",3,"fuel",1,"stick",2);
   var advice=plan(index,stock,List.of(),true,true,root,3000);
   assert advice.status()==Status.FOUND&&advice.steps().size()==2:advice;
   var step=advice.first().orElseThrow();
   var actor=UUID.randomUUID();var mission=UUID.randomUUID();
   var spec=new HeatWork.Spec("native:cook#3","ore","fuel","ingot",3,200);
   var work=new HeatWork(actor,mission,spec,100);
   var local=new LocalProductionPlan(mission,advice,100);
   var debited=Map.of("stick",2);
   assert !local.heatLoaded(index,step,work,stock,stock,100);
   assert local.heatLoaded(index,step,work,stock,debited,100);
   assert local.waitingHeat(work.id())&&local.suffix().steps().size()==2&&local.keep("stick",2)==2;
   assert local.live(mission,700);
   assert local.continuation(index,debited,List.of(),true,true,300).isEmpty();
   assert !work.mayInspect(actor,mission,699);
   assert work.mayInspect(actor,mission,700);
   assert !work.mayInspect(UUID.randomUUID(),mission,700)&&!work.mayInspect(actor,UUID.randomUUID(),700);
   assert !local.heatCollected(index,work,Map.of("ingot",3,"stick",2),700);
   assert work.inspect(actor,true,1,2,0,700)==HeatWork.State.WAITING;
   assert !work.mayInspect(actor,mission,779)&&work.mayInspect(actor,mission,780);
   assert work.inspect(actor,true,0,3,0,780)==HeatWork.State.READY;
   assert work.collect(actor,3,3);
   var other=new HeatWork(actor,mission,spec,0);other.inspect(actor,true,0,3,0,600);assert other.collect(actor,3,3);
   var collected=Map.of("ingot",3,"stick",2);
   assert !local.heatCollected(index,other,collected,780);
   assert !local.heatCollected(index,work,Map.of("ingot",2,"stick",2),780);
   assert local.heatCollected(index,work,collected,780);
   assert !local.heatCollected(index,work,collected,780);
   assert !work.mayInspect(actor,mission,780);
   assert local.suffix().steps().size()==1&&local.keep("ingot",3)==3;
   var remaining=local.continuation(index,collected,List.of(),true,true,781).orElseThrow();
   assert remaining.first().orElseThrow().item().equals("pick");
   assert local.advance(index,remaining.first().orElseThrow(),collected,Map.of("pick",1),782);
   assert local.suffix().steps().isEmpty();
   assert index.inputs("furnace").equals(Set.of("stone"));
   assert index.inputs("ingot").containsAll(Set.of("ore","fuel"));
   assert index.dependencyHints("pick",1,Set.of("ore","fuel"),false,false).isEmpty();
   var missing=plan(index,stock,List.of(),true,false,root,3000);
   assert missing.status()==Status.NO_PLAN&&missing.missing().contains("station:furnace");
   System.out.println("PASS: first due inspection, actual input debit, bound native output receipt, no duplicate collection, next craft and station-gated relevance");
 }
}
