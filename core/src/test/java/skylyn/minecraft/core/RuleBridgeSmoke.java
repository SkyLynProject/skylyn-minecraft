package skylyn.minecraft.core;
import java.util.*;
public class RuleBridgeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var i=new RuleCatalog.Ingredient(Set.of("mod:a","mod:b"),1);
  var r=new RuleCatalog.Recipe("mod:r",List.of(i,i),"mod:out",3,"mod:station");
  var cat=new RuleCatalog("r1",List.of(r));
  var all=RecipeKnowledge.expand(cat,"mod:out",4);
  check(all.complete()&&all.mechanisms().size()==4);
  check(all.mechanisms().get(0).inputs().get("mod:a")==2);
  check(all.mechanisms().get(1).inputs().size()==2);
  check(!RecipeKnowledge.expand(cat,"mod:out",3).complete());
  check(RecipeKnowledge.expand(cat,"other",1).complete());
  var candidates=new CapabilityKnowledge(all.mechanisms()).candidates("mod:out",3,Map.of("mod:b",2),Set.of("station:mod:station"));
  check(candidates.stream().anyMatch(x->x.missing().isEmpty()&&x.unresolved().isEmpty()));
  var checks=new EnumMap<AdmissionPolicy.Check,AdmissionPolicy.State>(AdmissionPolicy.Check.class);
  check(!AdmissionPolicy.evaluate(checks).allowed());
  for(var c:AdmissionPolicy.Check.values())checks.put(c,AdmissionPolicy.State.VERIFIED);
  check(AdmissionPolicy.evaluate(checks).allowed());
  checks.put(AdmissionPolicy.Check.AUTHORITY,AdmissionPolicy.State.DENIED);
  checks.remove(AdmissionPolicy.Check.AFFECTED_OBJECTS);
  var v=AdmissionPolicy.evaluate(checks);
  check(!v.allowed()&&v.denied().contains(AdmissionPolicy.Check.AUTHORITY)&&v.unknown().contains(AdmissionPolicy.Check.AFFECTED_OBJECTS));
  System.out.println("RuleBridgeSmoke OK");
 }
}
