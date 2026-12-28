package skylyn.minecraft.core;
import java.util.*;

/** L3 local intent bookkeeping. L0 validates proposals; L3 owns this chosen suffix.
 * It never replays native calls or claims that predicted output has been received. */
public final class LocalProductionPlan {
 private final UUID mission;
 private RecipeNeedAdvisor.Advice suffix;
 private long expires;
 private Map<String,Integer> retention;
 private UUID heatBatch;private RecipeNeedAdvisor.Step heatStep;
 public LocalProductionPlan(UUID mission,RecipeNeedAdvisor.Advice chosen,long now){
  this.mission=Objects.requireNonNull(mission);suffix=Objects.requireNonNull(chosen);
  retention=chosen.heldRequired();expires=now+200;
 }
 public boolean matches(UUID mission){return this.mission.equals(mission);}
 public boolean live(UUID mission,long now){return matches(mission)&&now<=expires;}
 public RecipeNeedAdvisor.Advice suffix(){return suffix;}
 public int keep(String item,int actual){return Math.min(actual,retention.getOrDefault(item,0));}
 /** Only a current, admitted root with the same demand may change ranking
  * metadata. No task or lifetime is renewed by priority changes. */
 public boolean rebindRoot(UUID mission,RecipeNeedAdvisor.Root root,long now){
  if(!live(mission,now)||!suffix.root().sameDemand(root))return false;
  if(!suffix.root().equals(root))
   suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),root,suffix.status(),suffix.steps(),suffix.missing(),suffix.explored(),suffix.heldRequired());
  return true;
 }
 public boolean refresh(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,long now){
  if(heatBatch!=null||now>expires||!index.revision().equals(suffix.revision()))return false;
  if(stock.getOrDefault(suffix.root().item(),0)>=suffix.root().count()){
   // The root is currently held, but this observation is not a task effect.
   // Do not publish the obsolete plan or extend its lifetime.
   suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),RecipeNeedAdvisor.Status.ALREADY,List.of(),Set.of(),suffix.explored(),Map.of());
   retention=Map.of();return false;
  }
  // An interruption or other authorized task may leave real ingredients
  // already held. Reconcile material need only; this is not advance() and
  // cannot credit a mission or renew the plan without actual L0 validation.
  var reconciled=RecipeNeedAdvisor.reconcileHeld(index,suffix,stock);
  if(reconciled.isPresent()){suffix=reconciled.get();retention=suffix.heldRequired();}
  var checked=RecipeNeedAdvisor.repairSources(index,suffix,stock,sources,table,furnace);
  if(checked.isEmpty())return false;
  suffix=checked.get();retention=suffix.heldRequired();expires=now+200;return true;
 }
 /** Keep a blocked suffix as intent, not an executable plan. A full repair
  * renews its lifetime. A prefix alone cannot indefinitely renew it. */
 public Optional<RecipeNeedAdvisor.Advice> continuation(RecipeNeedAdvisor.Index index,Map<String,Integer> stock,List<RecipeNeedAdvisor.Source> sources,boolean table,boolean furnace,long now){
  if(heatBatch!=null||now>expires||!suffix.revision().equals(index.revision()))return Optional.empty();
  if(refresh(index,stock,sources,table,furnace,now))return Optional.of(suffix);
  var prefix=RecipeNeedAdvisor.readyPrefix(index,suffix,stock,sources,table,furnace);
  if(prefix.isPresent()){
   var steps=new ArrayList<>(suffix.steps());var prior=steps.get(0);var first=prefix.get().first().orElseThrow();
   // A smaller evidenced source is only a first leg. Preserve the quantity
   // still owed to the selected suffix, without granting acquisition credit.
   if(prior.mode()==RecipeNeedAdvisor.Mode.ACQUIRE&&first.quantity()<prior.quantity()){
    if(steps.size()>=64)return Optional.empty();
    steps.add(1,new RecipeNeedAdvisor.Step(prior.mode(),prior.item(),prior.quantity()-first.quantity(),prior.reference(),false));
   }
   steps.set(0,first);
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
  if(heatBatch!=null||!index.revision().equals(suffix.revision())||step.mode()!=RecipeNeedAdvisor.Mode.ACQUIRE||!suffix.first().filter(step::equals).isPresent())return false;
  long gain=(long)after.getOrDefault(step.item(),0)-before.getOrDefault(step.item(),0);
  if(gain<=0||gain>=step.quantity())return false;
  var steps=new ArrayList<>(suffix.steps());
  steps.set(0,new RecipeNeedAdvisor.Step(step.mode(),step.item(),step.quantity()-(int)gain,step.reference(),false));
  if(!updateRetention(index,steps,after))return false;
  suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),suffix.status(),steps,suffix.missing(),suffix.explored(),retention);
  expires=now+200;return true;
 }
 /** Load and collection are separate verified effects of the same batch.
  * Loading consumes inputs but does not produce anything in actor stock. */
 public boolean heatLoaded(RecipeNeedAdvisor.Index index,RecipeNeedAdvisor.Step step,HeatWork work,
                           Map<String,Integer> before,Map<String,Integer> after,long now){
  if(heatBatch!=null||!matches(work.mission())||!index.revision().equals(suffix.revision())
     ||step.mode()!=RecipeNeedAdvisor.Mode.SMELT||!suffix.first().filter(step::equals).isPresent()
     ||work.state()!=HeatWork.State.WAITING)return false;
  var spec=work.spec();var action=RecipeNeedAdvisor.action(index,step);
  if(action.isEmpty()||!spec.recipe().equals(step.reference())||!spec.output().equals(step.item())||spec.quantity()!=step.quantity())return false;
  var inputs=new HashMap<String,Integer>();inputs.merge(spec.input(),spec.quantity(),Integer::sum);inputs.merge(spec.fuel(),1,Integer::sum);
  if(!inputs.equals(action.get().consumes()))return false;
  for(var entry:inputs.entrySet())
    if(before.getOrDefault(entry.getKey(),0)-after.getOrDefault(entry.getKey(),0)!=entry.getValue())return false;
  if(!inputs.containsKey(step.item())&&after.getOrDefault(step.item(),0)!=before.getOrDefault(step.item(),0))return false;
  if(!updateRetention(index,suffix.steps().subList(1,suffix.steps().size()),after))return false;
  heatBatch=work.id();heatStep=step;expires=Math.max(expires,work.deadline());
  return true;
 }
 /** Native batch owner has confirmed output removal and inventory increase.
  * Recheck exact identity and receipt; no second input debit at collection. */
 public boolean heatCollected(RecipeNeedAdvisor.Index index,HeatWork work,Map<String,Integer> after,long now){
  if(heatBatch==null||!heatBatch.equals(work.id())||!matches(work.mission())||work.state()!=HeatWork.State.COLLECTED
     ||!index.revision().equals(suffix.revision())||!suffix.first().filter(heatStep::equals).isPresent()
     ||after.getOrDefault(heatStep.item(),0)<heatStep.quantity())return false;
  if(!advanceTail(index,suffix.steps().subList(1,suffix.steps().size()),after,now))return false;
  heatBatch=null;heatStep=null;return true;
 }
 public boolean waitingHeat(UUID batch){return batch!=null&&batch.equals(heatBatch);}
 private boolean updateRetention(RecipeNeedAdvisor.Index index,List<RecipeNeedAdvisor.Step> steps,Map<String,Integer> after){
  var keep=new HashMap<String,Integer>();
  for(var next:steps){
   var a=RecipeNeedAdvisor.action(index,next);if(a.isEmpty())return false;
   a.get().consumes().forEach((k,v)->keep.merge(k,v,Integer::sum));
  }
  keep.replaceAll((k,v)->Math.min(v,after.getOrDefault(k,0)));retention=Map.copyOf(keep);return true;
 }
 private boolean advanceTail(RecipeNeedAdvisor.Index index,List<RecipeNeedAdvisor.Step> tail,Map<String,Integer> after,long now){
  if(!updateRetention(index,tail,after))return false;
  suffix=new RecipeNeedAdvisor.Advice(suffix.revision(),suffix.root(),suffix.status(),tail,suffix.missing(),suffix.explored(),retention);
  expires=now+200;return true;
 }
 /** Advance only if the exact chosen step and actual stock effects agree.
  * A heat-load receipt or an incomplete acquisition is not a successful step. */
 public boolean advance(RecipeNeedAdvisor.Index index,RecipeNeedAdvisor.Step step,Map<String,Integer> before,Map<String,Integer> after,long now){
  if(heatBatch!=null||step.mode()==RecipeNeedAdvisor.Mode.SMELT||!index.revision().equals(suffix.revision())||!suffix.first().filter(step::equals).isPresent())return false;
  var effect=RecipeNeedAdvisor.action(index,step);
  if(effect.isEmpty()||!CapabilitySequence.observed(effect.get(),before,after))return false;
  var tail=suffix.steps().subList(1,suffix.steps().size());
  if(step.mode()==RecipeNeedAdvisor.Mode.ACQUIRE){
   // The confirmed action may yield more than its selected fragment (e.g.
   // a pickup). Apply only actual surplus to immediately following
   // acquisitions of that same item; never skip a recipe or other item.
   long surplus=(long)after.getOrDefault(step.item(),0)-before.getOrDefault(step.item(),0)-step.quantity();
   int skip=0;
   while(surplus>0&&skip<tail.size()){
    var next=tail.get(skip);
    if(next.mode()!=RecipeNeedAdvisor.Mode.ACQUIRE||!next.item().equals(step.item()))break;
    if(surplus<next.quantity()){
     var revised=new ArrayList<>(tail.subList(skip,tail.size()));
     revised.set(0,new RecipeNeedAdvisor.Step(next.mode(),next.item(),next.quantity()-(int)surplus,next.reference(),false));
     return advanceTail(index,revised,after,now);
    }
    surplus-=next.quantity();skip++;
   }
   tail=tail.subList(skip,tail.size());
  }
  return advanceTail(index,tail,after,now);
 }
}
