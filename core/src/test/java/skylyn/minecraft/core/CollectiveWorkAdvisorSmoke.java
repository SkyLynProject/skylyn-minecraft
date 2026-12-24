package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import static skylyn.minecraft.core.CollectiveWorkAdvisor.*;
public final class CollectiveWorkAdvisorSmoke {
 static Bid bid(Goal g,int readiness,double value){return new Bid(g,readiness,value,false,0);}
 public static void main(String[] args){
  var opening=coverage(16,0,0,0,false,0);
  var known=coverage(16,24,6,3,true,3000);
  assert opening.basic()==4&&opening.iron()==0&&opening.armed()==4&&opening.survey()==4;
  assert upgradeCoverage(opening,true,true,true)==1;
  assert upgradeCoverage(opening,false,true,true)==0;
  assert upgradeCoverage(opening,true,false,true)==0;
  assert upgradeCoverage(opening,true,true,false)==0;
  assert upgradeCoverage(known,true,true,true)==known.iron();
  assert known.basic()>opening.basic()&&known.iron()>0&&known.armed()>opening.armed()&&known.survey()<opening.survey();
  var shared=Map.of("materials",2,"food",0);
  var inbound=Map.of("materials",10);
  var projected=projected(shared,inbound);
  assert projected.get("materials")==12&&shared.get("materials")==2;
  assert portfolio(16,Set.of("materials"),projected,Set.of("materials"),Set.of(),Map.of("materials",10)).stream().noneMatch(g->g.key().equals("SUPPLY:materials"));
  assert portfolio(16,Set.of("materials"),projected,Set.of("materials"),Set.of(),Map.of("materials",10)).stream().anyMatch(g->g.key().equals("DELIVER:materials"));
  var wood=new Goal(Purpose.SUPPLY,"materials",4,72,false,6,24);
  var farm=new Goal(Purpose.CULTIVATE,"food",2,79,false,4,16);
  var survey=new Goal(Purpose.SURVEY,"frontier",1,opening.surveyPriority(),false,opening.survey());
  var tools=new Goal(Purpose.EQUIP,"basic_pick",1,88,false,4,4);
  var facility=new Goal(Purpose.FACILITY,"table",1,105,false,1);
  var haul=new Goal(Purpose.DELIVER,"materials",1,95,true,16);
  var bids=List.of(bid(wood,2,80),bid(farm,2,55),bid(survey,2,18),bid(tools,1,70),bid(facility,1,80),bid(haul,2,75));
  assert rank(List.of(bid(wood,2,80),bid(survey,2,18)),List.of(wood,wood),16).get(0).bid().goal().equals(survey);
  assert rank(List.of(bid(wood,2,80)),List.of(wood,wood),16).get(0).bid().goal().equals(wood);
  assert rank(List.of(),List.of(),16).isEmpty();
  for(int n:List.of(4,16)){
    var board=new SettlementCommitments();
    for(int i=0;i<n;i++){
      var eligible=bids.stream().filter(b->board.available(b.goal())).toList();
      var selected=rank(eligible,board.active().stream().map(SettlementCommitments.Mission::goal).toList(),n);
      if(!selected.isEmpty())assert board.assign(UUID.randomUUID(),selected.get(0).bid().goal(),i).isPresent();
    }
    var counts=workload(board.active().stream().map(SettlementCommitments.Mission::goal).toList());
    assert board.active().size()==n;
    assert board.assigned(facility)<=1&&board.assigned(survey)<=opening.survey()&&board.assigned(tools)<=4;
    assert counts.size()>=3;
    if(n==16)assert counts.containsKey("exploration")&&counts.containsKey("cultivation")&&counts.containsKey("equipment")&&counts.containsKey("logistics")&&counts.containsKey("supply:materials");
    var mission=board.active().get(0);
    assert board.close(mission.actor(),mission.id(),SettlementCommitments.State.PAUSED,"blocked").isPresent();
    var eligible=bids.stream().filter(b->board.available(b.goal())&&!b.goal().equals(mission.goal())).toList();
    var next=rank(eligible,board.active().stream().map(SettlementCommitments.Mission::goal).toList(),n);
    assert !next.isEmpty()&&board.assign(mission.actor(),next.get(0).bid().goal(),100).isPresent();
    System.out.println("simulated "+n+" members: "+counts);
  }
  assert DelegationProfile.EXPLORATION.filter(List.of(wood,farm,survey,tools)).equals(List.of(survey));
  assert DelegationProfile.GUARD.filter(List.of(wood,farm,survey,tools)).isEmpty();
  System.out.println("PASS: marginal workload ranking, dynamic coverage, projected vs shared stock, reassignment and scope");
 }
}
