package skylyn.minecraft.core;
import java.util.*;
public final class LeadContinuitySmoke{
 public static void main(String[] args){
   var c=new LeadContinuity();var m=UUID.randomUUID();
   for(int i=0;i<6;i++)assert c.begin(m,"tree-a","p"+i,true);
   assert !c.allowed(m,"tree-a","p6",true)&&!c.allowed(m,"tree-a","p0",true);
   assert c.begin(m,"tree-b","b0",true);
   assert !c.allowed(m,"tree-a","p7",true);
   assert c.begin(m,"tree-c","c0",true);
   assert !c.allowed(m,"tree-d","d0",true)&&c.distinct(m)==3;
   c.effect(m);assert c.begin(m,"tree-a","p0",true);
   var newMission=UUID.randomUUID();assert c.begin(newMission,"table","pose-1",false);
   assert !c.allowed(newMission,"table","pose-1",false);
   assert c.begin(newMission,"table","pose-2",false);
   assert c.distinct(newMission)==1;
 }
}
