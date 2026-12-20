package skylyn.minecraft.core;
import static skylyn.minecraft.core.SurveyEvidence.Topic.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
import java.util.*;
public final class SurveyEvidenceSmoke {
 public static void main(String[] args){
  var e=new SurveyEvidence("cultivate");
  e.sample();e.sample();assert e.samples()==2&&e.relevant()==0;
  e.observe(MATERIAL,"1",true);assert e.total()==1&&e.relevant()==0;
  e.observe(WATER,"2",false);assert e.relevant()==0;
  e.observe(WATER,"2",true);e.observe(WATER,"2",true);e.observe(SEED,"3",true);
  assert e.relevant()==2&&e.total()==3;
  var g=portfolio(16,Set.of(),Map.of(),Set.of()).stream().filter(x->x.purpose()==Purpose.SURVEY).findFirst().orElseThrow();
  assert g.concurrency()==4;
  assert portfolio(1,Set.of(),Map.of(),Set.of()).stream().filter(x->x.purpose()==Purpose.SURVEY).findFirst().orElseThrow().concurrency()==1;
  System.out.println("PASS: actual novelty, topic relevance, no double credit, bounded concurrent survey");
 }
}
