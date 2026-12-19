package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class HeatDependencySmoke {
 static RuleCatalog.Ingredient in(String k,int n){return new RuleCatalog.Ingredient(Set.of(k),n);}
 public static void main(String[] ignored){
  var pick=new RuleCatalog.Recipe("native:pick",List.of(in("ingot",1),in("ingot",1),in("ingot",1),in("stick",2)),"pick",1,"table");
  var heat=new ArrayList<RuleCatalog.Recipe>();
  for(int n=1;n<=8;n++)heat.add(new RuleCatalog.Recipe("native:cook#"+n,List.of(in("ore",n),in("fuel",1)),"ingot",n,"furnace"));
  var index=new Index(new RuleCatalog("r",List.of(pick)),new RuleCatalog("small",List.of()),heat);
  var root=new Root("EQUIP:deep_pick","pick",1,80);
  var stock=Map.of("ore",3,"fuel",1,"stick",2);
  var noFurnace=plan(index,stock,List.of(),true,false,root,1200);
  assert noFurnace.status()==Status.NO_PLAN&&noFurnace.missing().contains("station:furnace");
  var first=plan(index,stock,List.of(),true,true,root,1200);
  assert first.status()==Status.FOUND:first;
  assert first.steps().size()==2:first;
  var step=first.first().orElseThrow();
  assert step.mode()==Mode.SMELT&&step.quantity()==3&&step.reference().equals("native:cook#3")&&step.consumed().equals(List.of("ore","fuel"));
  assert first.heldRequired().equals(stock):first.heldRequired();
  assert plan(index,Map.of("ore",2,"fuel",1,"stick",2),List.of(),true,true,root,1200).status()==Status.NO_PLAN;
  var source=plan(index,Map.of("fuel",1,"stick",2),List.of(new Source("warehouse-reserved","ore",3)),true,true,root,1200);
  assert source.status()==Status.FOUND&&source.first().orElseThrow().mode()==Mode.ACQUIRE;
  // Same key as both physical slots: holding only one log cannot satisfy input + fuel.
  var charcoal=new RuleCatalog.Recipe("charcoal#1",List.of(in("log",1),in("log",1)),"charcoal",1,"furnace");
  var c=new Index(new RuleCatalog("c",List.of()),new RuleCatalog("small",List.of()),List.of(charcoal));
  assert plan(c,Map.of("log",1),List.of(),false,true,new Root("fuel","charcoal",1,1),1200).status()==Status.NO_PLAN;
  assert plan(c,Map.of("log",2),List.of(),false,true,new Root("fuel","charcoal",1,1),1200).first().orElseThrow().consumed().equals(List.of("log","log"));
  System.out.println("HeatDependencySmoke OK — native-shaped thermal batches, two slots, station, finite fuel and sources");
 }
}
