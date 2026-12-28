package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
import static skylyn.minecraft.core.ProductionContinuity.*;

/** Two valid native-shaped alternatives may produce one item at different stations. */
public final class CraftOfferIdentityTest {
 private static RuleCatalog.Recipe recipe(String id,String input,int amount){
  return new RuleCatalog.Recipe(id,List.of(new RuleCatalog.Ingredient(Set.of(input),amount)),"fixture:output",1,"table");
 }
 public static void main(String[] args){
  var hand=recipe("fixture:personal_recipe","fixture:input_a",1);
  var bench=recipe("fixture:table_recipe","fixture:input_b",3);
  var secondBench=recipe("fixture:other_table_recipe","fixture:input_c",3);
  var index=new Index(new RuleCatalog("rev",List.of(hand,bench,secondBench)),new RuleCatalog("rev",List.of(hand)));
  var stock=Map.of("fixture:input_a",1,"fixture:input_b",3,"fixture:input_c",3);
  var a=new Step(Mode.CRAFT,"fixture:output",1,hand.id(),false,List.of("fixture:input_a"));
  var b=new Step(Mode.CRAFT,"fixture:output",1,bench.id(),true,List.of("fixture:input_b"));
  var c=new Step(Mode.CRAFT,"fixture:output",1,secondBench.id(),true,List.of("fixture:input_c"));
  var adviceA=new Advice("rev",new Root("goal:a",a.item(),1,10),Status.FOUND,List.of(a),Set.of(),1,Map.of());
  var adviceB=new Advice("rev",new Root("goal:b",b.item(),1,10),Status.FOUND,List.of(b),Set.of(),1,Map.of());
  assert revalidate(index,adviceA,stock,List.of(),true,false).isPresent();
  assert revalidate(index,adviceB,stock,List.of(),true,false).isPresent();
  // The old key was "rule:" + item. It collapsed both valid proposals.
  assert a.item().equals(b.item());
  String ka=craftOfferTarget(a),kb=craftOfferTarget(b),kc=craftOfferTarget(c);
  assert new HashSet<>(List.of(ka,kb,kc)).size()==3;
  assert ka.startsWith("rule:")&&kb.startsWith("rule:")&&kc.startsWith("rule:");
  assert matchesCraftOffer(a,ka,a.item(),false);
  assert matchesCraftOffer(b,kb,b.item(),true);
  assert matchesCraftOffer(c,kc,c.item(),true);
  assert !matchesCraftOffer(a,kb,a.item(),true);
  assert !matchesCraftOffer(b,ka,b.item(),false);
  assert !matchesCraftOffer(b,kb,b.item(),false);
  assert !matchesCraftOffer(a,ka,a.item(),true);
  assert !matchesCraftOffer(c,kb,c.item(),true);
  assert !matchesCraftOffer(b,kb,"fixture:other_output",true);
  assert !matchesCraftOffer(null,kb,b.item(),true);
  var acq=new Step(Mode.ACQUIRE,b.item(),1,"source",false);
  assert !matchesCraftOffer(acq,kb,b.item(),true);
  try{craftOfferTarget(acq);throw new AssertionError("not a CRAFT step");}catch(IllegalArgumentException expected){}
  // Same recipe/physical station stays one candidate; each goal carries its
  // own exact validated advice, not the other goal's ingredient choices.
  var anotherVariant=new Step(Mode.CRAFT,a.item(),1,a.reference(),false,List.of("fixture:alternate"));
  assert craftOfferTarget(anotherVariant).equals(ka);
  var oa=new WorkDirector.Offer(WorkDirector.Kind.PRODUCE,ka,90,0,true,true);
  var ob=new WorkDirector.Offer(WorkDirector.Kind.PRODUCE,kb,90,2,true,true);
  // Cooldown of one physical recipe must not suppress the other recipe.
  assert WorkDirector.choose(List.of(oa,ob),Set.of(oa.identity())).orElseThrow().offer().equals(ob);
  assert WorkDirector.choose(List.of(oa,ob),Set.of(ob.identity())).orElseThrow().offer().equals(oa);
  System.out.println("PASS: recipe/station identity, matching execution and independent cooldown");
 }
}
