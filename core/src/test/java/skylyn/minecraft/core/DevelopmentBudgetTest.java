package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.DevelopmentBudget.*;

public final class DevelopmentBudgetTest {
 private static Goal goal(Purpose p,String s){return new Goal(p,s,1,76,false,32,64);}
 private static UUID actor(int i){return new UUID(0,i);}
 public static void main(String[] args){
  int cases=0;
  for(int n=1;n<=16;n++)for(boolean table:new boolean[]{false,true})for(int basic=0;basic<=n;basic++)for(int ore=0;ore<=basic;ore++)for(int hungry=0;hungry<=n;hungry++){
   var b=assess(n,table,basic,ore,hungry);cases++;
   assert b.stage()==(!table||basic==0?Stage.FOUNDATION:ore==0?Stage.STONE:Stage.ESTABLISHED);
   assert b.foodPressure()==(hungry>=(n+3)/4);
   assert b.limits().values().stream().allMatch(x->x>=0);
   for(int cap:b.limits().values())assert cap<=n;
   assert b.limits().get(Lane.MINING)<=basic;
   assert b.limits().get(Lane.FOUNDATIONS)>=1&&b.limits().get(Lane.FOOD)>=1;
   assert b.limits().get(Lane.EXPLORATION)>=1;
   if(b.stage()==Stage.FOUNDATION)assert b.limits().get(Lane.ADVANCED)==0;
   for(int existing=0;existing<=4;existing++){
    int target=b.plotTarget(16,existing);assert target>=existing&&target<=16;
    if(b.stage()!=Stage.ESTABLISHED||b.foodPressure())assert target==Math.max(2,existing);
    else assert target==16;
    assert b.plotTarget(existing,existing)==existing;
   }
   assert b.focus(goal(Purpose.SUPPLY,"food")).priority()==(b.foodPressure()?90:76);
   assert b.cultivationPriority(99,true)==99;
  }
  var board=new SettlementCommitments();var initial=assess(4,false,0,0,0);
  var wood=goal(Purpose.SUPPLY,"materials");var table=goal(Purpose.FACILITY,"table");var pick=goal(Purpose.EQUIP,"basic_pick");
  var mine=goal(Purpose.SUPPLY,"minerals");var furnace=goal(Purpose.FACILITY,"furnace");var food=goal(Purpose.SUPPLY,"food");
  var farm=goal(Purpose.CULTIVATE,"food");var breeding=goal(Purpose.HUSBANDRY,"local_breeding");var escape=goal(Purpose.INFRASTRUCTURE,"escape");
  var aid=goal(Purpose.PLAYER_AID,"food");var bucket=goal(Purpose.EQUIP,"bucket");
  var all=List.of(wood,table,pick,mine,furnace,food,farm,breeding,escape,aid,bucket);
  assert board.developmentBudget(initial);assert !board.developmentBudget(initial);
  board.workPool().publish(all,1);
  assert board.assign(actor(1),wood,1).isPresent();assert board.assign(actor(2),table,1).isPresent();
  assert !board.available(pick)&&board.assign(actor(3),pick,1).isEmpty();
  assert !board.available(mine)&&!board.available(furnace)&&!board.available(bucket);
  assert board.available(food)&&board.available(escape)&&board.available(aid);
  assert board.assign(actor(3),farm,1).isPresent();assert !board.available(breeding);
  var woodMission=board.current(actor(1)).orElseThrow();var oldDuty=board.workPool().duty(actor(1)).orElseThrow();
  // Stage/pressure changes never revoke active missions or mutate the work pool.
  assert board.developmentBudget(assess(4,true,1,1,4));
  assert board.current(actor(1)).orElseThrow().equals(woodMission);
  assert board.workPool().duty(actor(1)).orElseThrow().equals(oldDuty);
  assert board.assign(actor(4),mine,2).isPresent();assert !board.available(furnace);
  assert board.developmentBudget(initial);assert board.current(actor(4)).isPresent();
  assert board.observe(actor(4),board.current(actor(4)).orElseThrow().id(),UUID.randomUUID(),true,1,"native result").isPresent();
  assert board.close(actor(1),woodMission.id(),SettlementCommitments.State.PAUSED,"local failure",3,SettlementWorkPool.PausePolicy.RECOVER_LOCAL).isPresent();
  assert board.available(pick);
  assert board.developmentBudget(null);assert board.available(furnace)&&board.available(bucket); // specialist / legacy policy
  assert lane(goal(Purpose.FACILITY,"materials#2")).orElseThrow()==Lane.FOUNDATIONS;
  assert lane(goal(Purpose.INFRASTRUCTURE,"shelter")).orElseThrow()==Lane.BUILDING;
  assert lane(escape).isEmpty()&&lane(aid).isEmpty();
  assert lane(goal(Purpose.EQUIP,"shield")).orElseThrow()==Lane.DEFENSE;
  System.out.println("DevelopmentBudgetTest PASS: "+cases+" population/evidence cases; shared lanes, pressure, active duty, recovery and legacy checks");
 }
}
