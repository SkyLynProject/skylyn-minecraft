package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.StrategicContinuity.*;

/** Replays the logical boundary in the Stability 08 live trace, without pretending
 * that a simulated furnace receipt is a Minecraft native effect. */
public final class PaidHeatContinuitySmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static Optional<Retention> retain(SettlementCommitments.Mission m,HeatWork h,long now){
  return retainPaidHeat(m,h,now,true,true,true);
 }
 public static void main(String[] args){
  var actor=UUID.randomUUID();var peer=UUID.randomUUID();
  var commitments=new SettlementCommitments();
  var goal=new Goal(Purpose.INFRASTRUCTURE,"lighting",1,74,false,1);
  var mission=commitments.assign(actor,goal,2229).orElseThrow();
  var spec=new HeatWork.Spec("minecraft:charcoal#1","minecraft:birch_log","minecraft:birch_planks","minecraft:charcoal",1,200);
  var heat=new HeatWork(actor,mission.id(),spec,2363);
  var load=UUID.randomUUID();
  mission=commitments.observe(actor,mission.id(),load,true,0,"HEAT_LOADED_PENDING_OUTPUT").orElseThrow();
  check(mission.progress()==0&&!heat.due(2373));
  var cell=new VoxelTerrain.Cell(1,64,289);
  var project=new EngineeringProject(List.of(new EngineeringProject.Work(cell,"air","torch","torch")));
  check(retain(mission,heat,2363).isPresent());
  check(project.block(project.id(),cell,EngineeringProject.State.INVALIDATED)&&project.terminal());
  var portfolio=DelegationProfile.TECHNOLOGY.filter(List.of(new Goal(Purpose.EQUIP,"iron_pickaxe",1,80,false,1)));
  check(portfolio.stream().noneMatch(g->g.key().equals(goal.key())));
  var retention=retain(mission,heat,2373).orElseThrow();
  check(retention.matches(mission,null,goal,true)&&!retention.matches(mission,null,portfolio.get(0),true));
  check(commitments.current(peer).isEmpty()&&commitments.active().size()==1);
  var other=new SettlementCommitments.Mission(UUID.randomUUID(),peer,goal,2373,0,0,0,SettlementCommitments.State.ACTIVE,"");
  check(retain(other,heat,2373).isEmpty());
  var replaced=new SettlementCommitments.Mission(UUID.randomUUID(),actor,goal,2373,0,0,0,SettlementCommitments.State.ACTIVE,"");
  check(retain(replaced,heat,2373).isEmpty());
  for(int mask=0;mask<8;mask++){
   check(retainPaidHeat(mission,heat,2373,(mask&1)!=0,(mask&2)!=0,(mask&4)!=0).isPresent()==(mask==7));
  }
  check(!DelegationProfile.GUARD.permits(goal)&&retainPaidHeat(mission,heat,2373,true,true,DelegationProfile.GUARD.permits(goal)).isEmpty());
  check(retain(mission,heat,heat.deadline()).isPresent()&&retain(mission,heat,heat.deadline()+1).isEmpty());
  check(!heat.mayInspect(peer,mission.id(),2563)&&!heat.mayInspect(actor,replaced.id(),2563));
  check(!heat.mayInspect(actor,mission.id(),2562)&&heat.mayInspect(actor,mission.id(),2563));
  check(heat.inspect(actor,true,1,0,0,2563)==HeatWork.State.WAITING&&retain(mission,heat,2563).isPresent());
  check(heat.inspect(actor,true,0,1,0,2643)==HeatWork.State.READY&&retain(mission,heat,2643).isPresent());
  check(heat.collect(actor,1,1)&&retain(mission,heat,2643).isEmpty());
  // Retiring the vanished lighting goal does not credit a torch placement.
  check(commitments.observe(actor,mission.id(),UUID.randomUUID(),true,0,"HEAT_COLLECTED").orElseThrow().progress()==0);
  check(commitments.close(actor,mission.id(),SettlementCommitments.State.PAUSED,"portfolio removed after collection").isPresent());
  check(commitments.assign(actor,portfolio.get(0),2644).isPresent());
  var invalid=new HeatWork(actor,mission.id(),spec,2363);
  check(invalid.inspect(actor,false,0,1,0,2563)==HeatWork.State.UNKNOWN&&retain(mission,invalid,2563).isEmpty());
  var abandoned=new HeatWork(actor,mission.id(),spec,2363);abandoned.abandon();check(retain(mission,abandoned,2373).isEmpty());
  var expired=new HeatWork(actor,mission.id(),spec,2363);expired.expire(expired.deadline()+1);check(retain(mission,expired,expired.deadline()+1).isEmpty());
  var aid=new SettlementCommitments.Mission(UUID.randomUUID(),actor,new Goal(Purpose.PLAYER_AID,"food",1,80,false,1),0,0,0,0,SettlementCommitments.State.ACTIVE,"");
  check(retain(aid,new HeatWork(actor,aid.id(),spec,2363),2373).isEmpty());
  var closed=new SettlementCommitments.Mission(mission.id(),actor,goal,2229,0,0,1,SettlementCommitments.State.PAUSED,"");
  check(retain(closed,new HeatWork(actor,mission.id(),spec,2363),2373).isEmpty());
  System.out.println("PaidHeatContinuitySmoke OK: retired project, owner and mission binding, all authority combinations, deadline, native receipt and zero lighting credit");
 }
}
