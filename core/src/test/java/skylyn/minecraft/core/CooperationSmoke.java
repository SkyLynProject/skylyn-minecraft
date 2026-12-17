package skylyn.minecraft.core;
import java.util.*;
public class CooperationSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var l=new CooperationLedger();var a=UUID.randomUUID();var h=UUID.randomUUID();var stranger=UUID.randomUUID();var id=UUID.randomUUID();
  var terms=new CooperationLedger.Terms(id,a,h,CooperationLedger.Kind.OFFER,"world","share supplies",Map.of("food",3L),Set.of("chest"),10);
  check(!l.propose(stranger,terms,1)&&l.propose(a,terms,1)&&!l.propose(a,terms,1));
  check(!l.current(id,1,"world",1)&&!l.respond(stranger,id,1,true,2));
  check(l.respond(h,id,1,true,2)&&l.current(id,2,"world",2)&&!l.current(id,2,"other",2));
  check(!l.respond(h,id,1,true,2));
  var contributions=new ContributionLedger();
  var e=new ContributionLedger.Effect(UUID.randomUUID(),id,"world","food",1,Optional.of(h),ContributionLedger.Attribution.CONFIRMED,List.of(new Knowledge.Evidence("fixture",Knowledge.Kind.OBSERVATION,"transfer observed",2)));
  check(contributions.record(e,l)&&!contributions.record(e,l));
  check(!l.withdraw(stranger,id,2)&&l.withdraw(h,id,2)&&!l.current(id,2,"world",3));
  check(contributions.snapshot().size()==1);
  var id2=UUID.randomUUID();check(l.propose(h,new CooperationLedger.Terms(id2,h,a,CooperationLedger.Kind.REQUEST,"world","assist",Map.of(),Set.of(),4),3));
  l.expire(5);check(l.get(id2).orElseThrow().status()==CooperationLedger.Status.EXPIRED&&!l.respond(a,id2,1,true,5));
  System.out.println("CooperationSmoke OK");
 }
}
