package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
/** Ranking of already validated L0 alternatives, not plan execution or authorization. */
public final class ProductionContinuity {
 private ProductionContinuity(){}
 /** One ordinary crafting candidate identifies the actual native recipe and
  * its station type, not just the item it produces. Native item and recipe
  * identifiers do not contain '|'. Concrete ingredient alternatives remain
  * bound to each goal's own validated Advice. */
 public static String craftOfferTarget(Step step){
  if(step.mode()!=Mode.CRAFT)throw new IllegalArgumentException("not a craft step");
  return "rule:"+step.item()+"|"+step.reference()+"|"+(step.table()?"table":"personal");
 }
 public static boolean matchesCraftOffer(Step step,String target,String item,boolean tableSite){
  return step!=null&&step.mode()==Mode.CRAFT&&step.item().equals(item)&&step.table()==tableSite
      &&craftOfferTarget(step).equals(target);
 }
 /** Memoize positive and negative checks for exactly one detached decision
  * snapshot. Never reuse this validation at a later tick or native commit. */
 public static final class DecisionValidation {
  private final Index index;private final Map<String,Integer> stock;private final List<Source> sources;
  private final boolean table,furnace;
  // The same detached proposal object is scanned twice by the caller.
  private final Map<Advice,Optional<Advice>> checked=new IdentityHashMap<>();
  public DecisionValidation(Index index,Map<String,Integer> stock,List<Source> sources,boolean table,boolean furnace){
   this.index=Objects.requireNonNull(index);this.stock=Map.copyOf(stock);this.sources=List.copyOf(sources);
   this.table=table;this.furnace=furnace;
  }
  public Optional<Advice> check(Advice previous){
   return checked.computeIfAbsent(previous,a->RecipeNeedAdvisor.revalidate(index,a,stock,sources,table,furnace));
  }
 }
 /** Match the current candidate's material demand, not stale ranking metadata.
  * The caller supplies only roots admitted for this decision. */
 public static Optional<Root> currentRoot(Collection<Root> admitted,Root previous){
  if(previous==null)return Optional.empty();
  return admitted.stream().filter(previous::sameDemand).max(Comparator.comparingInt(Root::preference));
 }
 public static Advice prefer(Advice a,Advice b){
  if(a.status()!=b.status())return a.status()==Status.FOUND?a:b;
  // An immediately executable craft/heat step uses stock already in hand.
  // Compare only alternatives for the same delegated goal after native revalidation.
  boolean x=a.first().map(s->s.mode()!=Mode.ACQUIRE).orElse(false);
  boolean y=b.first().map(s->s.mode()!=Mode.ACQUIRE).orElse(false);
  if(x!=y)return x?a:b;
  return a.steps().size()<=b.steps().size()?a:b;
 }
}
