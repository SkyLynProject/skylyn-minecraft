package skylyn.minecraft.host;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.TeamLedger;
final class TeamSession {
 private final TeamLedger ledger=new TeamLedger();
 private final Map<UUID,SkyLynMod.Actor> members=new LinkedHashMap<>();
 private final skylyn.minecraft.core.OutcomeMailbox outcomes=new skylyn.minecraft.core.OutcomeMailbox(128);
 private final MoveSession movement;
 private final Predicate<SkyLynMod.Actor> busy;
 TeamSession(MoveSession movement,Predicate<SkyLynMod.Actor> busy){this.movement=movement;this.busy=busy;}
 private boolean live(SkyLynMod.Actor a){return a.isAlive()&&!a.isRemoved()&&a.level() instanceof ServerLevel l&&l.getEntity(a.getUUID())==a;}
 boolean join(SkyLynMod.Actor a,String team){
  if(!live(a)||!ledger.join(a.getUUID(),team))return false;
  members.put(a.getUUID(),a);return true;
 }
 boolean member(SkyLynMod.Actor a){return members.get(a.getUUID())==a;}
 private void complete(UUID actor,UUID task,String state){
  if(ledger.finish(actor,task,state))outcomes.publish(task,state);
 }
 String outcome(UUID task){return outcomes.consume(task).orElse(null);}
 void release(UUID task){outcomes.release(task);}
 void cancel(UUID task){for(var a:members.values())if(ledger.active(a.getUUID()).map(t->t.id().equals(task)).orElse(false)){preempt(a);return;}}
 void preempt(SkyLynMod.Actor a){
  ledger.active(a.getUUID()).ifPresent(t->{movement.stop(a);complete(a.getUUID(),t.id(),"REVOKED");});
 }
 boolean leave(SkyLynMod.Actor a){preempt(a);members.remove(a.getUUID());return ledger.leave(a.getUUID());}
 boolean assign(String team,ServerLevel level,BlockPos target){return submit(team,level,target,false).isPresent();}
 Optional<UUID> submit(String team,ServerLevel level,BlockPos target,boolean tracked){
  for(var a:members.values()){
   if(!team.equals(ledger.team(a.getUUID()))||!live(a)||a.level()!=level||busy.test(a)
       ||!MoveSession.supported(a.blockPosition(),target))continue;
   var task=ledger.begin(a.getUUID(),target.toShortString());
   if(task.isEmpty())continue;
   if(tracked&&!outcomes.reserve(task.get().id())){complete(a.getUUID(),task.get().id(),"PAUSED_MAILBOX_FULL");return Optional.empty();}
   movement.assign(a,target);
   if(movement.active(a))return Optional.of(task.get().id());
   complete(a.getUUID(),task.get().id(),"REJECTED_"+movement.status(a));outcomes.release(task.get().id());return Optional.empty();
  }
  return Optional.empty();
 }
 void tick(){
  var it=members.entrySet().iterator();
  while(it.hasNext()){
   var a=it.next().getValue();var id=a.getUUID();
   if(!live(a)){ledger.active(id).ifPresent(t->{movement.stop(a);complete(id,t.id(),"PAUSED_MEMBER_UNAVAILABLE");});ledger.leave(id);it.remove();continue;}
   ledger.active(id).ifPresent(t->{if(!movement.active(a)){
    String status=movement.status(a);
    complete(id,t.id(),"ARRIVED".equals(status)&&a.onGround()&&a.blockPosition().toShortString().equals(t.target())?"ARRIVAL_OBSERVED":"PAUSED_"+status);
   }});
  }
 }
 String status(SkyLynMod.Actor a){var id=a.getUUID();return "team="+ledger.team(id)+" active="+ledger.active(id)+" latest="+ledger.latest(id);}
 void close(){for(var a:members.values())preempt(a);members.clear();}
}
