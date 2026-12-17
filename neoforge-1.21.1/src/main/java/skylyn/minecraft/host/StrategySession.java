package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import skylyn.minecraft.core.StrategicGoal;
final class StrategySession {
 private final TeamSession team;
 private final Map<String,StrategicGoal> goals=new LinkedHashMap<>();
 StrategySession(TeamSession team){this.team=team;}
 boolean create(String name,String group,ServerLevel level,BlockPos target){
  if(goals.size()>=128||goals.containsKey(name)||!name.matches("[A-Za-z0-9_-]{1,32}")||!group.matches("[A-Za-z0-9_-]{1,32}"))return false;
  var g=new StrategicGoal(new StrategicGoal.Intent(UUID.randomUUID(),group,level.dimension().location().toString(),target.getX(),target.getY(),target.getZ()));
  goals.put(name,g);dispatch(g,level);return true;
 }
 private void dispatch(StrategicGoal g,ServerLevel level){
  var i=g.intent();var target=new BlockPos(i.x(),i.y(),i.z());
  if(!level.hasChunkAt(target)||!level.getWorldBorder().isWithinBounds(target)){g.blocked();return;}
  var task=team.submit(i.team(),level,target,true);
  if(task.isPresent())g.admit(task.get());else g.blocked();
 }
 boolean resume(String name,ServerLevel level){
  var g=goals.get(name);
  if(g==null||!g.intent().dimension().equals(level.dimension().location().toString())||!g.resume())return false;
  dispatch(g,level);return true;
 }
 void tick(){
  for(var g:goals.values())if(g.state()==StrategicGoal.State.ACTIVE){
   var result=team.outcome(g.task());if(result!=null)g.observe(g.task(),result);
  }
 }
 boolean cancel(String name){
  var g=goals.get(name);if(g==null||g.state()==StrategicGoal.State.ACCEPTED)return false;
  if(g.state()==StrategicGoal.State.ACTIVE){team.cancel(g.task());team.release(g.task());}g.revoke();return true;
 }
 String status(String name){var g=goals.get(name);return g==null?"UNKNOWN_GOAL":g.intent()+" state="+g.state()+" task="+g.task()+" evidence="+g.evidence();}
 void close(){for(var name:goals.keySet())cancel(name);goals.clear();}
}
