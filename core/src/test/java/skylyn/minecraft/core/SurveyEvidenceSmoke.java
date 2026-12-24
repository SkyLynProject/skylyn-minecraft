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
  var minerals=new SurveyEvidence("minerals");
  minerals.observe(MATERIAL,"tree",true);
  assert minerals.relevant()==0&&minerals.useful(true,0)&&!minerals.useful(false,0);
  var empty=new SurveyEvidence("minerals");
  assert empty.useful(true,1)&&!empty.useful(false,1);
  assert new SurveyEvidence("frontier").useful(false,1);
  empty.beginArrival();empty.arrivalHeading(0);empty.arrivalHeading(10);
  assert empty.arrivalHeadings()==1&&!empty.samplingComplete(2,16,false,0);
  empty.arrivalHeading(45);empty.arrivalHeading(90);
  assert empty.samplingComplete(3,24,false,0);
  empty.beginArrival();assert empty.arrivalHeadings()==0&&empty.samplingComplete(0,60,false,0);
  assert minerals.samplingComplete(2,16,true,0)&&!minerals.samplingComplete(1,8,true,0);
  var g=portfolio(16,Set.of(),Map.of(),Set.of()).stream().filter(x->x.purpose()==Purpose.SURVEY).findFirst().orElseThrow();
  assert g.concurrency()==4;
  assert portfolio(1,Set.of(),Map.of(),Set.of()).stream().filter(x->x.purpose()==Purpose.SURVEY).findFirst().orElseThrow().concurrency()==1;
  System.out.println("PASS: actual novelty, topic relevance, no double credit, bounded concurrent survey");
 }
}
