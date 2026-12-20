package skylyn.minecraft.core;
import java.util.*;

/** L3 local intent bookkeeping. L0 validates proposals; L3 owns this chosen suffix.
 * It never replays native calls or claims that predicted output has been received. */
public final class LocalProductionPlan {
 private final UUID mission;
 private RecipeNeedAdvisor.Advice suffix;
 private long expires;
 private Map<String,Integer> retention;
 public LocalProductionPlan(UUID mission,RecipeNeedAdvisor.Advice chosen,long now){
  this.mission=Objects.requireNonNull(mission);suffix=Objects.requireNonNull(chosen);
  retention=chosen.heldRequired();expires=now+200;
 }
 public boolean matches(UUID mission){return this.mission.equals(mission);}
 public boolean live(UUID mission,long now){return matches(mission)&&now<=expires;}
 public RecipeNeedAdvisor.Advice suffix(){return suffix;}
 public int keep(String item,int actual){return Math.min(actual,retention.getOrDefault(item,0));}
 public boolean refresh(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,long now){
  var checked=RecipeNeedAdvisor.revalidate(index,suffix,stock,sources,table,furnace);
  if(checked.isEmpty())return false;
  suffix=checked.get();retention=suffix.heldRequired();expires=now+200;return true;
 }
 /** Advance only if the exact chosen step and actual stock effects agree.
  * A heat-load receipt or an incomplete acquisition is not a successful step. */
 public boolean advance(RecipeNeedAdvisor.Index index,RecipeNeedAdvisor.Step step,Map<String,Integer> before,Map<String,Integer> after,long now){
  if(!index.revision().equals(suffix.revision())||!suffix.first().filter(step::equals).isPresent())return false;
  var effect=RecipeNeedAdvisor.action(index,step);
  if(effect.isEmpty()||!CapabilitySequence.observed(effect.get(),before,after))return false;
  var tail=suffix.steps().subList(1,suffix.steps().size());
  // Protect just the actual on-hand amounts that future steps consume, including newly produced intermediates.
  var keep=new HashMap<String,Integer>();
  for(var next:tail){
   var a=RecipeNeedAdvisor.action(index,next);if(a.isEmpty())return false;
   a.get().consumes().forEach((k,v)->keep.merge(k,v,Integer::sum));
  }
  keep.replaceAll((k,v)->Math.min(v,after.getOrDefault(k,0)));
  retention=Map.copyOf(keep);
  suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),suffix.status(),tail,suffix.missing(),suffix.explored(),retention);
  expires=now+200;return true;
 }
}
