package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class ProductionContinuityTest{
 private static RuleCatalog.Recipe recipe(String id,String output,int count,String input,int amount){
  return new RuleCatalog.Recipe(id,List.of(new RuleCatalog.Ingredient(Set.of(input),amount)),output,count,"personal");
 }
 public static void main(String[] args){
  // Host-independent native recipe witnesses; no game-specific scripted sequence.
  var recipes=new ArrayList<RuleCatalog.Recipe>();var choices=new TreeSet<String>();
  for(int i=0;i<40;i++){
   String plank=String.format("plank_%02d",i);choices.add(plank);
   recipes.add(recipe("conversion_"+plank,plank,4,String.format("log_%02d",i),1));
  }
  recipes.add(new RuleCatalog.Recipe("commission",List.of(new RuleCatalog.Ingredient(choices,4)),"table",1,"personal"));
  var table=new RuleCatalog("rev",recipes);var index=new Index(table,table);
  var root=new Root("FACILITY:table","table",1,105);
  var held=Map.of("log_39",1);
  var result=plan(index,held,List.of(),false,root,25);
  assert result.status()==Status.FOUND:result;
  assert result.steps().size()==2&&result.first().orElseThrow().item().equals("plank_39"):result;
  assert revalidate(index,result,held,List.of(),false,false).isPresent();
  assert revalidate(index,result,Map.of(),List.of(),false,false).isEmpty();
  var acquired=plan(index,Map.of(),List.of(new Source("visible","log_39",1)),false,root,30);
  assert acquired.status()==Status.FOUND:acquired;
  assert acquired.first().orElseThrow().mode()==Mode.ACQUIRE;
  assert ProductionContinuity.prefer(acquired,result)==result;
  var local=new LocalProductionPlan(UUID.randomUUID(),result,0);
  var after=Map.of("plank_39",4);
  assert local.advance(index,result.first().orElseThrow(),held,after,1);
  var suffix=local.continuation(index,after,List.of(),false,false,2).orElseThrow();
  assert suffix.first().orElseThrow().item().equals("table");
  assert !local.advance(index,suffix.first().orElseThrow(),after,after,3);
  assert local.advance(index,suffix.first().orElseThrow(),after,Map.of("table",1),3);
  var pick=new RuleCatalog.Recipe("tool_rule",List.of(new RuleCatalog.Ingredient(Set.of("plank_39"),3)),"pick",1,"table");
  var fullRules=new ArrayList<>(recipes);fullRules.add(pick);
  var newIndex=new Index(new RuleCatalog("rev2",fullRules),table);
  assert !newIndex.availableRecipe("pick",false,false);
  assert newIndex.availableRecipe("pick",true,false);
  var equip=new Root("EQUIP:basic_pick","pick",1,88);
  assert plan(newIndex,Map.of("plank_39",4),List.of(),false,equip,25).status()!=Status.FOUND;
  var enabled=plan(newIndex,Map.of("plank_39",4),List.of(),true,equip,25);
  assert enabled.status()==Status.FOUND&&enabled.first().orElseThrow().table();
  assert revalidate(newIndex,enabled,Map.of("plank_39",4),List.of(),false,false).isEmpty();
 }
}
