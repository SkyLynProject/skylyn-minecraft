package skylyn.minecraft.core;
import java.util.*;
/** L2 session-local membership and exclusive task commitments. */
public final class TeamLedger {
 public record Task(UUID id,String team,UUID actor,String target,String state){}
 private final Map<UUID,String> members=new LinkedHashMap<>();
 private final Map<UUID,Task> active=new LinkedHashMap<>(),latest=new LinkedHashMap<>();
 public boolean join(UUID actor,String team){
  if(team==null||!team.matches("[A-Za-z0-9_-]{1,32}"))return false;
  if(members.containsKey(actor))return team.equals(members.get(actor));
  if(members.size()>=128)return false;
  members.put(actor,team);return true;
 }
 public boolean leave(UUID actor){if(active.containsKey(actor))return false;return members.remove(actor)!=null;}
 public String team(UUID actor){return members.get(actor);}
 public Optional<Task> begin(UUID actor,String target){
  if(!members.containsKey(actor)||active.containsKey(actor))return Optional.empty();
  var task=new Task(UUID.randomUUID(),members.get(actor),actor,target,"COMMITTED");
  active.put(actor,task);return Optional.of(task);
 }
 public boolean finish(UUID actor,UUID id,String state){
  var t=active.get(actor);if(t==null||!t.id().equals(id))return false;
  active.remove(actor);latest.remove(actor);latest.put(actor,new Task(id,t.team(),actor,t.target(),state));
  while(latest.size()>128)latest.remove(latest.keySet().iterator().next());return true;
 }
 public Optional<Task> active(UUID actor){return Optional.ofNullable(active.get(actor));}
 public Optional<Task> latest(UUID actor){return Optional.ofNullable(latest.get(actor));}
}
