package skylyn.minecraft.host;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.*;
import static skylyn.minecraft.core.CapabilityRegistry.*;

/** First real migration of a native primitive to the L0 module contract.
 * The existing food adapter retains its restricted vanilla semantics. */
final class NutritionCapability {
 static final String ID="skylyn:consume_food", EFFECT="actor:nutrition";
 record Context(SkyLynMod.Actor actor,ServerLevel level){}
 record Selection(Option<Context> option,FoodExecution.Candidate food){}
 private static String target(SkyLynMod.Actor a,int slot){return a.getUUID()+":inventory:"+slot;}
 private static final class FoodModule implements CapabilityRegistry.Module<Context>{
   public String id(){return ID;}
   public List<Binding<Context>> discover(Context c){
     var out=new ArrayList<Binding<Context>>();var a=c.actor();var inv=a.inventory().stage();
     for(int i=0;i<inv.getContainerSize();i++){
       var food=FoodExecution.inspect(a,i,inv.getItem(i)).orElse(null);if(food==null)continue;
       var desc=new Descriptor(ID,target(a,i),Map.of("item:"+BuiltInRegistries.ITEM.getKey(food.expected().getItem()),1),
         Map.of(EFFECT,food.nutrition()),Set.of("actor:alive","actor:nutrition_below_16","food:exact_slot"),food.duration(),0);
       var owner=a.getUUID();
       out.add(new Binding<Context>(){
         public Descriptor descriptor(){return desc;}
         public boolean valid(Context context){
           return context.actor().getUUID().equals(owner)&&context.actor().level()==context.level()&&FoodExecution.valid(context.actor(),food);
         }
         public Receipt execute(Context context){
           var actor=context.actor();int before=actor.hunger;
           String result=FoodExecution.finish(actor,context.level(),food);
           if(result.equals("NUTRITION_OBSERVED")&&actor.hunger==Math.min(20,before+food.nutrition())&&actor.hunger>before)
             return new Receipt(Outcome.OBSERVED,result);
           if(result.equals("STALE")||result.equals("MISSING_INPUT"))return new Receipt(Outcome.REJECTED,result);
           return new Receipt(Outcome.UNCONFIRMED,result.equals("NUTRITION_OBSERVED")?"NUTRITION_UNCONFIRMED":result);
         }
       });
     }
     return List.copyOf(out);
   }
 }
 // Lazily initialize on the actual server owner thread, not the mod loading thread.
 private CapabilityRegistry<Context> registry;
 private CapabilityRegistry<Context> registry(){
   if(registry==null)registry=new CapabilityRegistry<>(List.of(new FoodModule()));
   return registry;
 }
 Optional<Selection> choose(SkyLynMod.Actor actor,ServerLevel level,int target){
   if(actor.hunger>=target||actor.level()!=level)return Optional.empty();
   var options=registry().discover(new Context(actor,level));
   var index=new HashMap<String,Option<Context>>();var candidates=new ArrayList<RestorationAdvisor.Option>();
   for(var option:options){
     var d=option.descriptor();Integer amount=d.produces().get(EFFECT);if(amount==null)continue;
     index.put(d.identity(),option);candidates.add(new RestorationAdvisor.Option(d.identity(),amount,d.duration(),true));
   }
   var best=RestorationAdvisor.choose(actor.hunger,target,20,candidates).orElse(null);
   if(best==null)return Optional.empty();
   var selected=index.get(best.id());var key=selected.descriptor().target();
   int slot=Integer.parseInt(key.substring(key.lastIndexOf(':')+1));
   var food=FoodExecution.inspect(actor,slot,actor.inventory().toolAt(slot)).orElse(null);
   return food==null?Optional.empty():Optional.of(new Selection(selected,food));
 }
 Optional<Attempt<Context>> bind(Selection selected,UUID actor,UUID task,long expires){
   var d=selected.option().descriptor();
   return registry().bind(selected.option(),new Grant(actor,task,d.id(),d.target(),expires));
 }
 Receipt finish(Attempt<Context> attempt,Selection selected,SkyLynMod.Actor actor,ServerLevel level,UUID task,long now,BooleanSupplier authority){
   var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
   boolean exact=attempt.descriptor().equals(selected.option().descriptor())&&attempt.descriptor().target().equals(target(actor,selected.food().slot()));
   boolean live=actor.isAlive()&&!actor.isRemoved()&&actor.level()==level&&level.getEntity(actor.getUUID())==actor;
   boolean valid=live&&exact&&FoodExecution.valid(actor,selected.food());
   checks.put(AdmissionPolicy.Check.RULE,state(exact&&valid));
   checks.put(AdmissionPolicy.Check.AUTHORITY,state(authority.getAsBoolean()));
   checks.put(AdmissionPolicy.Check.ACTOR,state(live));
   checks.put(AdmissionPolicy.Check.TASK,state(authority.getAsBoolean()));
   checks.put(AdmissionPolicy.Check.INTENT,state(exact&&authority.getAsBoolean()));
   checks.put(AdmissionPolicy.Check.RESOURCE,state(valid));
   checks.put(AdmissionPolicy.Check.AFFECTED_OBJECTS,state(exact&&live));
   checks.put(AdmissionPolicy.Check.OBSERVATION,state(valid));
   checks.put(AdmissionPolicy.Check.PRECONDITIONS,state(valid));
   return registry().execute(attempt,new Context(actor,level),actor.getUUID(),task,now,authority,checks);
 }
 private static AdmissionPolicy.State state(boolean v){return v?AdmissionPolicy.State.VERIFIED:AdmissionPolicy.State.DENIED;}
}
