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
  var checked=RecipeNeedAdvisor.repairSources(index,suffix,stock,sources,table,furnace);
  if(checked.isEmpty())return false;
  suffix=checked.get();retention=suffix.heldRequired();expires=now+200;return true;
 }
 /** Keep a blocked suffix as intent, not an executable plan. A full repair
  * renews its lifetime. A prefix alone cannot indefinitely renew it. */
 public Optional<RecipeNeedAdvisor.Advice> continuation(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,long now){
  if(now>expires||!suffix.revision().equals(index.revision()))return Optional.empty();
  if(refresh(index,stock,sources,table,furnace,now))return Optional.of(suffix);
  var prefix=RecipeNeedAdvisor.readyPrefix(index,suffix,stock,sources,table,furnace);
  if(prefix.isPresent()){
   var steps=new ArrayList<>(suffix.steps());steps.set(0,prefix.get().first().orElseThrow());
   suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),suffix.status(),steps,suffix.missing(),suffix.explored(),suffix.heldRequired());
  }
  return prefix;
 }
 /** Only a proposal generated and revalidated in this decision is supplied
  * by the host. This relation preserves the full selected tail. */
 public boolean continues(RecipeNeedAdvisor.Advice proposal){
  return proposal!=null&&suffix.revision().equals(proposal.revision())&&suffix.root().equals(proposal.root())
      &&(suffix.equals(proposal)||proposal.status()==RecipeNeedAdvisor.Status.PARTIAL&&proposal.steps().size()==1&&suffix.first().equals(proposal.first()));
 }
 /** A positively observed but smaller acquisition changes the remaining
  * quantity, not the root or completed-step count. No credit for prediction. */
 public boolean partialAcquisition(RecipeNeedAdvisor.Index index,RecipeNeedAdvisor.Step step,Map<String,Integer> before,Map<String,Integer> after,long now){
  if(!index.revision().equals(suffix.revision())||step.mode()!=RecipeNeedAdvisor.Mode.ACQUIRE||!suffix.first().filter(step::equals).isPresent())return false;
  long gain=(long)after.getOrDefault(step.item(),0)-before.getOrDefault(step.item(),0);
  if(gain<=0||gain>=step.quantity())return false;
  var steps=new ArrayList<>(suffix.steps());
  steps.set(0,new RecipeNeedAdvisor.Step(step.mode(),step.item(),step.quantity()-(int)gain,step.reference(),false));
  var keep=new HashMap<String,Integer>();
  for(var next:steps){
   var effect=RecipeNeedAdvisor.action(index,next);if(effect.isEmpty())return false;
   effect.get().consumes().forEach((k,n)->keep.merge(k,n,Integer::sum));
  }
  keep.replaceAll((k,n)->Math.min(n,after.getOrDefault(k,0)));retention=Map.copyOf(keep);
  suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),suffix.status(),steps,suffix.missing(),suffix.explored(),retention);
  expires=now+200;return true;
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
