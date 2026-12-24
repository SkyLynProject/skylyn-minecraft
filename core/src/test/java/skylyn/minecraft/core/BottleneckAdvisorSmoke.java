package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class BottleneckAdvisorSmoke{
 public static void main(String[] args){
   var table=new Goal(Purpose.FACILITY,"table",1,80,false,1);
   var tool=new Goal(Purpose.EQUIP,"basic_pick",1,90,false,4);
   var chest=new Goal(Purpose.FACILITY,"general",1,80,false,1);
   var forest=new Goal(Purpose.SUPPLY,"materials",1,120,false,4);
   var portfolio=List.of(table,tool,chest,forest);
   var dependencies=List.of(new BottleneckAdvisor.Dependency(tool.key(),table.key(),4),
     new BottleneckAdvisor.Dependency(tool.key(),table.key(),2),new BottleneckAdvisor.Dependency(chest.key(),table.key(),1),
     new BottleneckAdvisor.Dependency(chest.key(),"FACILITY:unknown",99));
   var bottlenecks=BottleneckAdvisor.advise(portfolio,dependencies);
   assert bottlenecks.size()==1&&bottlenecks.get(0).demand()==5&&bottlenecks.get(0).blocked().size()==2;
   assert BottleneckAdvisor.advise(List.of(tool,chest),dependencies).isEmpty();
   var bids=List.of(new CollectiveWorkAdvisor.Bid(table,1,1,false,24),new CollectiveWorkAdvisor.Bid(forest,2,100,false,0));
   assert CollectiveWorkAdvisor.rankForAssignment(bids,List.of(),16).get(0).bid().goal().equals(forest);
   assert CollectiveWorkAdvisor.rankForAssignment(bids,List.of(),16,Set.of(table.key())).get(0).bid().goal().equals(table);
   var escape=new Goal(Purpose.INFRASTRUCTURE,"escape",1,120,false,1);
   var withEscape=new ArrayList<>(bids);withEscape.add(new CollectiveWorkAdvisor.Bid(escape,3,5,false,32));
   assert CollectiveWorkAdvisor.rankForAssignment(withEscape,List.of(),16,Set.of(table.key())).get(0).bid().goal().equals(escape);
 }
}
