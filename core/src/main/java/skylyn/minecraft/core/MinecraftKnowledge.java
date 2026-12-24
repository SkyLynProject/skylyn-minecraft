package skylyn.minecraft.core;

import java.util.*;
import java.util.function.Function;
import static skylyn.minecraft.core.L0ModuleRegistry.*;

/** Local startup registry for trusted Minecraft knowledge providers. Existing
 * native adapters still own input capture, freshness, permissions and execution.
 * No per-tick discovery, event bus, plugin loading or second execution port. */
public final class MinecraftKnowledge {
 private MinecraftKnowledge(){}
 public static final String HOST="minecraft:neoforge-1.21.1";
 private static final String V="1.0.0";
 public static final ModuleId MINING=new ModuleId("skylyn:mining",V);
 public static final ModuleId PRODUCTION=new ModuleId("skylyn:production",V);
 public static final ModuleId COMPOSITION=new ModuleId("skylyn:composition",V);
 public static final ModuleId REACH=new ModuleId("skylyn:reach",V);
 public static final ModuleId ORGANIZATION=new ModuleId("skylyn:organization",V);
 public static final ModuleId OBJECTS=new ModuleId("skylyn:objects",V);
 public record RelayOpportunities(List<RelayAdvisor.Proposal> proposals,Set<UUID> occupied,int limit){
  public RelayOpportunities{proposals=List.copyOf(proposals);occupied=Set.copyOf(occupied);}
 }
 public record Geometry(String block,double hardness){}
 public record ToolInput(List<ToolAdvisor.Tool> candidates,double hardness,ToolAdvisor.Policy policy){
  public ToolInput{candidates=List.copyOf(candidates);Objects.requireNonNull(policy);}
 }
 public record ToolChoice(Optional<ToolAdvisor.Tool> selected){
  public ToolChoice{Objects.requireNonNull(selected);}
 }
 public record SequenceInput(List<CapabilitySequence.Action> actions,Map<String,Integer> stock,Set<String> facts){
  public SequenceInput{actions=List.copyOf(actions);stock=Map.copyOf(stock);facts=Set.copyOf(facts);}
 }
 public record RecipeInput(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,
    boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots,Map<String,Integer> floors,boolean partial,
    int budget,long deadline) implements L0ModuleRegistry.ScopedValue {
  public RecipeInput{
   Objects.requireNonNull(index);stock=Map.copyOf(stock);sources=List.copyOf(sources);
   roots=List.copyOf(roots);floors=Map.copyOf(floors);
  }
  public boolean matches(Context c){return index.revision().equals(c.scope().rules());}
 }
 public record ReachInput(String mechanism,ReachAdvisor.Query query){
  public ReachInput{Objects.requireNonNull(mechanism);Objects.requireNonNull(query);}
 }
 public record ReachCandidates(Optional<List<ReachAdvisor.Candidate>> candidates){
  public ReachCandidates{Objects.requireNonNull(candidates);candidates=candidates.map(List::copyOf);}
 }
 public record RecipeExpansion(RuleCatalog catalog,String output,int budget) implements L0ModuleRegistry.ScopedValue {
  public RecipeExpansion{Objects.requireNonNull(catalog);Objects.requireNonNull(output);}
  public boolean matches(Context c){return catalog.revision().equals(c.scope().rules());}
 }
 public record MechanismInput(List<CapabilityKnowledge.Mechanism> mechanisms,String effect,int count,
                             Map<String,Integer> stock,Set<String> facts){
  public MechanismInput{mechanisms=List.copyOf(mechanisms);Objects.requireNonNull(effect);stock=Map.copyOf(stock);facts=Set.copyOf(facts);}
 }
 public record MechanismCandidates(List<CapabilityKnowledge.Candidate> candidates){
  public MechanismCandidates{candidates=List.copyOf(candidates);}
 }
 public record MiningView(L0ObjectViews.View<MiningAdvisor.Estimate> view){}
 public record ClassificationView(L0ObjectViews.View<List<SemanticInterpreter.Finding>> view){}
 public static final Key<StrategicStockAdvisor.Input,StrategicStockAdvisor.Assessment> STOCK_DEMAND=key("organization/stock_demand",StrategicStockAdvisor.Input.class,StrategicStockAdvisor.Assessment.class);
 public static final Key<RelayOpportunities,Integer> RELAY_OPPORTUNITIES=key("organization/disjoint_relay_opportunities",RelayOpportunities.class,Integer.class);
 public static final Key<MiningAdvisor.Evidence,MiningAdvisor.Estimate> MINING_ESTIMATE=key("mining/estimate",MiningAdvisor.Evidence.class,MiningAdvisor.Estimate.class);
 public static final Key<Geometry,MiningAdvisor.Estimate> GEOMETRY_ESTIMATE=key("mining/empty_hand_geometry",Geometry.class,MiningAdvisor.Estimate.class);
 public static final Key<ToolInput,ToolChoice> TOOL_CHOICE=key("mining/tool_choice",ToolInput.class,ToolChoice.class);
 public static final Key<RecipeInput,RecipeNeedAdvisor.QueryResult> RECIPE_SEARCH=key("production/recipe_search",RecipeInput.class,RecipeNeedAdvisor.QueryResult.class);
 public static final Key<ReachInput,ReachCandidates> REACH_QUERY=key("reach/candidates",ReachInput.class,ReachCandidates.class);
 public static final Key<RecipeExpansion,RecipeKnowledge.Result> RECIPE_EXPAND=key("production/recipe_variants",RecipeExpansion.class,RecipeKnowledge.Result.class);
 public static final Key<SequenceInput,CapabilitySequence.Trace> SEQUENCE=key("composition/verify_sequence",SequenceInput.class,CapabilitySequence.Trace.class);
 public static final Key<MechanismInput,MechanismCandidates> MECHANISMS=key("composition/one_step",MechanismInput.class,MechanismCandidates.class);
 public static final Key<L0ObjectViews.Snapshot,MiningView> MINING_VIEW=key("objects/mining_view",L0ObjectViews.Snapshot.class,MiningView.class);
 public static final Key<L0ObjectViews.ClassificationInput,ClassificationView> CLASSIFICATION=key("objects/classification",L0ObjectViews.ClassificationInput.class,ClassificationView.class);
 private static <I,O> Key<I,O> key(String name,Class<I> in,Class<O> out){return new Key<>("skylyn:"+name,V,in,out);}
 private static <I,O> Tool<I,O> tool(Key<I,O> key,Kind kind,String semantics,String units,String scope,String source,DeadlineSupport deadline,List<String> limits,Function<I,O> f){
  return new Tool<>(key,new Description(key,kind,semantics,units,scope,"existing core model; actual host support separate",source,deadline,limits),f);
 }
 private static L0ModuleRegistry.Module module(ModuleId id,Set<ModuleId> dependencies,Tool<?,?>... tools){
  return new L0ModuleRegistry.Module(id,dependencies,Set.of(HOST),List.of(tools));
 }
 /** Explicit providers; extension modules can be added to a staged snapshot without changing consumers. */
 public static List<L0ModuleRegistry.Module> providers(){
  return List.of(
   module(MINING,Set.of(),
    tool(MINING_ESTIMATE,Kind.CALCULATOR,"Break duration for given block/tool evidence","game ticks","one captured block and tool","MiningAdvisor.estimate",DeadlineSupport.NONE,
     List.of("grounded dry unenchanted model","no loot or native permission"),MiningAdvisor::estimate),
    tool(GEOMETRY_ESTIMATE,Kind.CALCULATOR,"Empty-hand geometry breaking duration","game ticks","one captured block","MiningAdvisor.emptyHandGeometry",DeadlineSupport.NONE,
     List.of("no loot eligibility"),g->MiningAdvisor.emptyHandGeometry(g.block(),g.hardness())),
    tool(TOOL_CHOICE,Kind.ADVISOR,"Caller-policy tool ranking over native candidates","slots; speed; durability; ticks","one block and caller-supplied inventory candidates","ToolAdvisor.choose",DeadlineSupport.NONE,
     List.of("explicit selection projection: returns one choice using caller policy","not an exhaustive tool-candidate query"),i->new ToolChoice(ToolAdvisor.choose(i.candidates(),i.hardness(),i.policy())))),
   module(PRODUCTION,Set.of(),
    tool(RECIPE_SEARCH,Kind.COMPOSER,"Existing bounded native-shaped recipe search","item counts; nodes; monotonic nanoseconds","captured recipe revision, finite sources and inventory","RecipeNeedAdvisor.bounded",DeadlineSupport.COOPERATIVE,
     List.of("up to 8 roots and 64 sources","bounded search, one full plan per root plus selected partials","not exhaustive alternatives or hard real-time guarantee"),
     i->RecipeNeedAdvisor.bounded(i.index(),i.stock(),i.sources(),i.table(),i.furnace(),i.roots(),i.floors(),i.partial(),i.budget(),i.deadline())),
    tool(RECIPE_EXPAND,Kind.INTERPRETER,"Enumerate captured recipe ingredient alternatives","item counts; variants","one recipe catalog and output identity","RecipeKnowledge.expand",DeadlineSupport.NONE,
     List.of("caller variant budget; completeness reported","not native recipe admission"),i->RecipeKnowledge.expand(i.catalog(),i.output(),i.budget()))),
   module(REACH,Set.of(),
    tool(REACH_QUERY,Kind.ADVISOR,"All geometry candidates from selected existing reach provider","blocks; travel estimate","caller geometry and observed waypoints","ReachAdvisor.query",DeadlineSupport.NONE,
     List.of("candidate geometry only; native visibility and route checks remain","unknown provider differs from empty candidates"),i->new ReachCandidates(ReachAdvisor.query(i.mechanism(),i.query())))),
   module(COMPOSITION,Set.of(),
    tool(SEQUENCE,Kind.COMPOSER,"Check caller-selected sequential conditions and stock","item counts; ordered actions","caller-supplied single stock and fact set","CapabilitySequence.verify",DeadlineSupport.NONE,
     List.of("up to 64 steps","model feasibility, not native effects or concurrent capacity"),i->CapabilitySequence.verify(i.actions(),i.stock(),i.facts())),
    tool(MECHANISMS,Kind.ADVISOR,"Return one-step supply candidates from supported descriptions","item counts; repetitions","caller-supplied finite mechanism catalog","CapabilityKnowledge.candidates",DeadlineSupport.NONE,
     List.of("conditions are supplied facts","no actual resource allocation or execution"),i->new MechanismCandidates(new CapabilityKnowledge(i.mechanisms()).candidates(i.effect(),i.count(),i.stock(),i.facts())))),
   module(ORGANIZATION,Set.of(),
    tool(STOCK_DEMAND,Kind.CALCULATOR,"Stock target versus confirmed free stock and conditional inbound forecast","caller-specified homogeneous units","one category and observed completeness","StrategicStockAdvisor.assess",DeadlineSupport.NONE,
     List.of("forecast never spendable","incomplete observation with unmet target is unknown"),StrategicStockAdvisor::assess),
    tool(RELAY_OPPORTUNITIES,Kind.CALCULATOR,"Maximum count of endpoint-disjoint candidates","transport slots","finite list of up to eight candidate pairs","StrategicStockAdvisor.disjointRelays",DeadlineSupport.NONE,
     List.of("not physical route or actor feasibility","no reservation"),i->StrategicStockAdvisor.disjointRelays(i.proposals(),i.occupied(),i.limit()))),
   module(OBJECTS,Set.of(MINING),
    tool(MINING_VIEW,Kind.CALCULATOR,"Mining view of an observed object, independent of category","game ticks","one object/rules/observation identity","L0ObjectViews.mining",DeadlineSupport.NONE,
     List.of("unknown relevant effects withhold estimates"),i->new MiningView(L0ObjectViews.mining(i))),
    tool(CLASSIFICATION,Kind.INTERPRETER,"Evidence-backed competing semantic hypotheses","feature truth and evidence","same object/rules/observation identity","SemanticInterpreter.interpret via L0ObjectViews",DeadlineSupport.NONE,
     List.of("no category-based authority or inferred unknown effect"),i->new ClassificationView(L0ObjectViews.classify(i)))));
 }
 public static final Snapshot STARTUP=new Snapshot(HOST,providers());
 // Resolve once at startup. Legacy native consumers keep their existing
 // capture, async budget and admission path; no runtime update is enabled here.
 private static final Function<StrategicStockAdvisor.Input,StrategicStockAdvisor.Assessment> STOCK=STARTUP.bind(STOCK_DEMAND).orElseThrow();
 private static final Function<RelayOpportunities,Integer> RELAYS=STARTUP.bind(RELAY_OPPORTUNITIES).orElseThrow();
 public static StrategicStockAdvisor.Assessment stockDemand(StrategicStockAdvisor.Input input){return STOCK.apply(input);}
 public static int relayOpportunities(RelayOpportunities input){return RELAYS.apply(input);}
 private static final Function<MiningAdvisor.Evidence,MiningAdvisor.Estimate> MINE=STARTUP.bind(MINING_ESTIMATE).orElseThrow();
 private static final Function<Geometry,MiningAdvisor.Estimate> GEOMETRY=STARTUP.bind(GEOMETRY_ESTIMATE).orElseThrow();
 private static final Function<ToolInput,ToolChoice> CHOOSE=STARTUP.bind(TOOL_CHOICE).orElseThrow();
 private static final Function<ReachInput,ReachCandidates> REACH_BINDING=STARTUP.bind(REACH_QUERY).orElseThrow();
 private static final Function<RecipeInput,RecipeNeedAdvisor.QueryResult> RECIPES=STARTUP.bind(RECIPE_SEARCH).orElseThrow();
 public static Optional<List<ReachAdvisor.Candidate>> reach(String mechanism,ReachAdvisor.Query query){
  return REACH_BINDING.apply(new ReachInput(mechanism,query)).candidates();
 }
 public static MiningAdvisor.Estimate estimate(MiningAdvisor.Evidence evidence){return MINE.apply(evidence);}
 public static MiningAdvisor.Estimate emptyHandGeometry(String block,double hardness){return GEOMETRY.apply(new Geometry(block,hardness));}
 public static Optional<ToolAdvisor.Tool> choose(List<ToolAdvisor.Tool> tools,double hardness,ToolAdvisor.Policy policy){return CHOOSE.apply(new ToolInput(tools,hardness,policy)).selected();}
 public static RecipeNeedAdvisor.QueryResult bounded(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,
    boolean table,boolean furnace,List<RecipeNeedAdvisor.Root> roots,Map<String,Integer> floors,boolean partial,int budget,long deadline){
  return RECIPES.apply(new RecipeInput(index,stock,sources,table,furnace,roots,floors,partial,budget,deadline));
 }
}
