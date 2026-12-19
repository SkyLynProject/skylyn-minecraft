package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public class PlayerAidRequestSmoke {
 public static void main(String[] args){
  UUID owner=UUID.randomUUID(),other=UUID.randomUUID(),actor=UUID.randomUUID();
  for(int n:new int[]{4,16}){
   var req=new PlayerAidRequest(owner,"food",null,4,100);
   assert !req.cancel(other)&&req.open(0);
   assert req.reserve(actor,"minecraft:oak_log","materials",1,0).isEmpty();
   var c=req.reserve(actor,"minecraft:bread","food",3,0).orElseThrow();
   for(int i=1;i<n;i++)assert req.reserve(UUID.randomUUID(),"minecraft:apple","food",1,0).isEmpty();
   assert req.delivered()==0&&!req.confirm(c,other,3,3,1)&&req.delivered()==0;
   assert req.confirm(c,owner,3,3,1)&&req.remaining()==1;
   assert !req.confirm(c,owner,3,3,1)&&req.delivered()==3;
   assert req.reserve(actor,"minecraft:apple","food",2,1).isEmpty();
   var last=req.reserve(actor,"minecraft:apple","food",1,2).orElseThrow();
   req.release(last);assert !req.valid(last,2)&&req.delivered()==3;
   var retry=req.reserve(other,"minecraft:apple","food",1,3).orElseThrow();
   assert req.confirm(retry,owner,1,1,3)&&req.state()==PlayerAidRequest.State.FULFILLED;
   assert !req.open(4)&&req.delivered()==4;
  }
  var exact=new PlayerAidRequest(owner,"equipment","minecraft:iron_pickaxe",1,10);
  assert exact.reserve(actor,"minecraft:stone_pickaxe","equipment",1,0).isEmpty();
  var c=exact.reserve(actor,"minecraft:iron_pickaxe","equipment",1,0).orElseThrow();
  assert !exact.confirm(c,owner,1,0,0)&&exact.state()==PlayerAidRequest.State.UNCERTAIN;
  var cancel=new PlayerAidRequest(owner,"food",null,4,10);
  var held=cancel.reserve(actor,"minecraft:bread","food",4,0).orElseThrow();
  assert cancel.cancel(owner)&&!cancel.confirm(held,owner,4,4,1)&&cancel.delivered()==0;
  var expires=new PlayerAidRequest(owner,"food",null,4,10);
  var expired=expires.reserve(actor,"minecraft:bread","food",1,0).orElseThrow();
  assert !expires.valid(expired,11)&&expires.state()==PlayerAidRequest.State.EXPIRED;
  assert PlayerAidAdvisor.personal(5,4,4)==1;
  assert PlayerAidAdvisor.personal(2,4,4)==0;
  assert PlayerAidAdvisor.shared(10,32,5,4)==3;
  assert PlayerAidAdvisor.shared(6,32,5,4)==0;
  assert PlayerAidAdvisor.shared(20,32,0,4)==0;
  var goal=new Goal(Purpose.PLAYER_AID,"food",1,84,true,1);
  var option=new Option(WorkDirector.Kind.HAUL,"food","player-aid",false,false);
  assert allows(goal,option)&&direct(goal,option);
  assert !allows(goal,new Option(WorkDirector.Kind.HAUL,"food",null,false,false));
  for(Purpose p:Purpose.values())if(p!=Purpose.PLAYER_AID)assert !allows(new Goal(p,"food",1,84,true,1),option);
  assert DelegationProfile.FOOD.permits(goal)&&DelegationProfile.FULL.permits(goal)&&DelegationProfile.PRODUCTION.permits(goal)&&DelegationProfile.LOGISTICS.permits(goal);
  assert !DelegationProfile.EXPLORATION.permits(goal)&&!DelegationProfile.GUARD.permits(goal);
  assert !DelegationProfile.FOOD.permits(new Goal(Purpose.PLAYER_AID,"equipment",1,84,true,1));
  System.out.println("PlayerAidRequestSmoke OK");
 }
}
