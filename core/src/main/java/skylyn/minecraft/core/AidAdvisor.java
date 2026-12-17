package skylyn.minecraft.core;
import java.util.*;
/** L0 advice over disclosed stock, never grants transfer authority. */
public final class AidAdvisor {
 public record Participant(UUID id,long reserve,long minimum,long target,boolean available){
  public Participant{if(reserve<0||minimum<0||target<minimum)throw new IllegalArgumentException();}
 }
 public record Supply(UUID donor,String item,int units,int nutrition,boolean recipientCapacity){}
 public record Proposal(UUID donor,UUID recipient,String item,int units,long benefit){}
 public static List<Proposal> rank(Participant recipient,Collection<Participant> donors,Collection<Supply> supplies,int limit){
  if(limit<1||limit>64)throw new IllegalArgumentException();
  if(!recipient.available()||recipient.reserve()>=recipient.target())return List.of();
  var byId=new HashMap<UUID,Participant>();for(var d:donors)if(byId.put(d.id(),d)!=null)throw new IllegalArgumentException("duplicate donor");
  var result=new ArrayList<Proposal>();
  for(var s:supplies){
   var d=byId.get(s.donor());
   if(d==null||!d.available()||d.id().equals(recipient.id())||!s.recipientCapacity()||s.units()<=0||s.nutrition()<=0)continue;
   long spare=d.reserve()-d.minimum();if(spare<s.nutrition())continue;
   // One unit per proposal; fresh observations required before another.
   result.add(new Proposal(d.id(),recipient.id(),s.item(),1,Math.min(recipient.target()-recipient.reserve(),s.nutrition())));
  }
  return result.stream().distinct().sorted(Comparator.comparingLong(Proposal::benefit).reversed().thenComparing(Proposal::donor).thenComparing(Proposal::item)).limit(limit).toList();
 }
}
