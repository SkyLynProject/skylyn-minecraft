package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

/** Current observed stock can shorten a preparation intent, never credit an execution. */
public final class HeldPlanContinuityTest {
 private static final String RAW="fixture:raw", OTHER="fixture:other", PRODUCT="fixture:product", INTER="fixture:intermediate";
 private static final String REV="native-rev";
 private static final UUID M=new UUID(0,8);
 static RuleCatalog.Ingredient in(String item,int count){return new RuleCatalog.Ingredient(Set.of(item),count);}
 static Index index(String revision,RuleCatalog.Recipe... recipes){return new Index(new RuleCatalog(revision,List.of(recipes)),new RuleCatalog(revision,List.of()));}
 static Step acquire(String item,int qty,String source){return new Step(Mode.ACQUIRE,item,qty,source,false);}
 static Step craft(String item,int qty,String ref,String... inputs){return new Step(Mode.CRAFT,item,qty,ref,true,List.of(inputs));}
 static Advice advice(Root root,Status status,Step... steps){return new Advice(REV,root,status,List.of(steps),Set.of(),0,Map.of());}
 static Source src(String id,String item,int qty){return new Source(id,item,qty);}
 static int count(List<Step> steps,String item){return steps.stream().filter(s->s.mode()==Mode.ACQUIRE&&s.item().equals(item)).mapToInt(Step::quantity).sum();}
 public static void main(String[] args){
  var recipe=new RuleCatalog.Recipe("fixture:recipe",List.of(in(RAW,3),in(OTHER,2)),PRODUCT,1,"table");
  var ix=index(REV,recipe);var root=new Root("FACILITY:fixture",PRODUCT,1,40);
  var end=craft(PRODUCT,1,recipe.id(),RAW,OTHER);
  var initial=advice(root,Status.FOUND,acquire(RAW,2,"old_a"),acquire(OTHER,2,"old_b"),acquire(RAW,1,"old_c"),end);
  assert revalidate(ix,initial,Map.of(),List.of(src("old_a",RAW,2),src("old_b",OTHER,2),src("old_c",RAW,1)),true,false).isPresent();
  var held=Map.of(RAW,2,OTHER,2);
  var plan=new LocalProductionPlan(M,initial,0);
  // This stock was observed at the next decision, without crediting the old
  // interrupted native action or inventing a receipt. Only one unit remains.
  var repaired=plan.continuation(ix,held,List.of(src("new",RAW,1)),true,false,30).orElseThrow();
  assert repaired.status()==Status.FOUND&&repaired.root().equals(root);
  assert repaired.steps().equals(List.of(acquire(RAW,1,"new"),end));
  assert plan.keep(RAW,2)==2&&plan.keep(OTHER,2)==2;
  assert !plan.advance(ix,initial.first().orElseThrow(),Map.of(),held,31);
  assert !plan.advance(ix,repaired.first().orElseThrow(),held,held,31);
  assert plan.advance(ix,repaired.first().orElseThrow(),held,Map.of(RAW,3,OTHER,2),31);
  assert plan.suffix().steps().equals(List.of(end));
  assert !plan.advance(ix,end,Map.of(RAW,3,OTHER,2),Map.of(RAW,3,OTHER,2,PRODUCT,1),32);
  assert plan.advance(ix,end,Map.of(RAW,3,OTHER,2),Map.of(PRODUCT,1),32);
  // No source at all is needed once all inputs are currently held. Station
  // loss remains a hard gate; a blocked rebase does not extend expiration.
  var full=new LocalProductionPlan(M,initial,0);var all=Map.of(RAW,3,OTHER,2);
  assert full.continuation(ix,all,List.of(),false,false,199).isEmpty();
  assert full.suffix().steps().equals(List.of(end))&&full.keep(RAW,3)==3&&full.keep(OTHER,2)==2;
  assert full.live(M,200)&&!full.live(M,201);
  assert full.continuation(ix,all,List.of(),true,false,201).isEmpty();
  var resumed=new LocalProductionPlan(M,initial,0);
  assert resumed.continuation(ix,all,List.of(),true,false,100).orElseThrow().steps().equals(List.of(end));
  assert resumed.live(M,300);
  // Missing an unrelated prerequisite cannot be mistaken for full readiness.
  var loss=advice(root,Status.FOUND,acquire(RAW,3,"old"),end);
  assert reconcileHeld(ix,loss,Map.of(RAW,3,OTHER,1)).isEmpty();
  var partial=advice(root,Status.PARTIAL,acquire(RAW,3,"old"));
  assert reconcileHeld(ix,partial,Map.of(RAW,3)).isEmpty();
  assert reconcileHeld(index("new",recipe),initial,all).isEmpty();
  assert reconcileHeld(ix,initial,Map.of(RAW,-1,OTHER,2)).isEmpty();
  assert new LocalProductionPlan(M,initial,0).continuation(index("new",recipe),all,List.of(),true,false,1).isEmpty();
  // Count baseline stock only once. A plan that already assumed a held unit
  // must not repeatedly shrink its two-unit acquisition using the same unit.
  var assumed=advice(root,Status.FOUND,acquire(RAW,2,"old"),end);
  assert reconcileHeld(ix,assumed,Map.of(RAW,1,OTHER,2)).isEmpty();
  var reduced=reconcileHeld(ix,assumed,Map.of(RAW,2,OTHER,2)).orElseThrow();
  assert reduced.steps().equals(List.of(acquire(RAW,1,"old"),end));
  assert reconcileHeld(ix,reduced,Map.of(RAW,2,OTHER,2)).isEmpty();
  // Intentional surplus in an old leading prefix remains unchanged.
  var surplus=advice(root,Status.FOUND,acquire(RAW,4,"old"),end);
  assert reconcileHeld(ix,surplus,Map.of(RAW,3,OTHER,2)).isEmpty();
  // A later acquisition stays after its original production boundary.
  var r1=new RuleCatalog.Recipe("fixture:inter",List.of(in(RAW,1)),INTER,1,"table");
  var r2=new RuleCatalog.Recipe("fixture:finish",List.of(in(INTER,1),in(RAW,2)),PRODUCT,1,"table");
  var ix2=index(REV,r1,r2);var make=craft(INTER,1,r1.id(),RAW);var finish=craft(PRODUCT,1,r2.id(),INTER,RAW);
  var chain=advice(root,Status.FOUND,acquire(RAW,1,"early"),make,acquire(RAW,2,"later"),finish);
  var p2=new LocalProductionPlan(M,chain,0);
  var tail=p2.continuation(ix2,Map.of(RAW,3),List.of(src("later",RAW,2)),true,false,1).orElseThrow();
  assert tail.steps().equals(chain.steps().subList(1,chain.steps().size()));
  assert p2.advance(ix2,make,Map.of(RAW,3),Map.of(RAW,2,INTER,1),2);
  // The later acquisition can now be reconciled using fresh stock at its boundary.
  assert p2.continuation(ix2,Map.of(RAW,2,INTER,1),List.of(),true,false,3).orElseThrow().steps().equals(List.of(finish));
  // Same item consumed and produced: reverse requirements must include the
  // physical debit even when a recipe increases the total.
  var grow=new RuleCatalog.Recipe("fixture:grow",List.of(in(RAW,2)),RAW,3,"table");
  var ix3=index(REV,grow);var self=new Root("SUPPLY:fixture",RAW,4,1);
  var seed=advice(self,Status.FOUND,acquire(RAW,3,"old"),craft(RAW,3,grow.id(),RAW));
  var one=reconcileHeld(ix3,seed,Map.of(RAW,1)).orElseThrow();
  assert one.steps().get(0).quantity()==2;
  assert revalidate(ix3,one,Map.of(RAW,1),List.of(src("old",RAW,2)),true,false).isPresent();
  // Direct stock demand already satisfied: no empty executable offer and no
  // new lifetime, even though the old source is gone.
  var direct=advice(new Root("SUPPLY:fixture",RAW,3,1),Status.FOUND,acquire(RAW,3,"old"));
  var done=new LocalProductionPlan(M,direct,0);
  assert done.continuation(ix,Map.of(RAW,3),List.of(),true,false,199).isEmpty();
  assert done.suffix().steps().isEmpty()&&done.suffix().status()==Status.ALREADY&&!done.live(M,201);
  // A detached older positive result must not recreate obsolete work once
  // the stock target is already satisfied, even if its inputs/sources exist.
  var met=Map.of(RAW,3,OTHER,2,PRODUCT,1);
  var oldCraft=advice(root,Status.FOUND,end);
  assert revalidate(ix,oldCraft,met,List.of(),true,false).isEmpty();
  assert revalidate(ix,partial,met,List.of(src("old",RAW,3)),true,false).isEmpty();
  var obsolete=new LocalProductionPlan(M,oldCraft,0);
  assert obsolete.continuation(ix,met,List.of(),true,false,199).isEmpty();
  assert obsolete.suffix().status()==Status.ALREADY&&obsolete.suffix().steps().isEmpty()&&!obsolete.live(M,201);
  // Priority changes do not change demand or expiry; quantity/goal/item do.
  var priority=new Root(root.goal(),root.item(),root.count(),99);
  var changedQty=new Root(root.goal(),root.item(),2,100);
  assert !root.equals(priority)&&root.sameDemand(priority)&&!root.sameDemand(changedQty);
  var p3=new LocalProductionPlan(M,initial,0);
  assert ProductionContinuity.currentRoot(List.of(changedQty,root,priority),root).orElseThrow().equals(priority);
  assert !p3.rebindRoot(UUID.randomUUID(),priority,1)&&!p3.rebindRoot(M,changedQty,1);
  assert !p3.rebindRoot(M,new Root("other",root.item(),1,99),1);
  assert !p3.rebindRoot(M,new Root(root.goal(),"other",1,99),1);
  assert p3.rebindRoot(M,priority,199)&&p3.suffix().root().equals(priority)&&p3.suffix().steps().equals(initial.steps());
  assert !p3.live(M,201)&&!p3.rebindRoot(M,root,201);
  assert ProductionContinuity.currentRoot(List.of(changedQty),root).isEmpty();
  // Paid heat is an in-flight native obligation, not an obsolete unstarted
  // proposal even if a different action later puts the target in inventory.
  var heat=new RuleCatalog.Recipe("fixture:heat",List.of(in(RAW,1),in(OTHER,1)),PRODUCT,1,"furnace");
  var heatIndex=new Index(new RuleCatalog(REV,List.of()),new RuleCatalog(REV,List.of()),List.of(heat));
  var heatStep=new Step(Mode.SMELT,PRODUCT,1,heat.id(),false,List.of(RAW,OTHER));
  var paid=new LocalProductionPlan(M,advice(root,Status.FOUND,heatStep),0);
  var actor=UUID.randomUUID();
  var work=new HeatWork(actor,M,new HeatWork.Spec(heat.id(),RAW,OTHER,PRODUCT,1,20),0);
  assert paid.heatLoaded(heatIndex,heatStep,work,Map.of(RAW,1,OTHER,1),Map.of(),1);
  assert paid.continuation(heatIndex,Map.of(PRODUCT,1),List.of(),true,true,10).isEmpty();
  assert paid.waitingHeat(work.id())&&paid.suffix().steps().equals(List.of(heatStep))&&work.state()==HeatWork.State.WAITING;
  assert work.inspect(actor,true,0,1,0,20)==HeatWork.State.READY&&work.collect(actor,1,1);
  assert paid.heatCollected(heatIndex,work,Map.of(PRODUCT,2),20)&&!paid.waitingHeat(work.id());
  System.out.println("PASS: held-stock rebase, multiple inputs, source/recipe/station fences, exact receipts, expiry, later steps, unchanged demand priority");
 }
}
