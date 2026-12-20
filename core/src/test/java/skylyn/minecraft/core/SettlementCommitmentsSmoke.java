package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class SettlementCommitmentsSmoke {
 public static void main(String[] args){
  // L0: demand changes with real requirements, not an arbitrary stock floor.
  assert new Demand(8,12,5).deficit()==1;
  assert new Demand(8,12,3).surplus()==1;
  assert excess(4,1,16)==3 && excess(1,1,16)==0;
  assert foodUnits(4,4,nutritionNeed(18,8))==2;
  var goals=portfolio(4,Set.of("table","materials"),Map.of("materials",0),Set.of("materials"));
  var supply=goals.stream().filter(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("materials")).findFirst().orElseThrow();
  assert supply.delivery()&&supply.quantity()==4;
  assert portfolio(4,Set.of("materials"),Map.of("materials",8),Set.of()).stream().noneMatch(g->g.purpose()==Purpose.SUPPLY&&g.subject().equals("materials"));
  var pick=new Option(WorkDirector.Kind.PICKUP,"materials",null,false,false);
  var mine=new Option(WorkDirector.Kind.ACQUIRE,"materials",null,false,false);
  var deposit=new Option(WorkDirector.Kind.HAUL,"materials",null,false,false);
  var take=new Option(WorkDirector.Kind.HAUL,"materials",null,true,false);
  var unrelated=new Option(WorkDirector.Kind.FACILITY,"food",null,false,false);
  var eat=new Option(WorkDirector.Kind.EAT,null,null,false,false);
  assert allows(supply,mine)&&allows(supply,pick)&&allows(supply,deposit)&&allows(supply,eat);
  assert !allows(supply,take)&&!allows(supply,unrelated);
  assert !direct(supply,eat);
  var board=new SettlementCommitments();UUID actor=UUID.randomUUID();
  var m=board.assign(actor,supply,1).orElseThrow();
  assert board.assign(actor,supply,2).isEmpty();
  var intent=UUID.randomUUID();assert board.observe(actor,m.id(),intent,true,0,"mined and retrieved").isPresent();
  assert board.current(actor).orElseThrow().id().equals(m.id());
  assert board.close(actor,m.id(),SettlementCommitments.State.ACCEPTED,"not delivered").isEmpty();
  assert board.observe(actor,m.id(),intent,true,4,"duplicate effect").isEmpty();
  assert board.observe(actor,m.id(),UUID.randomUUID(),true,2,"actual deposit").orElseThrow().progress()==2;
  assert board.observe(actor,m.id(),UUID.randomUUID(),false,1,"unconfirmed").isEmpty();
  assert board.observe(actor,m.id(),UUID.randomUUID(),false,0,"blocked").orElseThrow().progress()==2;
  assert board.observe(actor,m.id(),UUID.randomUUID(),true,2,"actual deposit").orElseThrow().progress()==4;
  assert board.close(actor,m.id(),SettlementCommitments.State.ACCEPTED,"confirmed").isPresent();
  var next=board.assign(actor,supply,10).orElseThrow();
  assert !next.id().equals(m.id());
  assert board.observe(actor,m.id(),UUID.randomUUID(),true,4,"stale").isEmpty();
  assert board.close(actor,next.id(),SettlementCommitments.State.PAUSED,"blocked").isPresent();
  assert board.history().size()==2&&board.history().get(0).progress()==4;
  // 4/16 actors: exactly one facility commitment, independent other goals, no forced takeover.
  for(int n:List.of(4,16)){
   var b=new SettlementCommitments();
   var f=portfolio(n,Set.of(),Map.of(),Set.of()).stream().filter(g->g.purpose()==Purpose.FACILITY&&g.subject().equals("table")).findFirst().orElseThrow();
   var members=new ArrayList<UUID>();for(int i=0;i<n;i++)members.add(UUID.randomUUID());
   int assigned=0;for(var a:members)if(b.assign(a,f,1).isPresent())assigned++;
   assert assigned==1;assert b.facilityAssigned("table",members.get(1));
   var survey=portfolio(n,Set.of(),Map.of(),Set.of()).stream().filter(g->g.purpose()==Purpose.SURVEY).findFirst().orElseThrow();
   int surveyAssigned=0;
    for(int i=1;i<n;i++)if(b.assign(members.get(i),survey,2).isPresent())surveyAssigned++;
    assert surveyAssigned==Math.min(n-1,survey.concurrency());
    assert b.assigned(survey)==surveyAssigned;
   // An assistance request cannot take a busy actor, and is attached to a live parent.
   assert b.request(members.get(0),survey.key(),3,20);
   assert b.requested(survey,3);
   var helper=b.current(members.get(1)).orElseThrow();
   assert b.claimSupport(helper,4).size()==1;
   assert !b.requested(survey,4);
   assert b.current(members.get(0)).orElseThrow().goal().equals(f);
   assert b.current(members.get(1)).orElseThrow().id().equals(helper.id());
  }
  System.out.println("SettlementCommitmentsSmoke OK");
 }
}
