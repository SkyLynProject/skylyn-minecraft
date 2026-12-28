package skylyn.minecraft.core;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class FarmProbeAdvisorTest {
 public static void main(String[] args){
   var candidates=List.of(0,1,2,3,4,5,6,7,8,9,10,11);
   assert FarmProbeAdvisor.selectHints(candidates,x->false,Comparator.naturalOrder(),0,32).isEmpty();
   assert FarmProbeAdvisor.selectHints(candidates,x->x==9||x==11,Comparator.naturalOrder(),0,32).equals(List.of(9,11));
   assert FarmProbeAdvisor.selectHints(candidates,x->x==9||x==11,Comparator.naturalOrder(),1,32).equals(List.of(11,9));
   assert FarmProbeAdvisor.selectHints(candidates,x->true,Comparator.naturalOrder(),-1,3).equals(List.of(11,0,1));
   assert FarmProbeAdvisor.selectHints(List.of(1,1,2),x->true,Comparator.naturalOrder(),0,8).equals(List.of(1,2));
   var checked=new AtomicInteger();
   assert FarmProbeAdvisor.selectHints(candidates,x->{checked.incrementAndGet();return true;},Comparator.naturalOrder(),0,0).isEmpty();
   assert checked.get()==0;
   int cases=0;
   for(int mask=0;mask<4096;mask++){
     final int valid=mask;
     for(int slots:new int[]{0,1,4,8,32}){
       var selected=FarmProbeAdvisor.selectHints(candidates,x->(valid&(1<<x))!=0,Comparator.naturalOrder(),mask-2048,slots);
       assert selected.size()==Math.min(Math.min(8,slots),Integer.bitCount(mask));
       assert new HashSet<>(selected).size()==selected.size();
       assert selected.stream().allMatch(x->(valid&(1<<x))!=0);
       cases++;
     }
   }
   var calls=new AtomicInteger();var wet=new HashSet<>(Set.of(1));
   var first=FarmProbeAdvisor.<Integer>decisionMemo(x->{calls.incrementAndGet();return wet.contains(x);});
   for(int i=0;i<100;i++){assert first.test(1);assert !first.test(2);}
   assert calls.get()==2;
   wet.remove(1);wet.add(2);
   var second=FarmProbeAdvisor.<Integer>decisionMemo(x->{calls.incrementAndGet();return wet.contains(x);});
   assert !second.test(1)&&second.test(2)&&calls.get()==4;
   int foodCases=0;
   for(int hunger=0;hunger<=20;hunger++)for(int deficit:new int[]{0,1,20})for(boolean source:new boolean[]{false,true})for(int held:new int[]{0,1,8}){
     assert FoodSecurityAdvisor.urgentSurveyFood(hunger,deficit,()->source,()->held)==(hunger<=7&&deficit>0&&!source&&held==0);
     foodCases++;
   }
   assert !FoodSecurityAdvisor.urgentSurveyFood(8,10,()->{throw new AssertionError();},()->{throw new AssertionError();});
   System.out.println("FarmProbeAdvisorTest passed: "+cases+" hint budget cases, "+foodCases+" hunger cases, decision memo isolation");
 }
}
