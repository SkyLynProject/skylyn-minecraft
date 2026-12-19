package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class FarmLedgerSmoke {
 public static void main(String[] args){
  var f=new FarmLedger<String>();assert !f.plant("human",1,true)&&!f.renew("human",2,true);
  assert f.prepare("plot",1,true)&&!f.prepare("plot",2,true)&&f.planted()==0;
  assert !f.plant("plot",2,false)&&f.plant("plot",2,true)&&f.planted()==1;
  assert !f.renew("plot",3,true)&&f.observe("plot",FarmLedger.Stage.MATURE,4);
  assert f.renew("plot",4,true)&&f.get("plot").orElseThrow().harvests()==1;
  assert !f.renew("plot",5,true)&&f.observe("plot",null,6)&&!f.owns("plot");
  var need=FoodSecurityAdvisor.evaluate(List.of(new FoodSecurityAdvisor.Member(10,0,false,false),new FoodSecurityAdvisor.Member(18,8,true,true)),0,0,2400,600);
  assert need.sharedNutrition()==18&&need.personalDeficit()==10&&need.desiredPlots()==4;
  assert cultivate(2,4,4).isEmpty()&&cultivate(2,4,3).orElseThrow().quantity()==1;
  var bad=new FoodSecurityAdvisor.Soil("player",true,true,true,true,true,false,false,0,1);
  var road=new FoodSecurityAdvisor.Soil("road",true,true,true,true,false,true,false,2,1);
  var dry=new FoodSecurityAdvisor.Soil("dry",true,false,true,true,false,false,false,0,1);
  var good=new FoodSecurityAdvisor.Soil("good",true,true,true,true,false,false,false,2,5);
  assert FoodSecurityAdvisor.rank(List.of(bad,road,dry,good)).equals(List.of(good));
  assert allows(cultivate(2,4,0).orElseThrow(),new Option(WorkDirector.Kind.PLANT,"food",null,false,false));
  assert !allows(cultivate(2,4,0).orElseThrow(),new Option(WorkDirector.Kind.ACQUIRE,"minerals",null,false,false));
  System.out.println("FarmLedgerSmoke OK — observed land, stage transitions, repeat renewal, demand-sized plots");
 }
}
