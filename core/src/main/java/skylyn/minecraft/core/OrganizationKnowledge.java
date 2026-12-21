package skylyn.minecraft.core;
import java.util.*;
import java.util.function.Predicate;
/** Group-owned publication and detached query. Peer stock remains advisory. */
public final class OrganizationKnowledge {
 public record Member(UUID actor,UUID generation,long at,Map<String,Integer> transferable){
   public Member{Objects.requireNonNull(actor);Objects.requireNonNull(generation);transferable=Map.copyOf(transferable);
     if(at<0||transferable.values().stream().anyMatch(n->n<0))throw new IllegalArgumentException();}
 }
 private final Map<UUID,Member> members=new HashMap<>();
 public boolean publish(Member observation){
   var old=members.get(observation.actor());
   if(old!=null&&(!old.generation().equals(observation.generation())||old.at()>observation.at()))return false;
   if(old==null&&members.size()>=128)return false;
   members.put(observation.actor(),observation);return true;
 }
 public void remove(UUID actor,UUID generation){members.computeIfPresent(actor,(k,v)->v.generation().equals(generation)?null:v);}
 public List<Member> query(UUID requester,String item,long now,long age,Predicate<UUID> allowed){
   return members.values().stream().filter(m->!m.actor().equals(requester)&&allowed.test(m.actor())&&now>=m.at()&&now-m.at()<=age
     &&m.transferable().getOrDefault(item,0)>0).sorted(Comparator.comparing(Member::actor)).toList();
 }
}
