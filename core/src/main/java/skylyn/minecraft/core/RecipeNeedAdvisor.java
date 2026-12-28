package skylyn.minecraft.core;
import java.util.*;
/** L0 detached backward planner. Source quantities are bounded evidence, never execution authority.
 * Only native captured recipes, concrete observed sources, and known accessible station conditions. */
public final class RecipeNeedAdvisor {
 /** Caller-clock cooperative cutoff for the bounded query path. Legacy APIs unchanged. */
 private static final ThreadLocal<Long> DEADLINE=new ThreadLocal<>();
 private static boolean stopped(){
   Long end=DEADLINE.get();return Thread.currentThread().isInterrupted()||end!=null&&System.nanoTime()-end>=0;
 }
 public record QueryResult(List<Advice> candidates,int explored,int rootsExamined,int rootsRequested,boolean complete,boolean deadlineReached){
   public QueryResult{candidates=List.copyOf(candidates);}
 }
 public enum Status { FOUND, PARTIAL, ALREADY, NO_PLAN, LIMITED }
 public enum Mode { CRAFT, ACQUIRE, SMELT }
 public record Source(String id,String item,int count) {
  public Source {Objects.requireNonNull(id);Objects.requireNonNull(item);if(count<1||count>64)throw new IllegalArgumentException();}
 }
 public record Root(String goal,String item,int count,int preference,boolean heldCraftOnly) {
  public Root(String goal,String item,int count,int preference){this(goal,item,count,preference,false);}
  public Root {Objects.requireNonNull(goal);Objects.requireNonNull(item);if(count<1||count>64)throw new IllegalArgumentException();}
  /** Preference ranks alternatives; it is not part of the material demand. */
  public boolean sameDemand(Root other){return other!=null&&goal.equals(other.goal())&&item.equals(other.item())&&count==other.count()&&heldCraftOnly==other.heldCraftOnly();}
 }
 public record Step(Mode mode,String item,int quantity,String reference,boolean table,List<String> consumed) {
  public Step(Mode mode,String item,int quantity,String reference,boolean table){this(mode,item,quantity,reference,table,List.of());}
  public Step {consumed=List.copyOf(consumed);Objects.requireNonNull(mode);Objects.requireNonNull(item);Objects.requireNonNull(reference);if(quantity<1)throw new IllegalArgumentException();}
 }
 public record Advice(String revision,Root root,Status status,List<Step> steps,Set<String> missing,int explored,Map<String,Integer> heldRequired) {
  public Advice {steps=List.copyOf(steps);missing=Set.copyOf(missing);heldRequired=Map.copyOf(heldRequired);}
  public Optional<Step> first(){return steps.isEmpty()?Optional.empty():Optional.of(steps.get(0));}
 }
 public static final class Index {
  private final String revision;private final Map<String,List<RuleCatalog.Recipe>> byOutput;private final Set<String> personal;
  // Derived exclusively from immutable captured recipes, not world or task state.
  private final Map<String,Set<String>> inputKeys;
  private volatile Index technology;
  public Index(RuleCatalog table,RuleCatalog small){this(table,small,List.of());}
  public Index(RuleCatalog table,RuleCatalog small,List<RuleCatalog.Recipe> heat){
   revision=table.revision();personal=small.recipes().stream().map(RuleCatalog.Recipe::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
   var map=new HashMap<String,List<RuleCatalog.Recipe>>();
   var all=new ArrayList<>(table.recipes());all.addAll(heat);
   for(var r:all)if(r.inputs().size()<=9&&r.count()<=64){
    // The advisor may aggregate identical crafting ingredients; the executable crafting layout remains native.
    // Never aggregate furnace input with fuel: those are distinct physical slots even for the same item.
    var recipe=r;
    if(!r.station().equals("furnace")){
     var amounts=new LinkedHashMap<Set<String>,Integer>();for(var ingredient:r.inputs())amounts.merge(ingredient.alternatives(),ingredient.count(),Integer::sum);
     recipe=new RuleCatalog.Recipe(r.id(),amounts.entrySet().stream().map(e->new RuleCatalog.Ingredient(e.getKey(),e.getValue())).toList(),r.output(),r.count(),r.station());
    }
    map.computeIfAbsent(recipe.output(),k->new ArrayList<>()).add(recipe);
   }
   map.replaceAll((k,v)->v.stream().sorted(Comparator.comparing(RuleCatalog.Recipe::id)).toList());byOutput=Map.copyOf(map);inputKeys=indexInputs(byOutput);
  }
  private Index(String revision,Map<String,List<RuleCatalog.Recipe>> recipes,Set<String> personal){
   this.revision=revision;this.byOutput=Map.copyOf(recipes);this.personal=personal;
   inputKeys=indexInputs(byOutput);technology=this;
  }
  private static Map<String,Set<String>> indexInputs(Map<String,List<RuleCatalog.Recipe>> recipes){
   var map=new HashMap<String,Set<String>>();
   recipes.forEach((output,list)->{
    var keys=new TreeSet<String>();
    for(var recipe:list)for(var in:recipe.inputs())keys.addAll(in.alternatives());
    map.put(output,Collections.unmodifiableSet(keys));
   });
   return Map.copyOf(map);
  }
  /** Only the explicit technology objective uses native raw-iron + coal recipes.
   * Preserve original catalog revision and recipe references for Host revalidation. */
  public Index technologyView(){
   var cached=technology;if(cached!=null)return cached;
   synchronized(this){
    if(technology==null)technology=buildTechnologyView();
    return technology;
   }
  }
  private Index buildTechnologyView(){
   var recipes=new HashMap<>(byOutput);
   for(String output:List.of("minecraft:stone_pickaxe","minecraft:furnace")){
    var selected=byOutput.getOrDefault(output,List.of()).stream().map(TechnologyProgress::cobbleRecipe).flatMap(Optional::stream).toList();
    if(selected.isEmpty())recipes.remove(output);else recipes.put(output,selected);
   }
   var heat=byOutput.getOrDefault("minecraft:iron_ingot",List.of()).stream()
       .map(TechnologyProgress::coalIron).flatMap(Optional::stream).toList();
   if(heat.isEmpty())recipes.remove("minecraft:iron_ingot");else recipes.put("minecraft:iron_ingot",heat);
   return new Index(revision,recipes,personal);
  }
  public String revision(){return revision;}
  public Set<String> outputs(){return byOutput.keySet();}
  /** Captured station compatibility only; does not assert recipe inputs or output. */
  public boolean availableRecipe(String output,boolean table,boolean furnace){
   return byOutput.getOrDefault(output,List.of()).stream().anyMatch(r->r.station().equals("furnace")?furnace:table||personal.contains(r.id()));
  }
  /** Pure homogeneous-input conversion estimate over captured recipes and effect evidence. */
  public OptionalInt inputForEffect(String input,Map<String,Integer> effects,int effectNeeded){
   if(effectNeeded<=0)return OptionalInt.of(0);int best=Integer.MAX_VALUE;
   for(var e:effects.entrySet())if(e.getValue()>0)for(var r:byOutput.getOrDefault(e.getKey(),List.of())){
    if(!r.station().equals("furnace")&&r.inputs().stream().allMatch(i->i.alternatives().contains(input))){
     long per=(long)e.getValue()*r.count(),batches=(effectNeeded+per-1)/per;
     long need=batches*r.inputs().stream().mapToLong(RuleCatalog.Ingredient::count).sum();if(need<best)best=(int)need;
    }
   }return best==Integer.MAX_VALUE?OptionalInt.empty():OptionalInt.of(best);
  }
  /** Bounded dependency hints for a blocked root, not a claim that the full root is achievable.
   * Counts are immediate ingredient minima; only a subsequently verified plan may be used. */
  public Map<String,Integer> dependencyHints(String target,int count,Set<String> present,boolean table,boolean furnace){
   var hints=new LinkedHashMap<String,Integer>();var queue=new ArrayDeque<String>();
   var seen=new HashSet<String>();queue.add(target);seen.add(target);
   int visits=0;
   while(!queue.isEmpty()&&visits++<24&&hints.size()<48&&!stopped()){
    String output=queue.removeFirst();
    var recipes=byOutput.getOrDefault(output,List.of()).stream()
      .filter(r->r.station().equals("furnace")?furnace:table||personal.contains(r.id()))
      .sorted(Comparator.<RuleCatalog.Recipe>comparingInt(r->-r.inputs().stream().mapToInt(i->i.alternatives().stream().anyMatch(present::contains)?1:0).sum()).thenComparing(RuleCatalog.Recipe::id)).limit(3).toList();
    for(var recipe:recipes){
     int batches=output.equals(target)?Math.max(1,(count+recipe.count()-1)/recipe.count()):1;
     for(var in:recipe.inputs()){
      var alternatives=in.alternatives().stream().sorted(Comparator.<String>comparingInt(k->present.contains(k)?0:1).thenComparing(k->k)).limit(3).toList();
      for(String key:alternatives){
       if(key.equals(target)||hints.size()>=48&&!hints.containsKey(key))continue;
       hints.merge(key,Math.min(64,in.count()*batches),Math::max);
       if(seen.add(key)&&byOutput.containsKey(key))queue.add(key);
      }
     }
    }
   }
   return Collections.unmodifiableMap(hints);
  }
  /** Tool preparation for a homogeneous single-input recipe (e.g. furnace).
   * A partial stack is not sufficient. A fully supplied alternative wins over
   * blocked acquisition. Multi-group recipes are outside this narrow query. */
  public boolean blockedSingleInput(String output,Map<String,Integer> stock,List<Source> sources,Set<String> blocked,boolean table){
   var accessible=new HashMap<String,Long>();
   stock.forEach((k,v)->accessible.put(k,(long)Math.max(0,v)));
   var ids=new HashSet<String>();
   for(var src:sources){
    if(!ids.add(src.id()))return false; // ambiguous evidence is not a tool requirement
    accessible.merge(src.item(),(long)src.count(),Long::sum);
   }
   boolean need=false;
   for(var recipe:byOutput.getOrDefault(output,List.of())){
    if(recipe.station().equals("furnace")||!table&&!personal.contains(recipe.id()))continue;
    if(recipe.inputs().size()!=1)return false;
    var in=recipe.inputs().get(0);
    if(in.alternatives().stream().anyMatch(k->accessible.getOrDefault(k,0L)>=in.count()))return false;
    if(in.alternatives().stream().anyMatch(blocked::contains))need=true;
   }
   return need;
  }
  /** Immediate native recipe ingredient evidence, including a currently
   * unavailable station. This is only a relevance hint, never executable. */
  public Set<String> inputs(String output){
   Objects.requireNonNull(output);
   return inputKeys.getOrDefault(output,Set.of());
  }
  /** Evidence for a food root: a furnace fuel is not evidence of an
   * edible ingredient. Cooking recipes capture input first, fuel second.
   * Ranking is not a recipe admission or a reservation. */
  public record InputEvidence(boolean stationAvailable,int presentGroups,int missingUnits){}
  public Optional<InputEvidence> foodInputs(String output,Map<String,Integer> accessible,boolean table,boolean furnace){
   InputEvidence best=null;
   for(var recipe:byOutput.getOrDefault(output,List.of())){
    boolean heat=recipe.station().equals("furnace");
    if(recipe.inputs().isEmpty()||heat&&recipe.inputs().size()!=2)continue;
    int groups=0,missing=0;
    for(int i=0;i<recipe.inputs().size();i++){
     var in=recipe.inputs().get(i);
     int have=in.alternatives().stream().mapToInt(k->Math.max(0,accessible.getOrDefault(k,0))).max().orElse(0);
     if(i==0&&heat&&have==0){groups=0;break;}
     if(have>0)groups++;
     missing+=Math.max(0,in.count()-have);
    }
    if(groups==0)continue;
    var evidence=new InputEvidence(heat?furnace:table||personal.contains(recipe.id()),groups,missing);
    if(best==null||compareFoodInputs(evidence,best)<0)best=evidence;
   }
   return Optional.ofNullable(best);
  }
  public static int compareFoodInputs(InputEvidence a,InputEvidence b){
   int c=Boolean.compare(b.stationAvailable(),a.stationAvailable());
   if(c!=0)return c;
   c=Integer.compare(a.missingUnits(),b.missingUnits());
   return c!=0?c:Integer.compare(b.presentGroups(),a.presentGroups());
  }
  public int overlap(String output,Set<String> present){
   int best=0;for(var r:byOutput.getOrDefault(output,List.of())){
    int v=0;for(var in:r.inputs())if(in.alternatives().stream().anyMatch(present::contains))v++;
    best=Math.max(best,v);
   }return best;
  }
 }
 /** A concrete plan step's inventory effect, from the captured recipe rather than a scripted goal. */
 public static Optional<CapabilitySequence.Action> action(Index index,Step step){
  if(step.mode()==Mode.ACQUIRE)return Optional.of(new CapabilitySequence.Action(step.reference(),Map.of(),Map.of(step.item(),step.quantity()),Set.of(),Set.of(),Set.of()));
  for(var recipe:index.byOutput.getOrDefault(step.item(),List.of())){
   boolean heat=recipe.station().equals("furnace");
   if(!recipe.id().equals(step.reference())||recipe.count()!=step.quantity()||heat!=(step.mode()==Mode.SMELT)
      ||step.table()!=(!heat&&!index.personal.contains(recipe.id()))||recipe.inputs().size()!=step.consumed().size())continue;
   var inputs=new HashMap<String,Integer>();boolean valid=true;
   for(int n=0;n<recipe.inputs().size();n++){
    var ingredient=recipe.inputs().get(n);String item=step.consumed().get(n);
    if(!ingredient.alternatives().contains(item)){valid=false;break;}inputs.merge(item,ingredient.count(),Integer::sum);
   }
   if(valid)return Optional.of(new CapabilitySequence.Action(step.reference(),inputs,Map.of(step.item(),step.quantity()),
      heat?Set.of("station:furnace"):step.table()?Set.of("station:table"):Set.of(),Set.of(),Set.of()));
  }
  return Optional.empty();
 }
 /** Freshly validate a suffix against actual stock, bounded source quantities and known stations.
  * PARTIAL does not mean the root is achievable. No source may be counted twice.
  * Like a fresh query, do not offer extra work for an already-held root. */
 public static Optional<Advice> revalidate(Index index,Advice previous,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace){
  if(!index.revision().equals(previous.revision())||
     (previous.status()!=Status.FOUND&&previous.status()!=Status.PARTIAL)||previous.steps().isEmpty()||previous.steps().size()>64
     ||stock.getOrDefault(previous.root().item(),0)>=previous.root().count()
     ||previous.root().heldCraftOnly()&&!WorkToolAdvisor.completePreparation(previous))return Optional.empty();
  var left=new HashMap<String,Source>();for(var source:sources)if(left.putIfAbsent(source.id(),source)!=null)return Optional.empty();
  var actions=new ArrayList<CapabilitySequence.Action>();
  for(var step:previous.steps()){
   if(step.mode()==Mode.ACQUIRE){
    var src=left.remove(step.reference());
    if(src==null||!src.item().equals(step.item())||src.count()<step.quantity())return Optional.empty();
    if(src.count()>step.quantity())left.put(src.id(),new Source(src.id(),src.item(),src.count()-step.quantity()));
   }
   var effect=action(index,step);if(effect.isEmpty())return Optional.empty();actions.add(effect.get());
  }
  var facts=new HashSet<String>();if(table)facts.add("station:table");if(furnace)facts.add("station:furnace");
  var trace=CapabilitySequence.verify(actions,stock,facts);
  if(!trace.feasible()||previous.status()==Status.FOUND&&trace.stock().getOrDefault(previous.root().item(),0)<previous.root().count())return Optional.empty();
  return Optional.of(new Advice(previous.revision(),previous.root(),previous.status(),previous.steps(),previous.missing(),previous.explored(),trace.heldRequired()));
 }
 /** Reconcile a complete, chosen suffix with current held materials. Only
  * its leading acquisition run may be shortened; recipes, their order and
  * later acquisitions remain untouched. This is material advice, not an
  * observed execution receipt, and does not check source or station access.
  * The caller must still validate the repaired suffix or its first step.
  * A PARTIAL root does not promise its final product, so keep it unchanged. */
 public static Optional<Advice> reconcileHeld(Index index,Advice previous,Map<String,Integer> stock){
  if(!index.revision().equals(previous.revision())||previous.status()!=Status.FOUND
     ||previous.steps().isEmpty()||previous.steps().size()>64||stock.values().stream().anyMatch(n->n<0))return Optional.empty();
  var steps=previous.steps();int leading=0;
  var available=new HashMap<String,Long>();
  while(leading<steps.size()&&steps.get(leading).mode()==Mode.ACQUIRE){
   var step=steps.get(leading++);available.merge(step.item(),(long)step.quantity(),Long::sum);
  }
  if(leading==0||available.keySet().stream().noneMatch(k->stock.getOrDefault(k,0)>0))return Optional.empty();
  // Reverse the fixed suffix to compute the minimum stock required at the
  // end of the leading run. Subtract outputs before adding input debits,
  // including when the same item is both consumed and produced.
  var needs=new HashMap<String,Long>();needs.put(previous.root().item(),(long)previous.root().count());
  var consumed=new HashMap<String,Long>();
  for(int i=steps.size()-1;i>=leading;i--){
   var effect=action(index,steps.get(i));if(effect.isEmpty())return Optional.empty();
   var e=effect.get();
   e.produces().forEach((k,n)->needs.compute(k,(ignored,qty)->Math.max(0,(qty==null?0:qty)-n)));
   e.consumes().forEach((k,n)->{needs.merge(k,(long)n,Long::sum);consumed.merge(k,(long)n,Long::sum);});
  }
  // A loss of another required input must not turn a blocked full plan
  // into apparently completed preparation. Leave it to normal revalidation.
  for(var e:needs.entrySet())
   if((long)stock.getOrDefault(e.getKey(),0)+available.getOrDefault(e.getKey(),0L)<e.getValue())return Optional.empty();
  var keep=new HashMap<String,Long>();boolean changed=false;
  for(var e:available.entrySet()){
   String item=e.getKey();long planned=e.getValue(),held=stock.getOrDefault(item,0);
   long required=needs.getOrDefault(item,0L),deficit=Math.max(0,required-held);
   // Only replace a necessary acquisition with confirmed held units.
   // If the original chose surplus beyond its calculated requirement,
   // leave it intact rather than repeatedly trimming the same stock.
   long remaining=held>0&&planned<=required?Math.min(planned,deficit):planned;
   keep.put(item,remaining);changed|=remaining<planned;
  }
  if(!changed)return Optional.empty();
  var revised=new ArrayList<Step>();
  for(int i=0;i<leading;i++){
   var step=steps.get(i);long remaining=keep.get(step.item());
   int quantity=(int)Math.min(step.quantity(),remaining);
   if(quantity>0)revised.add(quantity==step.quantity()?step:new Step(step.mode(),step.item(),quantity,step.reference(),step.table(),step.consumed()));
   keep.put(step.item(),remaining-quantity);
  }
  revised.addAll(steps.subList(leading,steps.size()));
  // Retain independently held materials needed by the selected tail even
  // while a station/source is temporarily blocked. No hypothetical output
  // is inserted into inventory and the exact root count is unchanged.
  var retained=new HashMap<String,Integer>();
  consumed.forEach((k,n)->{int held=(int)Math.min(n,stock.getOrDefault(k,0));if(held>0)retained.put(k,held);});
  return Optional.of(new Advice(previous.revision(),previous.root(),previous.status(),revised,previous.missing(),previous.explored(),retained));
 }
 /** The input order is the caller's observed source preference. A complete
  * original source wins; then a complete equivalent; only then a fragment.
  * Both full repair and prefix repair use the same bounded evidence. */
 private static Source repairSource(Map<String,Source> left,Step step,int needed){
  var original=left.get(step.reference());
  if(original!=null&&!original.item().equals(step.item()))original=null;
  if(original!=null&&original.count()>=needed)return original;
  Source first=null;
  for(var src:left.values())if(src.item().equals(step.item())){
   if(src.count()>=needed)return src;
   if(first==null)first=src;
  }
  return original!=null?original:first;
 }
 private static Map<String,Source> repairPool(List<Source> sources){
  var left=new LinkedHashMap<String,Source>();
  for(var src:sources)if(left.putIfAbsent(src.id(),src)!=null)return null;
  return left;
 }
 /** Replace depleted/missing acquisition source identities by current
  * equivalent observed sources. A formerly single acquisition may need
  * several smaller sources. Counts remain bounded across the whole suffix;
  * no recipe step, mission credit or authority is created by this repair. */
 public static Optional<Advice> repairSources(Index index,Advice previous,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace){
  if(!index.revision().equals(previous.revision())||(previous.status()!=Status.FOUND&&previous.status()!=Status.PARTIAL)
     ||previous.steps().isEmpty()||previous.steps().size()>64||sources.size()>64)return Optional.empty();
  var left=repairPool(sources);if(left==null)return Optional.empty();
  var steps=new ArrayList<Step>();
  for(var step:previous.steps()){
   if(steps.size()>=64)return Optional.empty();
   if(step.mode()!=Mode.ACQUIRE){steps.add(step);continue;}
   int needed=step.quantity();
   while(needed>0){
    if(steps.size()>=64)return Optional.empty();
    var src=repairSource(left,step,needed);
    if(src==null)return Optional.empty();
    int qty=Math.min(needed,src.count());
    left.remove(src.id());
    if(src.count()>qty)left.put(src.id(),new Source(src.id(),src.item(),src.count()-qty));
    steps.add(new Step(Mode.ACQUIRE,step.item(),qty,src.id(),false));needed-=qty;
   }
  }
  return revalidate(index,new Advice(previous.revision(),previous.root(),previous.status(),steps,previous.missing(),previous.explored(),previous.heldRequired()),stock,sources,table,furnace);
 }
 /** Only one executable first step, possibly a smaller acquisition from
  * actual observed stock. PARTIAL promises nothing about the remainder.
  * The L3 owner must still retain the unfulfilled quantity in its suffix. */
 public static Optional<Advice> readyPrefix(Index index,Advice previous,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace){
  if(!index.revision().equals(previous.revision())||(previous.status()!=Status.FOUND&&previous.status()!=Status.PARTIAL)
     ||previous.steps().isEmpty()||previous.steps().size()>64||sources.size()>64)return Optional.empty();
  var first=previous.first().orElseThrow();
  if(first.mode()==Mode.ACQUIRE){
   var left=repairPool(sources);if(left==null)return Optional.empty();
   var src=repairSource(left,first,first.quantity());if(src==null)return Optional.empty();
   first=new Step(Mode.ACQUIRE,first.item(),Math.min(first.quantity(),src.count()),src.id(),false);
  }
  var prefix=new Advice(previous.revision(),previous.root(),Status.PARTIAL,List.of(first),previous.missing(),previous.explored(),Map.of());
  return revalidate(index,prefix,stock,sources,table,furnace);
 }
 /** Expand the selected homogeneous alternatives back to the native captured layout order. */
 public static Optional<List<String>> bindCraft(RuleCatalog.Recipe recipe,Step step){
  if(step.mode()!=Mode.CRAFT||recipe.station().equals("furnace")||!recipe.id().equals(step.reference())||!recipe.output().equals(step.item())||recipe.count()!=step.quantity())return Optional.empty();
  var groups=new LinkedHashMap<Set<String>,String>();
  for(var ingredient:recipe.inputs())groups.putIfAbsent(ingredient.alternatives(),null);
  if(groups.size()!=step.consumed().size())return Optional.empty();
  int i=0;for(var e:groups.entrySet()){
   String chosen=step.consumed().get(i++);if(!e.getKey().contains(chosen))return Optional.empty();e.setValue(chosen);
  }
  var cells=new ArrayList<String>();
  for(var ingredient:recipe.inputs())for(int j=0;j<ingredient.count();j++)cells.add(groups.get(ingredient.alternatives()));
  return Optional.of(List.copyOf(cells));
 }
 private static final class State {
  Map<String,Integer> stock,left,held,used;List<Step> steps;
  State(Map<String,Integer> stock,Map<String,Integer> left){this.stock=new HashMap<>(stock);this.left=new HashMap<>(left);held=new HashMap<>(stock);used=new HashMap<>();steps=new ArrayList<>();}
  State copy(){var n=new State(stock,left);n.steps.addAll(steps);n.held=new HashMap<>(held);n.used=new HashMap<>(used);return n;}
  void adopt(State n){stock=n.stock;left=n.left;held=n.held;used=n.used;steps=n.steps;}
 }
 private static final class Search {
  final Index index;final Map<String,Integer> floors;final Map<String,List<Source>> sources;final boolean table,furnace;final Set<String> missing=new LinkedHashSet<>();int remaining,used;boolean limited;
  Search(Index index,List<Source> source,boolean table,boolean furnace,int budget,Map<String,Integer> floors){
   this.index=index;this.floors=floors;this.table=table;this.furnace=furnace;remaining=budget;var m=new HashMap<String,List<Source>>();
   for(var s:source)m.computeIfAbsent(s.item(),k->new ArrayList<>()).add(s);sources=m;
  }
  boolean spend(){if(remaining<=0||stopped()){limited=true;return false;}remaining--;used++;return true;}
  void missing(String key){if(missing.size()<64)missing.add(key);}
  boolean stationReady(RuleCatalog.Recipe r){return r.station().equals("furnace")?furnace:table||index.personal.contains(r.id());}
  int directRank(String key,int qty,State state){
   int held=state.stock.getOrDefault(key,0)-floors.getOrDefault(key,0);
   if(held>=qty)return 0;
   long visible=sources.getOrDefault(key,List.of()).stream().mapToLong(src->state.left.getOrDefault(src.id(),0)).sum();
   return held+visible>=qty?1:4;
  }
  // Native one-hop evidence prevents alphabetical inaccessible wood variants
  // from exhausting a bounded search before the actually held/observed species.
  int ingredientRank(String key,int qty,State state){
   if(stopped())return 4;int direct=directRank(key,qty,state);if(direct<4)return direct;
   int best=4;
   for(var r:index.byOutput.getOrDefault(key,List.of()).stream().limit(12).toList()){
    if(!stationReady(r))continue;
    int rank=0;
    for(var in:r.inputs()){
     int need=in.count()*Math.max(1,(qty+r.count()-1)/r.count());
     int available=in.alternatives().stream().mapToInt(k->directRank(k,need,state)).min().orElse(4);
     rank=Math.max(rank,available);if(rank>=4)break;
    }
    if(rank<2)best=Math.min(best,rank+2);
   }
   return best;
  }
  int recipeRank(RuleCatalog.Recipe recipe,State state){
   if(!stationReady(recipe))return 9;
   return recipe.inputs().stream().mapToInt(in->in.alternatives().stream().mapToInt(k->ingredientRank(k,in.count(),state)).min().orElse(4)).max().orElse(4);
  }
  boolean ensure(String key,int count,State state,Set<String> path,int depth){
   if(state.stock.getOrDefault(key,0)>=count)return true;
   if(!spend()||depth>=20||state.steps.size()>=64){limited=true;return false;}
   if(!path.add(key))return false;
   try {
    var base=state.copy();
    // Consume each observed source at most once in this simulated plan, with its confirmed bound.
    for(var s:sources.getOrDefault(key,List.of())){
     if(!spend())return false;
     int need=count-base.stock.getOrDefault(key,0);if(need<=0)break;
     int qty=Math.min(need,base.left.getOrDefault(s.id(),0));if(qty<=0)continue;
     base.left.merge(s.id(),-qty,Integer::sum);base.stock.merge(key,qty,Integer::sum);
     base.steps.add(new Step(Mode.ACQUIRE,key,qty,s.id(),false));
    }
    if(base.stock.getOrDefault(key,0)>=count){state.adopt(base);return true;}
    int deficit=count-base.stock.getOrDefault(key,0);
    var recipes=index.byOutput.getOrDefault(key,List.of()).stream().sorted(Comparator.<RuleCatalog.Recipe>comparingInt(r->recipeRank(r,base)).thenComparingInt(r->r.station().equals("furnace")?Math.abs(r.count()-deficit):0).thenComparing(RuleCatalog.Recipe::id)).toList();
    for(var r:recipes){
     if(!spend())return false;
     boolean heat=r.station().equals("furnace");
     if(heat&&!furnace){missing("station:furnace");continue;}
     if(!heat&&!table&&!index.personal.contains(r.id())){missing("station:table");continue;}
     var n=base.copy();boolean ok=true;
     while(n.stock.getOrDefault(key,0)<count){
      if(!spend()||n.steps.size()>=64){limited=true;return false;}
      var chosen=new ArrayList<String>();
      if(!consume(r.inputs(),0,n,path,depth,chosen)){ok=false;break;}
      n.stock.merge(key,r.count(),Integer::sum);n.steps.add(new Step(heat?Mode.SMELT:Mode.CRAFT,key,r.count(),r.id(),!heat&&!index.personal.contains(r.id()),chosen));
     }
     if(ok){state.adopt(n);return true;}
    }
    missing(key);return false;
   } finally {path.remove(key);}
  }
  boolean consume(List<RuleCatalog.Ingredient> ins,int i,State state,Set<String> path,int depth,List<String> chosen){
   if(i==ins.size())return true;if(!spend())return false;
   var in=ins.get(i);
   // Favor already held, then actually observed sources, then other recipe dependencies.
   var keys=in.alternatives().stream().sorted(Comparator.<String>comparingInt(k->ingredientRank(k,in.count(),state)).thenComparing(k->k)).toList();
   for(var k:keys){
    if(!spend())return false;
    var n=state.copy();int floor=floors.getOrDefault(k,0);
    if(floor<0||floor>64-in.count()||!ensure(k,in.count()+floor,n,path,depth+1))continue;
    int fromHeld=Math.min(in.count(),n.held.getOrDefault(k,0));if(fromHeld>0){n.held.merge(k,-fromHeld,Integer::sum);n.used.merge(k,fromHeld,Integer::sum);}
    n.stock.merge(k,-in.count(),Integer::sum);chosen.add(k);if(consume(ins,i+1,n,path,depth,chosen)){state.adopt(n);return true;}chosen.remove(chosen.size()-1);
   }return false;
  }
 }
 public static Advice plan(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,Root root,int budget){
  return plan(index,stock,sources,table,false,root,budget);
 }
 public static Advice plan(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,Root root,int budget){
  return plan(index,stock,sources,table,furnace,root,budget,Map.of());
 }
 /** Protected counts are not spendable even if a native recipe can consume them. */
 public static Advice plan(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,Root root,int budget,Map<String,Integer> floors){
  if(budget<1||budget>20000||stock.values().stream().anyMatch(x->x<0)||floors.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException();
  if(root.heldCraftOnly()){sources=List.of();furnace=false;}
  var left=new HashMap<String,Integer>();for(var s:sources)if(left.putIfAbsent(s.id(),s.count())!=null)throw new IllegalArgumentException("duplicate source");
  if(stock.getOrDefault(root.item(),0)>=root.count())return new Advice(index.revision(),root,Status.ALREADY,List.of(),Set.of(),0,Map.of());
  var state=new State(stock,left);var search=new Search(index,sources,table,furnace,budget,Map.copyOf(floors));
  boolean found=search.ensure(root.item(),root.count(),state,new HashSet<>(),0);
  if(root.heldCraftOnly()&&state.steps.size()>WorkToolAdvisor.MAX_CRAFTS)found=false;
  return new Advice(index.revision(),root,found?Status.FOUND:search.limited?Status.LIMITED:Status.NO_PLAN,found?state.steps:List.of(),search.missing,search.used,found?state.used:Map.of());
 }
 /** L0 supports progress even when a complete production chain is not yet observed.
  * Partial advice contains one executable first step toward a native dependency.
  * It does not claim that the final root can be fulfilled, or grant any task authority. */
 public static Advice incremental(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,Root root,int budget){
  var full=plan(index,stock,sources,table,furnace,root,budget);
  if(root.heldCraftOnly()||full.status()==Status.FOUND||full.status()==Status.ALREADY||Thread.currentThread().isInterrupted())return full;
  var present=new HashSet<>(stock.keySet());for(var source:sources)present.add(source.item());
  var hints=index.dependencyHints(root.item(),Math.max(1,root.count()-stock.getOrDefault(root.item(),0)),present,table,furnace);
  var candidates=hints.entrySet().stream().filter(e->stock.getOrDefault(e.getKey(),0)<e.getValue())
    .sorted(Comparator.<Map.Entry<String,Integer>>comparingInt(e->present.contains(e.getKey())?0:1).thenComparing(Map.Entry::getKey)).limit(8).toList();
  Advice best=null;int spent=full.explored();
  for(var e:candidates){
   if(Thread.currentThread().isInterrupted())return full;
   int held=stock.getOrDefault(e.getKey(),0);
   long observed=sources.stream().filter(src->src.item().equals(e.getKey())).mapToLong(Source::count).sum();
   int target=observed>0?(int)Math.min(e.getValue(),held+observed):e.getValue();
   var partial=plan(index,stock,sources,table,furnace,new Root(root.goal(),e.getKey(),target,root.preference()),Math.max(1,budget/8));
   spent+=partial.explored();
   if(partial.status()!=Status.FOUND)continue;
   if(best==null||partial.steps().size()<best.steps().size())best=partial;
  }
  return best==null?full:new Advice(index.revision(),root,Status.PARTIAL,best.steps(),full.missing(),spent,best.heldRequired());
 }
 /** Absolute held-stock targets for genuinely missing ingredients. A local
  * executable source remains preferable to a peer request; partial held
  * inventory alone does not satisfy the captured dependency quantity. */
 public static Map<String,Integer> missingMaterialTargets(Map<String,Integer> hints,Set<String> missing,Map<String,Integer> stock,List<Source> sources){
  var local=new HashSet<String>();for(var src:sources)local.add(src.item());
  var targets=new TreeMap<String,Integer>();
  for(String key:missing){
   int target=hints.getOrDefault(key,0);
   if(target>stock.getOrDefault(key,0)&&!local.contains(key))targets.put(key,target);
  }
  return Collections.unmodifiableMap(targets);
 }
 /** All obtained candidates from the declared first-feasible-per-subquery scope.
  * A shared node budget covers full and partial searches; not exhaustive over recipes. */
 public static QueryResult bounded(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,List<Root> roots,
       Map<String,Integer> floors,boolean partial,int budget,long deadline){
   if(budget<1||budget>20000||roots.size()>8||sources.size()>64)throw new IllegalArgumentException("query scope");
   if(DEADLINE.get()!=null)throw new IllegalStateException("nested deadline");
   DEADLINE.set(deadline);
   try{
     var out=new ArrayList<Advice>();int used=0,examined=0;boolean limited=false;
     for(var root:roots){
       if(stopped()||used>=budget){limited=true;break;}
       int remainingRoots=roots.size()-examined;
       int allot=Math.max(1,(budget-used)/remainingRoots);
       int fullBudget=partial?Math.max(1,allot*2/3):allot;
       var full=plan(index,stock,sources,table,furnace,root,fullBudget,floors);
       used+=full.explored();examined++;
       if(full.status()==Status.LIMITED)limited=true;
       if(stopped()){limited=true;break;}
       out.add(full);
       if(root.heldCraftOnly()||!partial||full.status()==Status.FOUND||full.status()==Status.ALREADY)continue;
       var present=new HashSet<>(stock.keySet());for(var source:sources)present.add(source.item());
       var hints=index.dependencyHints(root.item(),Math.max(1,root.count()-stock.getOrDefault(root.item(),0)),present,table,furnace);
       var candidates=hints.entrySet().stream().filter(e->stock.getOrDefault(e.getKey(),0)<e.getValue())
         .sorted(Comparator.<Map.Entry<String,Integer>>comparingInt(e->present.contains(e.getKey())?0:1).thenComparing(Map.Entry::getKey)).limit(8).toList();
       int remainder=allot-full.explored(),left=candidates.size();
       for(var e:candidates){
         if(stopped()||remainder<=0||used>=budget){limited=true;break;}
         int held=stock.getOrDefault(e.getKey(),0);
         long observed=sources.stream().filter(src->src.item().equals(e.getKey())).mapToLong(Source::count).sum();
         int target=observed>0?(int)Math.min(e.getValue(),held+observed):e.getValue();
         var q=plan(index,stock,sources,table,furnace,new Root(root.goal(),e.getKey(),target,root.preference()),Math.max(1,remainder/left),floors);
         remainder-=q.explored();used+=q.explored();left--;
         if(q.status()==Status.LIMITED)limited=true;
         if(stopped()){limited=true;break;}
         if(q.status()==Status.FOUND)out.add(new Advice(index.revision(),root,Status.PARTIAL,q.steps(),full.missing(),q.explored(),q.heldRequired()));
       }
     }
     boolean expired=stopped();
     return new QueryResult(out,used,examined,roots.size(),!limited&&!expired&&examined==roots.size(),expired);
   }finally{DEADLINE.remove();}
 }
 /** Keep multiple tool alternatives from crowding all other delegated needs out of a query. */
 public static List<Root> balancedRoots(Collection<Root> roots,int limit){
   if(limit<=0)return List.of();
   var ranked=roots.stream().sorted(Comparator.comparingInt(Root::preference).reversed().thenComparing(Root::item).thenComparing(Root::goal)).toList();
   var selected=new LinkedHashSet<Root>();var goalsSeen=new HashSet<String>();
   for(var root:ranked)if(goalsSeen.add(root.goal())&&selected.size()<limit)selected.add(root);
   for(var root:ranked)if(selected.size()<limit)selected.add(root);
   return List.copyOf(selected);
 }
 /** One result per requested root; all roots consume a fixed per-query budget. */
 public static List<Advice> advise(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,List<Root> roots,int budgetPerRoot){
  return advise(index,stock,sources,table,false,roots,budgetPerRoot);
 }
 public static List<Advice> advise(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,List<Root> roots,int budgetPerRoot){
  return advise(index,stock,sources,table,furnace,roots,budgetPerRoot,Map.of());
 }
 public static List<Advice> advise(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace,List<Root> roots,int budgetPerRoot,Map<String,Integer> floors){
  return roots.stream().limit(12).map(r->plan(index,stock,sources,table,furnace,r,budgetPerRoot,floors)).toList();
 }
}
