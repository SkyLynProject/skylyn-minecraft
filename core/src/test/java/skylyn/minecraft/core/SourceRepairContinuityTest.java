package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

/** Source changes may split an acquisition, but cannot invent stock, progress or executable tail. */
public final class SourceRepairContinuityTest {
 private static final String RAW="fixture:material",PRODUCT="fixture:product";
 private static final UUID M=new UUID(0,1);
 static Index index(String revision){
  var recipe=new RuleCatalog.Recipe("fixture:rule",List.of(new RuleCatalog.Ingredient(Set.of(RAW),3)),PRODUCT,1,"table");
  return new Index(new RuleCatalog(revision,List.of(recipe)),new RuleCatalog(revision,List.of()));
 }
 static Source src(String id,int qty){return new Source(id,RAW,qty);}
 static Map<String,Integer> held(int qty){return qty==0?Map.of():Map.of(RAW,qty);}
 static int acquisition(List<Step> steps){return steps.stream().filter(s->s.mode()==Mode.ACQUIRE).mapToInt(Step::quantity).sum();}
 static void assertBounded(Advice a,List<Source> sources){
  var left=new HashMap<String,Source>();for(var source:sources)left.put(source.id(),source);
  for(var step:a.steps())if(step.mode()==Mode.ACQUIRE){
   var s=left.remove(step.reference());
   assert s!=null&&s.item().equals(step.item())&&s.count()>=step.quantity():"oversubscribed "+step;
   if(s.count()>step.quantity())left.put(s.id(),new Source(s.id(),s.item(),s.count()-step.quantity()));
  }
 }
 public static void main(String[] args){
  var ix=index("rev");
  var root=new Root("FACILITY:fixture",PRODUCT,1,80);
  var initial=plan(ix,Map.of(),List.of(src("original",3)),true,root,1000);
  assert initial.status()==Status.FOUND&&initial.steps().size()==2&&initial.first().orElseThrow().quantity()==3;
  var fragments=List.of(src("near_one",1),src("near_two",2));
  var repaired=repairSources(ix,initial,Map.of(),fragments,true,false);
  assert repaired.isPresent():"available aggregate stock must repair the old acquisition";
  var a=repaired.orElseThrow();
  assert a.status()==Status.FOUND&&a.root().equals(root)&&a.steps().size()==3;
  assert acquisition(a.steps())==3&&a.steps().get(2).equals(initial.steps().get(1));
  assertBounded(a,fragments);
  assert revalidate(ix,a,Map.of(),fragments,true,false).isPresent();
  assert !repairSources(ix,initial,Map.of(),fragments,false,false).isPresent();
  // Existing full original source takes priority; an equivalent full source
  // is preferred over smaller fragments when the original has disappeared.
  var full=repairSources(ix,initial,Map.of(),List.of(src("other",3),src("original",3)),true,false).orElseThrow();
  assert full.first().orElseThrow().reference().equals("original")&&full.steps().size()==2;
  full=repairSources(ix,initial,Map.of(),List.of(src("some",1),src("full",3)),true,false).orElseThrow();
  assert full.first().orElseThrow().reference().equals("full")&&full.steps().size()==2;
  // A greedy whole-source allocation used to fail: 2+3 planned, only 3 and 2 visible.
  var supply=new Root("SUPPLY:fixture",RAW,5,80);
  var twoSteps=new Advice("rev",supply,Status.FOUND,List.of(
      new Step(Mode.ACQUIRE,RAW,2,"old_two",false),
      new Step(Mode.ACQUIRE,RAW,3,"old_three",false)),Set.of(),0,Map.of());
  var swapped=List.of(src("three",3),src("two",2));
  var fixed=repairSources(ix,twoSteps,Map.of(),swapped,false,false).orElseThrow();
  assert acquisition(fixed.steps())==5&&fixed.status()==Status.FOUND;
  assertBounded(fixed,swapped);
  assert repairSources(ix,twoSteps,Map.of(),List.of(src("three",3),src("one",1)),false,false).isEmpty();
  assert repairSources(ix,initial,Map.of(),List.of(src("dup",2),src("dup",2)),true,false).isEmpty();
  assert repairSources(ix,initial,Map.of(),List.of(new Source("wrong","fixture:other",3)),true,false).isEmpty();
  assert repairSources(index("new"),initial,Map.of(),fragments,true,false).isEmpty();
  // A shorter source can be used as a PARTIAL first step even if the rest
  // cannot yet be proven. The plan itself must retain the exact residual and recipe.
  var p=new LocalProductionPlan(M,initial,0);
  var first=p.continuation(ix,Map.of(),List.of(src("one",1)),false,false,1).orElseThrow();
  assert first.status()==Status.PARTIAL&&first.steps().size()==1&&first.first().orElseThrow().quantity()==1;
  assert p.continues(first)&&p.suffix().steps().size()==3&&acquisition(p.suffix().steps())==3;
  assert p.suffix().steps().get(1).quantity()==2&&p.suffix().steps().get(2).equals(initial.steps().get(1));
  assert !p.advance(ix,first.first().orElseThrow(),Map.of(),Map.of(),2);
  assert p.advance(ix,first.first().orElseThrow(),Map.of(),held(1),2);
  assert acquisition(p.suffix().steps())==2&&p.keep(RAW,1)==1;
  var next=p.continuation(ix,held(1),List.of(src("two",2)),false,false,3).orElseThrow();
  assert next.status()==Status.PARTIAL&&next.first().orElseThrow().quantity()==2;
  assert !p.advance(ix,next.first().orElseThrow(),held(1),held(2),4);
  assert p.partialAcquisition(ix,next.first().orElseThrow(),held(1),held(2),4);
  assert acquisition(p.suffix().steps())==1&&p.keep(RAW,2)==2;
  var last=p.continuation(ix,held(2),List.of(src("last",1)),false,false,5).orElseThrow();
  assert p.continues(last)&&p.advance(ix,last.first().orElseThrow(),held(2),held(3),6);
  assert acquisition(p.suffix().steps())==0&&p.keep(RAW,3)==3;
  assert p.continuation(ix,held(3),List.of(),false,false,7).isEmpty();
  var craft=p.continuation(ix,held(3),List.of(),true,false,8).orElseThrow();
  assert craft.status()==Status.FOUND&&craft.first().orElseThrow().equals(initial.steps().get(1));
  assert !p.advance(ix,craft.first().orElseThrow(),held(3),Map.of(RAW,3,PRODUCT,1),9);
  assert p.advance(ix,craft.first().orElseThrow(),held(3),Map.of(PRODUCT,1),9);
  assert p.suffix().steps().isEmpty()&&p.keep(RAW,3)==0;
  // A pickup may exceed its selected fragment. Only the independently observed
  // surplus can remove/reduce the immediately following same-item acquisition.
  for(int actual:new int[]{2,3,4}){
   var extra=new LocalProductionPlan(M,initial,0);
   var splitPlan=extra.continuation(ix,Map.of(),fragments,true,false,1).orElseThrow();
   assert splitPlan.first().orElseThrow().quantity()==1;
   assert extra.advance(ix,splitPlan.first().orElseThrow(),Map.of(),held(actual),2);
   assert acquisition(extra.suffix().steps())==Math.max(0,3-actual);
   assert extra.suffix().steps().get(extra.suffix().steps().size()-1).equals(initial.steps().get(1));
   assert extra.keep(RAW,actual)==Math.min(3,actual);
  }
  // No surplus receipt can skip across a different item or a production effect.
  var mixed=new Advice("rev",root,Status.FOUND,List.of(
      new Step(Mode.ACQUIRE,RAW,1,"raw",false),
      new Step(Mode.ACQUIRE,"fixture:other",1,"other",false),
      new Step(Mode.ACQUIRE,RAW,2,"later",false),initial.steps().get(1)),Set.of(),0,Map.of());
  var boundedSurplus=new LocalProductionPlan(M,mixed,0);
  assert boundedSurplus.advance(ix,mixed.first().orElseThrow(),Map.of(),held(4),1);
  assert boundedSurplus.suffix().steps().equals(mixed.steps().subList(1,mixed.steps().size()));
  // Splitting a blocked first step is advisory only: it cannot renew plan lifetime.
  var ageing=new LocalProductionPlan(M,initial,0);
  assert ageing.continuation(ix,Map.of(),List.of(src("one",1)),false,false,199).isPresent();
  assert ageing.live(M,200)&&!ageing.live(M,201);
  assert !ageing.refresh(ix,Map.of(),fragments,true,false,201);
  assert ageing.continuation(ix,Map.of(),fragments,true,false,201).isEmpty();
  // Never expand the underlying plan beyond its original hard 64-step cap.
  var max=new ArrayList<Step>();max.add(new Step(Mode.ACQUIRE,RAW,2,"absent",false));
  for(int i=1;i<64;i++)max.add(new Step(Mode.ACQUIRE,"fixture:other",1,"bulk",false));
  var maxed=new Advice("rev",new Root("SUPPLY:fixture",RAW,2,80),Status.FOUND,max,Set.of(),0,Map.of());
  var split=List.of(src("first",1),src("second",1),new Source("bulk","fixture:other",63));
  assert repairSources(ix,maxed,Map.of(),split,true,false).isEmpty();
  var bounded=new LocalProductionPlan(M,maxed,0);
  assert bounded.continuation(ix,Map.of(),split,true,false,1).isEmpty();
  assert bounded.suffix().equals(maxed);
  System.out.println("PASS: split source repair, partial residual, exact native effect, expiry, rule and source fences, 64-step cap");
 }
}
