package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.ContextJournal.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
public final class ContextDelegationSmoke {
 public static void main(String[] args){
  var j=new ContextJournal();UUID observer=UUID.randomUUID();var pos=new Pos(1,2,3);
  j.observe(new Fact(pos,Signal.ENTRY,observer,1));assert j.guarded(pos)&&j.assess(1).isEmpty();
  j.observe(new Fact(new Pos(2,2,3),Signal.TIMBER_BUILDING,observer,2));
  assert j.assess(2).stream().anyMatch(x->x.kind()==Kind.BUILT_AREA&&x.protect());
  j.observe(new Fact(new Pos(0,2,3),Signal.RESIDENT,observer,3));
  assert j.assess(3).stream().anyMatch(x->x.kind()==Kind.POSSIBLE_SETTLEMENT);
  assert j.assess(900).isEmpty()&&j.guarded(pos); // uncertainty does not revoke established safety buffer
  var goals=portfolio(4,Set.of("table"),Map.of(),Set.of());
  assert DelegationProfile.FULL.filter(goals).size()==goals.size();
  assert DelegationProfile.LOGISTICS.filter(goals).stream().allMatch(g->g.purpose()==Purpose.DELIVER||g.purpose()==Purpose.RECOVER||g.purpose()==Purpose.INSPECT);
  assert DelegationProfile.GUARD.filter(goals).isEmpty();
  assert !DelegationProfile.PRODUCTION.permits(new Goal(Purpose.SURVEY,"frontier",1,10,false,1));
  assert DelegationProfile.FOOD.permits(new Goal(Purpose.CULTIVATE,"food",1,60,false,1));
  assert DelegationProfile.parse("invalid").isEmpty();
  System.out.println("ContextDelegationSmoke OK — uncertain structure evidence, sticky protection, partial player scope");
 }
}
