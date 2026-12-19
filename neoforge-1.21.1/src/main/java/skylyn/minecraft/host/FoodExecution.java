package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import skylyn.minecraft.core.RestorationAdvisor;
/** Restricted adapter for ordinary vanilla food components, not arbitrary item-use hooks. */
final class FoodExecution {
 record Candidate(int slot,ItemStack expected,int nutrition,int duration){}
 static Optional<Candidate> inspect(SkyLynMod.Actor a,int slot,ItemStack stack){
  if(stack.isEmpty()||(stack.getItem().getClass()!=Item.class&&!stack.is(net.minecraft.world.item.Items.SWEET_BERRIES)&&!stack.is(net.minecraft.world.item.Items.CARROT)&&!stack.is(net.minecraft.world.item.Items.POTATO))||!BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft")||!stack.getComponentsPatch().isEmpty())return Optional.empty();
  var food=stack.get(DataComponents.FOOD);
  if(food==null||food.nutrition()<=0||!food.effects().isEmpty()||food.usingConvertsTo().isPresent())return Optional.empty();
  int duration=stack.getUseDuration(a);
  if(duration<=0||duration>200)return Optional.empty();
  return Optional.of(new Candidate(slot,stack.copy(),food.nutrition(),duration));
 }
 static Optional<Candidate> choose(SkyLynMod.Actor a,int target){
  var inv=a.inventory().stage();var candidates=new HashMap<String,Candidate>();var options=new ArrayList<RestorationAdvisor.Option>();
  for(int i=0;i<inv.getContainerSize();i++){
   var candidate=inspect(a,i,inv.getItem(i));if(candidate.isEmpty())continue;
   var c=candidate.get();String id=Integer.toString(i);candidates.put(id,c);
   options.add(new RestorationAdvisor.Option(id,c.nutrition(),c.duration(),true));
  }
  return RestorationAdvisor.choose(a.hunger,target,20,options).map(o->candidates.get(o.id()));
 }
 static boolean valid(SkyLynMod.Actor a,Candidate c){
  return a.isAlive()&&a.hunger<16&&a.inventory().sameTool(c.slot(),c.expected())&&inspect(a,c.slot(),a.inventory().toolAt(c.slot())).filter(x->x.nutrition()==c.nutrition()&&x.duration()==c.duration()).isPresent();
 }
 static String finish(SkyLynMod.Actor a,ServerLevel l,Candidate c){
  if(a.level()!=l||!valid(a,c))return "STALE";
  var staged=a.inventory().stage();var one=staged.removeItem(c.slot(),1);
  if(one.isEmpty())return "MISSING_INPUT";
  // Remove from actual storage before native use; do not duplicate if an external hook fails.
  a.inventory().commit(staged);
  var remainder=one.finishUsingItem(l,a);
  if(!remainder.isEmpty())return "NATIVE_EFFECT_UNCONFIRMED";
  var actual=a.inventory().stage();
  for(int i=0;i<actual.getContainerSize();i++)if(!ItemStack.matches(actual.getItem(i),staged.getItem(i)))return "INVENTORY_UNCONFIRMED";
  a.hunger=(int)Math.min(20L,(long)a.hunger+c.nutrition());
  return "NUTRITION_OBSERVED";
 }
}
