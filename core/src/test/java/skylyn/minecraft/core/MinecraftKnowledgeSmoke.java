package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static skylyn.minecraft.core.L0ModuleRegistry.*;
import static skylyn.minecraft.core.MinecraftKnowledge.*;
public final class MinecraftKnowledgeSmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static RuleCatalog.Ingredient in(String id,int n){return new RuleCatalog.Ingredient(Set.of(id),n);}
 static <I,O> O call(Key<I,O> key,I input){return STARTUP.bind(key).orElseThrow().apply(input);}
 public static void main(String[] args){
  check(STARTUP.modules().size()==6&&STARTUP.discover().size()==12);
  var scope=new Knowledge.Scope("fixture-rules","world",UUID.randomUUID(),1);
  var evidence=List.of(new Knowledge.Evidence("fixture host",Knowledge.Kind.OBSERVATION,"observed object",5));
  var context=new Context(scope,"object-snapshot",6);
  // New names and unrecognized category do not prevent known mining calculations.
  var mineral=new MiningAdvisor.Evidence("fixture:unknown_ore",2.0,4.0,true,true);
  var object=new L0ObjectViews.Snapshot("cell:4,5,6",scope.rules(),context.snapshot(),Optional.of(mineral),List.of(),
    Map.of(L0ObjectViews.Dimension.OTHER,Set.of("special effect not interpreted")));
  var pub=new Publication(STARTUP,scope.rules());
  var input=new Input<>(scope,context.snapshot(),5,10,object,evidence);
  var estimate=pub.query(MINING_VIEW,input,context,false).output().orElseThrow().view();
  check(estimate.value().orElseThrow().equals(MiningAdvisor.estimate(mineral)));
  var patterns=List.of(new SemanticInterpreter.Pattern("ore",Set.of("ore_tag"),Set.of(),Set.of("mine")));
  var classInput=new L0ObjectViews.ClassificationInput(object,patterns);
  var classification=pub.query(CLASSIFICATION,new Input<>(scope,context.snapshot(),5,10,classInput,evidence),context,false).output().orElseThrow().view();
  check(classification.status()==L0ObjectViews.Status.PARTIAL&&classification.objectId().equals(estimate.objectId())&&classification.observationId().equals(estimate.observationId()));
  check(classification.value().orElseThrow().get(0).assessment()==SemanticInterpreter.Assessment.UNRESOLVED);
  var unknown=new L0ObjectViews.Snapshot(object.objectId(),scope.rules(),context.snapshot(),Optional.of(mineral),List.of(),
    Map.of(L0ObjectViews.Dimension.MINING,Set.of("unknown hardness modifier")));
  check(call(MINING_VIEW,unknown).view().value().isEmpty());
  var wrong=new L0ObjectViews.Snapshot(object.objectId(),"other-rules",context.snapshot(),Optional.of(mineral),List.of(),Map.of());
  check(pub.query(MINING_VIEW,new Input<>(scope,context.snapshot(),5,10,wrong,evidence),context,false).status()==Status.STALE_INPUT);
  // Register only new recipe data, no consumer changes. Same data can be discovered
  // as variants, queried for resource gaps, or passed to the existing recipe planner.
  var board=new RuleCatalog.Recipe("fixture:board",List.of(in("fixture:log",1)),"fixture:board",2,"table");
  var newTool=new RuleCatalog.Recipe("fixture:tool",List.of(in("fixture:board",2)),"fixture:tool",1,"table");
  var catalog=new RuleCatalog(scope.rules(),List.of(board,newTool));
  var expanded=call(RECIPE_EXPAND,new RecipeExpansion(catalog,"fixture:tool",10));
  check(expanded.complete()&&expanded.mechanisms().size()==1);
  var candidates=call(MECHANISMS,new MechanismInput(expanded.mechanisms(),"fixture:tool",1,Map.of(),Set.of("station:table")));
  check(candidates.candidates().get(0).missing().get("fixture:board")==2);
  var index=new RecipeNeedAdvisor.Index(catalog,catalog);
  var root=new RecipeNeedAdvisor.Root("need-tool","fixture:tool",1,0);
  var search=bounded(index,Map.of("fixture:log",1),List.of(),true,false,List.of(root),Map.of(),false,1000,System.nanoTime()+TimeUnit.SECONDS.toNanos(3));
  check(search.candidates().stream().anyMatch(x->x.status()==RecipeNeedAdvisor.Status.FOUND));
  var original=RecipeNeedAdvisor.bounded(index,Map.of("fixture:log",1),List.of(),true,false,List.of(root),Map.of(),false,1000,System.nanoTime()+TimeUnit.SECONDS.toNanos(3));
  check(search.equals(original));
  var noInput=bounded(index,Map.of(),List.of(),true,false,List.of(root),Map.of(),false,1000,System.nanoTime()+TimeUnit.SECONDS.toNanos(3));
  check(noInput.candidates().stream().noneMatch(x->x.status()==RecipeNeedAdvisor.Status.FOUND));
  var steps=search.candidates().stream().filter(x->x.status()==RecipeNeedAdvisor.Status.FOUND).findFirst().orElseThrow().steps();
  var actions=steps.stream().map(step->RecipeNeedAdvisor.action(index,step).orElseThrow()).toList();
  var trace=call(SEQUENCE,new SequenceInput(actions,Map.of("fixture:log",1),Set.of("station:personal","station:table")));
  if(!trace.feasible())throw new AssertionError(trace);
  check(trace.stock().get("fixture:tool")==1);
  var lock=new CapabilitySequence.Action("invalidate",Map.of(),Map.of(),Set.of(),Set.of(),Set.of("station:table"));
  var uses=new CapabilitySequence.Action("requires",Map.of(),Map.of("x",1),Set.of("station:table"),Set.of(),Set.of());
  check(!call(SEQUENCE,new SequenceInput(List.of(lock,uses),Map.of(),Set.of("station:table"))).feasible());
  // Native call-path parity, including exact projection and unknown reach provider.
  for(double hardness:new double[]{-1,0,0.5,2,50})for(double speed:new double[]{1,2,6,12}){
   var e=new MiningAdvisor.Evidence("fixture:block",hardness,speed,true,true);
   check(estimate(e).equals(MiningAdvisor.estimate(e)));
   check(emptyHandGeometry(e.block(),hardness).equals(MiningAdvisor.emptyHandGeometry(e.block(),hardness)));
  }
  var tools=List.of(new ToolAdvisor.Tool("fixture:tool",0,4,true,12,true),new ToolAdvisor.Tool("fixture:other",1,6,true,3,true));
  check(choose(tools,2,ToolAdvisor.Policy.delegated()).equals(ToolAdvisor.choose(tools,2,ToolAdvisor.Policy.delegated())));
  var a=new VoxelTerrain.Cell(0,64,0);var b=new VoxelTerrain.Cell(2,64,0);
  var reachInput=new ReachAdvisor.Query(a,b,1.6,3.0,Set.of(),List.of());
  for(var name:ReachAdvisor.mechanisms())check(reach(name,reachInput).equals(ReachAdvisor.query(name,reachInput)));
  check(reach("unknown",reachInput).isEmpty());
  // Standard organization size: shared module metadata, distinct observation principals.
  // No query result may be adopted by another actor, even for identical object/rule IDs.
  var contexts=new ArrayList<Context>();
  var answers=new ArrayList<Result<L0ObjectViews.Snapshot,MiningView>>();
  for(int i=0;i<16;i++){
   var actorScope=new Knowledge.Scope(scope.rules(),scope.world(),UUID.randomUUID(),1);
   var actorContext=new Context(actorScope,context.snapshot(),6);contexts.add(actorContext);
   var actorInput=new Input<>(actorScope,context.snapshot(),5,10,object,evidence);
   var answer=pub.query(MINING_VIEW,actorInput,actorContext,false);
   check(answer.status()==Status.RETURNED&&answer.output().orElseThrow().view().value().equals(estimate.value()));
   answers.add(answer);
  }
  for(int i=0;i<16;i++)for(int j=0;j<16;j++)check(pub.applicable(answers.get(i),contexts.get(j))==(i==j));
  System.out.println("MinecraftKnowledgeSmoke OK: multi-view identity/unknown, data-only new recipe, expansion/advice/compose, native calculator parity");
 }
}
