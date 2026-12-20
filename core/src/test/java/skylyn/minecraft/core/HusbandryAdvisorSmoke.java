package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class HusbandryAdvisorSmoke {
 static HusbandryAdvisor.Animal animal(UUID id,String type,boolean ready,boolean love,int x){
  return new HusbandryAdvisor.Animal(id,type,ready,love,x,64,0);
 }
 public static void main(String[] args){
  var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();
  var cow=animal(a,"cow",true,false,0);var mate=animal(b,"cow",true,false,3);
  assert HusbandryAdvisor.pairs(List.of(cow)).isEmpty();
  assert HusbandryAdvisor.pairs(List.of(cow,mate)).size()==2;
  var love=animal(b,"cow",false,true,3);
  var pairs=HusbandryAdvisor.pairs(List.of(cow,love,animal(c,"cow",true,false,2)));
  assert pairs.get(0).completing();
  assert HusbandryAdvisor.pairs(List.of(cow,animal(b,"sheep",true,false,1))).isEmpty();
  assert HusbandryAdvisor.pairs(List.of(cow,animal(b,"cow",true,false,5))).isEmpty();
  assert HusbandryAdvisor.pairs(List.of(cow,animal(b,"cow",false,false,1))).isEmpty();
  var herd=new ArrayList<HusbandryAdvisor.Animal>();
  for(int i=0;i<8;i++)herd.add(animal(UUID.randomUUID(),"cow",true,false,0));
  assert HusbandryAdvisor.pairs(herd).isEmpty();
  assert !HusbandryAdvisor.feedAllowed(15,30,10,3);
  assert !HusbandryAdvisor.feedAllowed(20,7,10,3);
  assert !HusbandryAdvisor.feedAllowed(20,8,3,3);
  assert HusbandryAdvisor.feedAllowed(20,8,4,3);
  var g=new Goal(Purpose.HUSBANDRY,"local_breeding",1,64,false,1);
  assert DelegationProfile.FULL.permits(g)&&DelegationProfile.FOOD.permits(g)&&DelegationProfile.PRODUCTION.permits(g);
  assert !DelegationProfile.LOGISTICS.permits(g)&&!DelegationProfile.EXPLORATION.permits(g)&&!DelegationProfile.GUARD.permits(g);
  assert allows(g,new Option(WorkDirector.Kind.FEED_ANIMAL,null,null,false,false));
  assert !allows(g,new Option(WorkDirector.Kind.ACQUIRE,"food",null,false,false));
  System.out.println("PASS: local pair eligibility, completing-pair priority, population cap, feed reserves and delegation");
 }
}
